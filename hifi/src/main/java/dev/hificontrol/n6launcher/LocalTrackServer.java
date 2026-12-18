package dev.hificontrol.n6launcher;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serves only the current URI, with a new opaque URL for each track. */
final class LocalTrackServer implements AutoCloseable {
    private final ContentResolver resolver;
    private final ServerSocket server;
    private final ExecutorService workers = Executors.newFixedThreadPool(3);
    private final Thread acceptThread;
    private final String host;
    private volatile boolean closed;
    private volatile Uri track;
    private volatile String token;

    LocalTrackServer(ContentResolver resolver, String wifiAddress) throws Exception {
        this.resolver = resolver; host = wifiAddress;
        server = new ServerSocket(0, 8, InetAddress.getByName(wifiAddress));
        server.setSoTimeout(1000);
        acceptThread = new Thread(this::accept, "HiFiDlnaAccept");
        acceptThread.start();
    }

    String serve(Uri uri) {
        byte[] random = new byte[20]; new SecureRandom().nextBytes(random);
        StringBuilder key = new StringBuilder();
        for (byte value : random) key.append(String.format(Locale.US, "%02x", value & 0xff));
        token = key.toString(); track = uri;
        return "http://" + host + ":" + server.getLocalPort() + "/track/" + token;
    }

    private void accept() {
        while (!closed) {
            try {
                Socket socket = server.accept();
                workers.execute(() -> {
                    try (Socket client = socket) { handle(client); }
                    catch (Exception e) { android.util.Log.w("HiFiDlna", "Track HTTP request failed", e); }
                });
            } catch (java.net.SocketTimeoutException ignored) {
            } catch (Exception e) {
                if (!closed) android.util.Log.w("HiFiDlna", "HTTP accept failed", e);
            }
        }
    }

    private void handle(Socket client) throws Exception {
        client.setSoTimeout(6000);
        BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
        String request = reader.readLine(); if (request == null) return;
        String[] parts = request.split(" ");
        if (parts.length != 3 || request.length() > 4096) return;
        String range = null, line; int headerCount = 0;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            if (++headerCount > 48 || line.length() > 4096) return;
            if (line.regionMatches(true, 0, "Range:", 0, 6)) range = line.substring(6).trim();
        }
        OutputStream out = client.getOutputStream();
        Uri active = track; String activeToken = token;
        if (active == null || activeToken == null || !parts[1].equals("/track/" + activeToken)
                || (!parts[0].equals("GET") && !parts[0].equals("HEAD"))) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        try (ParcelFileDescriptor descriptor = resolver.openFileDescriptor(active, "r")) {
            if (descriptor == null || descriptor.getStatSize() <= 0) throw new java.io.IOException("File is not seekable");
            long size = descriptor.getStatSize(), start = 0, end = size - 1;
            if (range != null) {
                try {
                    if (!range.startsWith("bytes=") || range.indexOf(',') >= 0) throw new NumberFormatException();
                    String[] bounds = range.substring(6).split("-", -1);
                    if (bounds.length != 2) throw new NumberFormatException();
                    if (bounds[0].isEmpty()) {
                        long suffix = Long.parseLong(bounds[1]);
                        if (suffix <= 0) throw new NumberFormatException();
                        start = Math.max(0, size - suffix);
                    } else {
                        start = Long.parseLong(bounds[0]);
                        if (!bounds[1].isEmpty()) end = Math.min(size - 1, Long.parseLong(bounds[1]));
                    }
                    if (start < 0 || start >= size || end < start) throw new NumberFormatException();
                } catch (NumberFormatException badRange) {
                    out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + size
                            + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    return;
                }
            }
            long length = end - start + 1;
            String headers = "HTTP/1.1 " + (range == null ? "200 OK" : "206 Partial Content")
                    + "\r\nContent-Type: audio/flac\r\nAccept-Ranges: bytes\r\nContent-Length: " + length
                    + "\r\n" + (range == null ? "" : "Content-Range: bytes " + start + "-" + end + "/" + size + "\r\n")
                    + "Connection: close\r\n\r\n";
            out.write(headers.getBytes(StandardCharsets.US_ASCII));
            if (parts[0].equals("HEAD")) return;
            try (FileInputStream input = new FileInputStream(descriptor.getFileDescriptor())) {
                input.getChannel().position(start);
                byte[] buffer = new byte[65536]; long remaining = length;
                while (remaining > 0 && !closed && active.equals(track) && activeToken.equals(token)) {
                    int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                    if (read < 0) break;
                    out.write(buffer, 0, read); remaining -= read;
                }
            }
        }
    }

    @Override public void close() {
        closed = true; track = null; token = null;
        try { server.close(); } catch (Exception ignored) { }
        workers.shutdownNow();
        acceptThread.interrupt();
    }
}
