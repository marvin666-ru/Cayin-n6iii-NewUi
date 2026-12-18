package dev.hificontrol.n6launcher;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.xml.parsers.DocumentBuilderFactory;

/** SOAP AVTransport client. All calls are blocking; use a worker thread. */
final class DlnaTransport {
    private final DlnaDiscovery.Renderer renderer;
    private final String ownAddress;
    DlnaTransport(DlnaDiscovery.Renderer renderer, String ownAddress) {
        this.renderer = renderer; this.ownAddress = ownAddress;
    }

    void open(String uri, String title, String artist, String album, long durationMs) throws Exception {
        String duration = String.format(java.util.Locale.US, "%02d:%02d:%02d", durationMs / 3600000,
                durationMs / 60000 % 60, durationMs / 1000 % 60);
        String didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" "
                + "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">"
                + "<item id=\"0\" parentID=\"0\" restricted=\"1\"><dc:title>"
                + escape(title) + "</dc:title><dc:creator>" + escape(artist)
                + "</dc:creator><upnp:album>" + escape(album)
                + "</upnp:album><upnp:class>object.item.audioItem.musicTrack</upnp:class>"
                + "<res protocolInfo=\"http-get:*:audio/flac:*\" duration=\"" + duration + "\">"
                + escape(uri) + "</res></item></DIDL-Lite>";
        call("SetAVTransportURI", "<CurrentURI>" + escape(uri) + "</CurrentURI>"
                + "<CurrentURIMetaData>" + escape(didl) + "</CurrentURIMetaData>");
    }

    void play() throws Exception { call("Play", "<Speed>1</Speed>"); }
    void pause() throws Exception { call("Pause", ""); }
    void stop() throws Exception { call("Stop", ""); }
    void seek(int positionMs) throws Exception {
        int seconds = Math.max(0, positionMs / 1000);
        String time = String.format(java.util.Locale.US, "%02d:%02d:%02d", seconds / 3600,
                seconds / 60 % 60, seconds % 60);
        call("Seek", "<Unit>REL_TIME</Unit><Target>" + time + "</Target>");
    }
    boolean seekPreservingPause(int positionMs) throws Exception {
        // Read the renderer on the command worker, after any queued Pause or Play.
        boolean wasPaused = "PAUSED_PLAYBACK".equals(state());
        seek(positionMs);
        if (wasPaused && "PLAYING".equals(state())) pause();
        return wasPaused;
    }

    String state() throws Exception { return value(call("GetTransportInfo", ""), "CurrentTransportState"); }
    int positionMs() throws Exception {
        String time = value(call("GetPositionInfo", ""), "RelTime");
        String[] parts = time.split(":");
        if (parts.length != 3) return -1;
        return (Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60
                + Integer.parseInt(parts[2])) * 1000;
    }

    int volume() throws Exception {
        if (renderer.volumeControlUrl.isEmpty()) throw new java.io.IOException(UiText.get(R.string.hifi_this_device_does_not_support_dlna_volume_control_f2dbbf));
        return Integer.parseInt(value(call(renderer.volumeControlUrl, renderer.volumeServiceType,
                "GetVolume", "<Channel>Master</Channel>"), "CurrentVolume"));
    }
    void setVolume(int level) throws Exception {
        if (renderer.volumeControlUrl.isEmpty()) throw new java.io.IOException(UiText.get(R.string.hifi_this_device_does_not_support_dlna_volume_control_f2dbbf));
        call(renderer.volumeControlUrl, renderer.volumeServiceType,
                "SetVolume", "<Channel>Master</Channel><DesiredVolume>" + Math.max(0, Math.min(100, level))
                + "</DesiredVolume>");
    }
    private Document call(String action, String parameters) throws Exception {
        return call(renderer.controlUrl, renderer.serviceType, action, parameters);
    }
    private Document call(String controlUrl, String serviceType, String action, String parameters) throws Exception {
        String envelope = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"
                + action + " xmlns:u=\"" + serviceType + "\"><InstanceID>0</InstanceID>"
                + parameters + "</u:" + action + "></s:Body></s:Envelope>";
        byte[] response = LocalDlnaHttp.post(new URL(controlUrl), ownAddress,
                serviceType + "#" + action, envelope.getBytes(StandardCharsets.UTF_8), 262144);
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
        String xmlText = new String(response, StandardCharsets.UTF_8).toUpperCase(java.util.Locale.ROOT);
        if (xmlText.contains("<!DOCTYPE") || xmlText.contains("<!ENTITY"))
            throw new java.io.IOException("Invalid DLNA response");
        return factory.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(response));
    }

    private static String value(Document response, String name) {
        NodeList nodes = response.getElementsByTagNameNS("*", name);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent();
    }
    private static String escape(String source) {
        if (source == null) return "";
        return source.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
