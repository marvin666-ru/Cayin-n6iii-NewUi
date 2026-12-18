package dev.hificontrol.n6launcher;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** HTTP only for a discovered peer on Cayin's current Wi-Fi subnet. */
final class LocalDlnaHttp {
    static byte[] get(URL url, String ownAddress, int limit) throws Exception {
        return request(url, ownAddress, "GET", null, null, limit);
    }
    static byte[] post(URL url, String ownAddress, String soapAction, byte[] body, int limit) throws Exception {
        return request(url, ownAddress, "POST", soapAction, body, limit);
    }
    private static byte[] request(URL url, String ownAddress, String method, String soapAction,
                                  byte[] body, int limit) throws Exception {
        if (!"http".equals(url.getProtocol())) throw new java.io.IOException("Only local HTTP is allowed");
        InetAddress local = InetAddress.getByName(ownAddress);
        InetAddress peer = InetAddress.getByName(url.getHost());
        byte[] a = local.getAddress(), b = peer.getAddress();
        if (a.length != 4 || b.length != 4 || !peer.isSiteLocalAddress()
                || a[0] != b[0] || a[1] != b[1] || a[2] != b[2])
            throw new java.io.IOException("DLNA peer is outside Cayin's Wi-Fi subnet");
        int port = url.getPort() > 0 ? url.getPort() : 80;
        try (Socket socket = new Socket()) {
            socket.bind(new InetSocketAddress(local, 0));
            socket.connect(new InetSocketAddress(peer, port), 4000);
            socket.setSoTimeout(4000);
            OutputStream out = socket.getOutputStream();
            String path = url.getFile().isEmpty() ? "/" : url.getFile();
            String headers = method + " " + path + " HTTP/1.1\r\nHost: " + peer.getHostAddress() + ":" + port
                    + "\r\nConnection: close\r\n";
            if (body != null) headers += "Content-Type: text/xml; charset=utf-8\r\nSOAPACTION: \""
                    + soapAction + "\"\r\nContent-Length: " + body.length + "\r\n";
            out.write((headers + "\r\n").getBytes(StandardCharsets.US_ASCII));
            if (body != null) out.write(body);
            out.flush();
            InputStream in = socket.getInputStream();
            String status = line(in);
            if (status == null || !status.startsWith("HTTP/1.")) throw new java.io.IOException("Invalid HTTP response");
            Map<String, String> responseHeaders = new HashMap<>();
            String header;
            while ((header = line(in)) != null && !header.isEmpty()) {
                int colon = header.indexOf(':');
                if (colon > 0) responseHeaders.put(header.substring(0, colon).toLowerCase(Locale.ROOT),
                        header.substring(colon + 1).trim());
                if (responseHeaders.size() > 64) throw new java.io.IOException("Too many HTTP headers");
            }
            if (!status.contains(" 200 ")) throw new java.io.IOException(status);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            int length = -1;
            if (responseHeaders.containsKey("content-length"))
                length = Integer.parseInt(responseHeaders.get("content-length"));
            if (length > limit) throw new java.io.IOException("DLNA response too large");
            if ("chunked".equalsIgnoreCase(responseHeaders.get("transfer-encoding"))) {
                while (true) {
                    String chunk = line(in); if (chunk == null) throw new java.io.IOException("Incomplete chunk");
                    int size = Integer.parseInt(chunk.split(";", 2)[0].trim(), 16);
                    if (size == 0) break;
                    copy(in, bytes, size, limit); line(in);
                }
            } else if (length >= 0) copy(in, bytes, length, limit);
            else {
                byte[] buffer = new byte[4096]; int count;
                while ((count = in.read(buffer)) != -1) {
                    if (bytes.size() + count > limit) throw new java.io.IOException("DLNA response too large");
                    bytes.write(buffer, 0, count);
                }
            }
            return bytes.toByteArray();
        }
    }
    private static void copy(InputStream in, ByteArrayOutputStream out, int length, int limit) throws Exception {
        if (out.size() + length > limit) throw new java.io.IOException("DLNA response too large");
        byte[] buffer = new byte[4096]; int remaining = length;
        while (remaining > 0) {
            int count = in.read(buffer, 0, Math.min(buffer.length, remaining));
            if (count < 0) throw new java.io.IOException("Incomplete HTTP response");
            out.write(buffer, 0, count); remaining -= count;
        }
    }
    private static String line(InputStream in) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); int value;
        while ((value = in.read()) != -1 && value != '\n') {
            if (bytes.size() > 8192) throw new java.io.IOException("HTTP line too long");
            if (value != '\r') bytes.write(value);
        }
        if (value == -1 && bytes.size() == 0) return null;
        return bytes.toString("US-ASCII");
    }
}
