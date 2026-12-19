package dev.hificontrol.n6launcher;

import android.content.ContentResolver;
import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class TrackLyrics {
    private static final int MAX_TEXT = 256 * 1024;
    private static final String STORAGE_PROVIDER = "com.android.externalstorage.documents";

    record Result(String text, Uri folderToAuthorize) { }

    private record MediaFolder(File path, String documentId, String name) { }

    private TrackLyrics() {}

    static String read(Context context, Uri track, Uri tree, String folderId) {
        return lookup(context, track, tree, folderId).text();
    }

    static Result lookup(Context context, Uri track, Uri tree, String folderId) {
        ContentResolver resolver = context.getContentResolver();
        if (tree != null && folderId != null) {
            String name = documentName(resolver, track);
            String lyrics = readDocuments(resolver, tree, folderId, name);
            if (!lyrics.isEmpty()) return new Result(lyrics, null);
        }

        Uri folderToAuthorize = null;
        MediaFolder folder = mediaFolder(context, track);
        if (folder != null) {
            Uri grantedTree = findGrantedTree(resolver, folder.documentId());
            String lyrics = grantedTree == null ? "" : readDocuments(resolver, grantedTree,
                    folder.documentId(), folder.name());
            if (lyrics.isEmpty()) lyrics = readFiles(folder.path(), folder.name());
            if (!lyrics.isEmpty()) return new Result(lyrics, null);
            if (grantedTree == null && folder.documentId() != null) {
                folderToAuthorize = DocumentsContract.buildDocumentUri(STORAGE_PROVIDER, folder.documentId());
            }
        }
        String embedded = readEmbedded(resolver, track);
        return new Result(embedded, embedded.isEmpty() ? folderToAuthorize : null);
    }

    private static String readEmbedded(ContentResolver resolver, Uri track) {
        try (InputStream stream = resolver.openInputStream(track)) {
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

    private static MediaFolder mediaFolder(Context context, Uri track) {
        if (ContentResolver.SCHEME_FILE.equals(track.getScheme()) && track.getPath() != null) {
            File file = new File(track.getPath());
            return new MediaFolder(file.getParentFile(), null, file.getName());
        }
        if (!MediaStore.AUTHORITY.equals(track.getAuthority())) return null;
        String[] columns = {MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DISPLAY_NAME};
        try (Cursor cursor = context.getContentResolver().query(track, columns, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            String volume = cursor.getString(0);
            String relative = cursor.getString(1);
            String name = cursor.getString(2);
            if (volume == null || relative == null || name == null) return null;
            if (relative.endsWith("/")) relative = relative.substring(0, relative.length() - 1);
            StorageManager storage = context.getSystemService(StorageManager.class);
            if (storage == null) return null;
            for (StorageVolume item : storage.getStorageVolumes()) {
                if (!volume.equals(item.getMediaStoreVolumeName())) continue;
                File directory = item.getDirectory();
                String volumeId = item.isPrimary() ? "primary" : item.getUuid();
                return new MediaFolder(directory == null ? null : new File(directory, relative),
                        volumeId == null ? null : volumeId + ":" + relative, name);
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    private static Uri findGrantedTree(ContentResolver resolver, String folderId) {
        if (folderId == null) return null;
        for (UriPermission permission : resolver.getPersistedUriPermissions()) {
            Uri uri = permission.getUri();
            if (!permission.isReadPermission() || !STORAGE_PROVIDER.equals(uri.getAuthority())
                    || !DocumentsContract.isTreeUri(uri)) continue;
            String root = DocumentsContract.getTreeDocumentId(uri);
            if (folderId.equals(root) || folderId.startsWith(root.endsWith(":") ? root : root + "/")) {
                return uri;
            }
        }
        return null;
    }

    private static String documentName(ContentResolver resolver, Uri track) {
        try (Cursor cursor = resolver.query(track,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (RuntimeException ignored) { }
        try {
            String id = DocumentsContract.getDocumentId(track);
            return id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1);
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    private static String readDocuments(ContentResolver resolver, Uri tree, String folderId, String name) {
        if (name.isEmpty()) return "";
        Uri[] candidates = new Uri[2];
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId);
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
            if (cursor == null) return "";
            while (cursor.moveToNext()) {
                int rank = sidecarRank(name, cursor.getString(1));
                if (rank >= 0) candidates[rank] = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
            }
        } catch (RuntimeException ignored) {
            return "";
        }
        for (Uri candidate : candidates) {
            if (candidate == null) continue;
            try (InputStream in = resolver.openInputStream(candidate)) {
                if (in == null) continue;
                String lyrics = readText(in);
                if (!lyrics.isEmpty()) return lyrics;
            } catch (IOException | RuntimeException ignored) { }
        }
        return "";
    }

    private static String readFiles(File folder, String name) {
        if (folder == null) return "";
        File[] entries;
        try {
            entries = folder.listFiles((dir, filename) -> sidecarRank(name, filename) >= 0);
        } catch (SecurityException ignored) {
            return "";
        }
        if (entries == null) return "";
        Arrays.sort(entries, java.util.Comparator.comparingInt(file -> sidecarRank(name, file.getName())));
        for (File file : entries) {
            if (!file.isFile()) continue;
            try (InputStream in = new FileInputStream(file)) {
                String lyrics = readText(in);
                if (!lyrics.isEmpty()) return lyrics;
            } catch (IOException | SecurityException ignored) { }
        }
        return "";
    }

    private static int sidecarRank(String track, String candidate) {
        int dot = track.lastIndexOf('.');
        String stem = dot > 0 ? track.substring(0, dot) : track;
        if ((stem + ".lrc").equalsIgnoreCase(candidate)) return 0;
        if ((stem + ".txt").equalsIgnoreCase(candidate)) return 1;
        return -1;
    }

    private static String readText(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int count; (count = in.read(buffer)) != -1;) {
            if (out.size() + count > MAX_TEXT) return "";
            out.write(buffer, 0, count);
        }
        byte[] bytes = out.toByteArray();
        boolean utf16 = bytes.length >= 2 && ((bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe)
                || (bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff));
        return clean(new String(bytes, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8));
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
