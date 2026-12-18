package dev.hificontrol.n6launcher;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.text.format.Formatter;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

/** Active SSDP discovery on Cayin's Wi-Fi interface. Never call on the main thread. */
final class DlnaDiscovery {
    static final class Renderer {
        final String name, udn, controlUrl, serviceType, address, volumeControlUrl, volumeServiceType;
        Renderer(String name, String udn, String controlUrl, String serviceType, String address,
                 String volumeControlUrl, String volumeServiceType) {
            this.name = name; this.udn = udn; this.controlUrl = controlUrl;
            this.serviceType = serviceType; this.address = address;
            this.volumeControlUrl = volumeControlUrl; this.volumeServiceType = volumeServiceType;
        }
    }

    static String wifiAddress(Context context) {
        WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifi == null || !wifi.isWifiEnabled() || wifi.getConnectionInfo() == null) return null;
        int address = wifi.getConnectionInfo().getIpAddress();
        return address == 0 ? null : Formatter.formatIpAddress(address);
    }

    static ArrayList<Renderer> discover(Context context) throws Exception {
        String ownAddress = wifiAddress(context);
        if (ownAddress == null) throw new IllegalStateException(UiText.get(R.string.hifi_connect_cayin_to_wi_fi_baa5d0));
        WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = wifi.createMulticastLock("HiFiDlnaDiscovery");
        lock.setReferenceCounted(false);
        lock.acquire();
        try {
            byte[] search = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            Map<String, String> locations = new LinkedHashMap<>();
            try (DatagramSocket socket = new DatagramSocket(
                    new InetSocketAddress(InetAddress.getByName(ownAddress), 0))) {
                socket.setSoTimeout(500);
                InetAddress multicast = InetAddress.getByName("239.255.255.250");
                for (int i = 0; i < 2; i++)
                    socket.send(new DatagramPacket(search, search.length, multicast, 1900));
                long deadline = android.os.SystemClock.elapsedRealtime() + 5000;
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    byte[] bytes = new byte[8192];
                    DatagramPacket packet = new DatagramPacket(bytes, bytes.length);
                    try { socket.receive(packet); }
                    catch (java.net.SocketTimeoutException ignored) { continue; }
                    String response = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                    for (String line : response.split("\\r?\\n")) {
                        int colon = line.indexOf(':');
                        if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("LOCATION")) {
                            String location = line.substring(colon + 1).trim();
                            if (location.startsWith("http://")) locations.put(location, packet.getAddress().getHostAddress());
                        }
                    }
                }
            }
            android.util.Log.i("HiFiDlna", "SSDP locations=" + locations.size());
            Map<String, Renderer> renderers = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : locations.entrySet()) {
                try {
                    Renderer renderer = describe(entry.getKey(), entry.getValue(), ownAddress);
                    if (renderer != null) renderers.put(renderer.udn, renderer);
                } catch (Exception error) {
                    android.util.Log.w("HiFiDlna", "Description failed: " + entry.getKey(), error);
                }
            }
            return new ArrayList<>(renderers.values());
        } finally { lock.release(); }
    }

    private static Renderer describe(String location, String responderAddress, String ownAddress) throws Exception {
        URL url = new URL(location);
        if (!url.getHost().equals(responderAddress)) return null;
        InetAddress host = InetAddress.getByName(url.getHost());
        if (!host.isSiteLocalAddress()) return null;
        byte[] description = LocalDlnaHttp.get(url, ownAddress, 262144);
        {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            String xmlText = new String(description, StandardCharsets.UTF_8).toUpperCase(java.util.Locale.ROOT);
            if (xmlText.contains("<!DOCTYPE") || xmlText.contains("<!ENTITY")) return null;
            Document xml = factory.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(description));
            NodeList devices = xml.getElementsByTagNameNS("*", "device");
            for (int i = 0; i < devices.getLength(); i++) {
                Element device = (Element) devices.item(i);
                if (!text(device, "deviceType").startsWith("urn:schemas-upnp-org:device:MediaRenderer:")) continue;
                String name = text(device, "friendlyName"), udn = text(device, "UDN");
                NodeList services = device.getElementsByTagNameNS("*", "service");
                String transportUrl = "", transportType = "", volumeUrl = "", volumeType = "";
                for (int j = 0; j < services.getLength(); j++) {
                    Element service = (Element) services.item(j);
                    String type = text(service, "serviceType");
                    URL control = new URL(url, text(service, "controlURL"));
                    if (!control.getHost().equals(url.getHost())) continue;
                    if (type.startsWith("urn:schemas-upnp-org:service:AVTransport:")) {
                        transportUrl = control.toString(); transportType = type;
                    } else if (type.startsWith("urn:schemas-upnp-org:service:RenderingControl:")) {
                        volumeUrl = control.toString(); volumeType = type;
                    }
                }
                if (!transportUrl.isEmpty() && !udn.isEmpty())
                    return new Renderer(name.isEmpty() ? UiText.get(R.string.hifi_dlna_player_68730c) : name, udn,
                            transportUrl, transportType, responderAddress, volumeUrl, volumeType);
            }
            return null;
        }
    }

    private static String text(Element parent, String tag) {
        NodeList matches = parent.getElementsByTagNameNS("*", tag);
        Node node = matches.getLength() == 0 ? null : matches.item(0);
        return node == null ? "" : node.getTextContent().trim();
    }

}
