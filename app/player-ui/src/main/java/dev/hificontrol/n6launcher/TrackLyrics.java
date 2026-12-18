package dev.hificontrol.n6launcher;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class TrackLyrics {
    private static final int MAX_TEXT = 256 * 1024;

    private TrackLyrics() {}

    static String read(Context context, Uri track, Uri tree, String folderId) {
        if (tree != null && folderId != null) {
            String lyrics = readSidecar(context, track, tree, folderId);
            if (!lyrics.isEmpty()) return lyrics;
        }
        try (InputStream stream = context.getContentResolver().openInputStream(track)) {
            if (stream == null) return "";
            DataInputStream in = new DataInputStream(stream);
            byte[] signature = new byte[4];
            in.readFully(signature);
            if (Arrays.equals(signature, new byte[]{'f', 'L', 'a', 'C'})) return clean(readFlac(in));
            if (signature[0] == 'I' && signature[1] == 'D' && signature[2] == '3') {
                return clean(readId3(in, signature[3] & 255));
            }
        } catch (IOException | RuntimeException ignored) {
            return "";
        }
        return "";
    }

    private static String readSidecar(Context context, Uri track, Uri tree, String folderId) {
        try {
            String trackId = DocumentsContract.getDocumentId(track);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId);
            String name = null;
            try (Cursor c = context.getContentResolver().query(track,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            }
            if (name == null) name = trackId.substring(Math.max(trackId.lastIndexOf('/'), trackId.lastIndexOf(':')) + 1);
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            try (Cursor c = context.getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (c == null) return "";
                while (c.moveToNext()) {
                    if (!(base + ".lrc").equalsIgnoreCase(c.getString(1))) continue;
                    Uri file = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                    try (InputStream in = context.getContentResolver().openInputStream(file)) {
                        if (in == null) return "";
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buffer = new byte[4096];
                        for (int n; (n = in.read(buffer)) != -1;) {
                            if (out.size() + n > MAX_TEXT) return "";
                            out.write(buffer, 0, n);
                        }
                        byte[] bytes = out.toByteArray();
                        boolean utf16 = bytes.length >= 2 && ((bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe)
                                || (bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff));
                        return clean(new String(bytes, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {}
        return "";
    }

    private static String readFlac(DataInputStream in) throws IOException {
        boolean last;
        do {
            int header = in.readUnsignedByte();
            last = (header & 128) != 0;
            int type = header & 127;
            int size = in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
            if (type == 4 && size <= 2 * 1024 * 1024) {
                byte[] block = new byte[size];
                in.readFully(block);
                ByteBuffer data = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
                int vendorSize = data.getInt();
                if (vendorSize < 0 || vendorSize > data.remaining() - 4) return "";
                data.position(data.position() + vendorSize);
                int count = data.getInt();
                for (int i = 0; i < count && data.remaining() >= 4; i++) {
                    int length = data.getInt();
                    if (length < 0 || length > data.remaining()) break;
                    if (length <= MAX_TEXT) {
                        String comment = new String(block, data.position(), length, StandardCharsets.UTF_8);
                        if (comment.regionMatches(true, 0, "LYRICS=", 0, 7)) return comment.substring(7);
                        if (comment.regionMatches(true, 0, "UNSYNCEDLYRICS=", 0, 15)) return comment.substring(15);
                    }
                    data.position(data.position() + length);
                }
                return "";
            }
            skipFully(in, size);
        } while (!last);
        return "";
    }

    private static String readId3(DataInputStream in, int version) throws IOException {
        if (version != 3 && version != 4) return "";
        in.readUnsignedByte();
        int flags = in.readUnsignedByte();
        if ((flags & 0x80) != 0) return "";
        int remaining = syncSafe(in.readInt());
        if (remaining > 16 * 1024 * 1024) return "";
        if ((flags & 0x40) != 0) {
            int extended = in.readInt();
            int extra = version == 4 ? syncSafe(extended) - 4 : extended;
            if (extra < 0 || extra + 4 > remaining) return "";
            skipFully(in, extra);
            remaining -= extra + 4;
        }
        while (remaining >= 10) {
            int id = in.readInt();
            if (id == 0) break;
            int length = in.readInt();
            if (version == 4) length = syncSafe(length);
            int frameFlags = in.readUnsignedShort();
            remaining -= 10;
            if (length <= 0 || length > remaining) return "";
            if (id == 0x55534c54 && frameFlags == 0 && length >= 5 && length <= MAX_TEXT) {
                byte[] frame = new byte[length];
                in.readFully(frame);
                int encoding = frame[0] & 255;
                Charset charset = switch (encoding) {
                    case 0 -> StandardCharsets.ISO_8859_1;
                    case 1 -> StandardCharsets.UTF_16;
                    case 2 -> StandardCharsets.UTF_16BE;
                    case 3 -> StandardCharsets.UTF_8;
                    default -> null;
                };
                if (charset == null) return "";
                int width = encoding == 1 || encoding == 2 ? 2 : 1;
                for (int i = 4; i + width <= frame.length; i += width) {
                    if (frame[i] == 0 && (width == 1 || frame[i + 1] == 0)) {
                        return new String(frame, i + width, frame.length - i - width, charset);
                    }
                }
                return "";
            }
            skipFully(in, length);
            remaining -= length;
        }
        return "";
    }

    private static int syncSafe(int value) {
        return ((value >>> 24 & 127) << 21) | ((value >>> 16 & 127) << 14)
                | ((value >>> 8 & 127) << 7) | (value & 127);
    }

    private static void skipFully(DataInputStream in, int length) throws IOException {
        while (length > 0) {
            int skipped = in.skipBytes(length);
            if (skipped == 0) {
                in.readByte();
                skipped = 1;
            }
            length -= skipped;
        }
    }

    private static String clean(String text) {
        return text.replace("\uFEFF", "").replace("\u0000", "")
                .replaceAll("(?m)^\\[(?:ar|al|ti|by|offset|length|re|ve):[^\\]]*\\]\\s*", "")
                .replaceAll("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]", "").trim();
    }
}
