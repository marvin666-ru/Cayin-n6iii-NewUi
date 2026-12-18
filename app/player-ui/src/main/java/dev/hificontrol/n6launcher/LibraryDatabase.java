package dev.hificontrol.n6launcher;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.Manifest;
import android.os.Build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/** Local index of the user-selected music tree. The audio files are never modified. */
final class LibraryDatabase extends SQLiteOpenHelper {
    interface Progress { void scanned(int count); }

    private static LibraryDatabase instance;

    static synchronized LibraryDatabase get(Context context) {
        if (instance == null) instance = new LibraryDatabase(context.getApplicationContext());
        return instance;
    }

    private LibraryDatabase(Context context) {
        super(context, "music-library.db", null, 4);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE songs (uri TEXT PRIMARY KEY, source TEXT NOT NULL, title TEXT NOT NULL, " +
                "artist TEXT NOT NULL, album TEXT NOT NULL, filename TEXT NOT NULL, duration INTEGER NOT NULL, " +
                "added INTEGER NOT NULL, size INTEGER NOT NULL, modified INTEGER NOT NULL, scan_id INTEGER NOT NULL, " +
                "audio_format TEXT NOT NULL DEFAULT '', sample_rate INTEGER NOT NULL DEFAULT 0, " +
                "bit_depth INTEGER NOT NULL DEFAULT 0, quality_class INTEGER NOT NULL DEFAULT 0, " +
                "quality_scanned INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX songs_source ON songs(source, added DESC, title COLLATE NOCASE)");
        db.execSQL("CREATE INDEX songs_album ON songs(album, artist)");
        addTrackDetails(db);
    }

    private static void addTrackDetails(SQLiteDatabase db) {
        TrackMetadataStore.createTable(db);
        db.execSQL("CREATE INDEX songs_missing_quality ON songs(source, added DESC) WHERE quality_scanned=0");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1) {
            db.execSQL("DROP INDEX songs_source");
            db.execSQL("CREATE INDEX songs_source ON songs(source, added DESC, title COLLATE NOCASE)");
            oldVersion = 2;
        }
        if (oldVersion == 2 && newVersion >= 3) {
            db.execSQL("ALTER TABLE songs ADD COLUMN audio_format TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE songs ADD COLUMN sample_rate INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE songs ADD COLUMN bit_depth INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE songs ADD COLUMN quality_class INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE songs ADD COLUMN quality_scanned INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE songs SET quality_class=2, quality_scanned=1 WHERE " +
                    "LOWER(filename) LIKE '%.dsf' OR LOWER(filename) LIKE '%.dff'");
            db.execSQL("UPDATE songs SET quality_class=1, quality_scanned=1 WHERE " +
                    "LOWER(filename) LIKE '%.mp3' OR LOWER(filename) LIKE '%.aac' OR LOWER(filename) LIKE '%.ogg'");
            oldVersion = 3;
        }
        if (oldVersion == 3 && newVersion >= 4) {
            addTrackDetails(db);
            oldVersion = 4;
        }
        if (oldVersion != newVersion) throw new IllegalStateException("Unsupported library database version: " + oldVersion + " -> " + newVersion);
    }

    ArrayList<LibraryStore.Song> load(String source) {
        ArrayList<LibraryStore.Song> songs = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("songs",
                new String[]{"uri", "title", "artist", "album", "filename", "duration", "modified", "quality_class", "size"},
                "source=?", new String[]{source}, null, null, "added DESC, title COLLATE NOCASE")) {
            while (cursor.moveToNext()) {
                songs.add(new LibraryStore.Song(Uri.parse(cursor.getString(0)), cursor.getString(1),
                        cursor.getString(2), cursor.getString(3), cursor.getString(4),
                        cursor.getLong(5), cursor.getLong(6), cursor.getLong(8), cursor.getInt(7)));
            }
        }
        return songs;
    }

    void applyCachedMediaDetails(ArrayList<LibraryStore.Song> songs) {
        if (songs.isEmpty()) return;
        HashMap<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < songs.size(); i++) positions.put(songs.get(i).uri.toString(), i);
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT uri,size,modified,title,artist,album,duration,audio_format,sample_rate,bit_depth " +
                "FROM track_details WHERE uri GLOB 'content://media/*'", null)) {
            while (rows.moveToNext()) {
                Integer position = positions.get(rows.getString(0));
                if (position == null) continue;
                LibraryStore.Song song = songs.get(position);
                if (song.size < 0 || song.modified < 0
                        || song.size != rows.getLong(1) || song.modified != rows.getLong(2)) continue;
                AudioFormatInfo format = new AudioFormatInfo(rows.getString(7), rows.getInt(8), rows.getInt(9));
                String cachedTitle = rows.getString(3);
                songs.set(position, new LibraryStore.Song(song.uri,
                        LibraryStore.isProviderId(song.uri, cachedTitle)
                                ? song.title : tagOrFallback(cachedTitle, song.title),
                        tagOrFallback(rows.getString(4), song.artist),
                        tagOrFallback(rows.getString(5), song.album), song.filename,
                        rows.getLong(6) > 0 ? rows.getLong(6) : song.duration,
                        song.modified, song.size, format.qualityClass()));
            }
        }
    }

    private static String tagOrFallback(String tag, String fallback) {
        return tag.isBlank() || "<unknown>".equals(tag) ? fallback : tag;
    }

    int countMissingQuality(String source) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM songs WHERE source=? AND quality_scanned=0", new String[]{source})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    int backfillQuality(Context context, String source, Progress progress) throws InterruptedException {
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> filenames = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("songs", new String[]{"uri", "filename"},
                "source=? AND quality_scanned=0", new String[]{source}, null, null, "added DESC")) {
            while (cursor.moveToNext()) {
                uris.add(cursor.getString(0));
                filenames.add(cursor.getString(1));
            }
        }
        SQLiteDatabase db = getWritableDatabase();
        int done = 0;
        for (int offset = 0; offset < uris.size(); offset += 40) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException(UiText.get(R.string.hifi_quality_detection_stopped_c6de16));
            int end = Math.min(uris.size(), offset + 40);
            ArrayList<AudioFormatInfo> results = new ArrayList<>(end - offset);
            for (int i = offset; i < end; i++) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException(UiText.get(R.string.hifi_quality_detection_stopped_c6de16));
                results.add(AudioFormatInfo.read(context, Uri.parse(uris.get(i)), filenames.get(i)));
            }
            db.beginTransaction();
            try {
                for (int i = offset; i < end; i++) {
                    AudioFormatInfo quality = results.get(i - offset);
                    ContentValues values = new ContentValues();
                    values.put("audio_format", quality.format());
                    values.put("sample_rate", quality.sampleRate());
                    values.put("bit_depth", quality.bitDepth());
                    values.put("quality_class", quality.qualityClass());
                    values.put("quality_scanned", 1);
                    db.update("songs", values, "uri=? AND quality_scanned=0", new String[]{uris.get(i)});
                }
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            done = end;
            progress.scanned(done);
        }
        return done;
    }

    void backfillTrackDetails(String source, TrackMetadataStore metadata) {
        ArrayList<String> missing = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT songs.uri FROM songs LEFT JOIN track_details " +
                "ON track_details.uri=songs.uri AND track_details.size=songs.size " +
                "AND track_details.modified=songs.modified WHERE songs.source=? AND track_details.uri IS NULL " +
                "ORDER BY songs.added DESC, songs.title COLLATE NOCASE", new String[]{source})) {
            while (rows.moveToNext()) missing.add(rows.getString(0));
        }
        for (String uri : missing) {
            if (Thread.currentThread().isInterrupted()) return;
            metadata.load(Uri.parse(uri));
        }
    }

    int scan(Context context, Uri tree, Progress progress) throws Exception {
        String source = tree.toString();
        long scanId = System.currentTimeMillis();
        SQLiteDatabase db = getWritableDatabase();
        ContentResolver resolver = context.getContentResolver();
        HashMap<String, MediaTags> mediaTags = loadMediaTags(context);
        ArrayDeque<Uri> folders = new ArrayDeque<>();
        folders.push(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)));
        int count = 0;
        db.beginTransaction();
        try {
            while (!folders.isEmpty()) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException(UiText.get(R.string.hifi_scanning_stopped_bf9060));
                Uri folder = folders.pop();
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                        DocumentsContract.getDocumentId(folder));
                String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED};
                try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
                    if (cursor == null) throw new IllegalStateException(UiText.get(R.string.hifi_cannot_access_folder_0acbaa) + folder);
                    while (cursor.moveToNext()) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException(UiText.get(R.string.hifi_scanning_stopped_bf9060));
                        String name = cursor.getString(1);
                        if (name == null || name.startsWith(".") || "__MACOSX".equalsIgnoreCase(name)) continue;
                        String mime = cursor.getString(2);
                        Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                            folders.push(uri);
                            continue;
                        }
                        if (!isAudio(name, mime)) continue;
                        long size = cursor.isNull(3) ? -1 : cursor.getLong(3);
                        long modified = cursor.isNull(4) ? -1 : cursor.getLong(4);
                        indexFile(db, context, uri, source, name, size, modified, scanId, mediaTags);
                        count++;
                        if (count % 25 == 0) progress.scanned(count);
                    }
                }
            }
            db.execSQL("DELETE FROM track_details WHERE uri IN (SELECT uri FROM songs WHERE source=? AND scan_id<>?)",
                    new Object[]{source, scanId});
            db.delete("songs", "source=? AND scan_id<>?", new String[]{source, Long.toString(scanId)});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        progress.scanned(count);
        return count;
    }

    private void indexFile(SQLiteDatabase db, Context context, Uri uri, String source,
                           String filename, long size, long modified, long scanId,
                           HashMap<String, MediaTags> mediaTags) {
        String key = uri.toString();
        try (Cursor old = db.query("songs", new String[]{"size", "modified"}, "uri=?",
                new String[]{key}, null, null, null)) {
            if (old.moveToFirst() && old.getLong(0) == size && old.getLong(1) == modified
                    && size >= 0 && modified > 0) {
                ContentValues refresh = new ContentValues();
                refresh.put("scan_id", scanId);
                refresh.put("source", source);
                db.update("songs", refresh, "uri=?", new String[]{key});
                return;
            }
        }
        String title = stripExtension(filename), artist = "Неизвестный исполнитель", album = "Неизвестный альбом";
        long duration = 0;
        String documentId = DocumentsContract.getDocumentId(uri);
        int colon = documentId.indexOf(':');
        MediaTags cached = colon < 0 ? null : mediaTags.get((documentId.substring(0, colon) + "/" +
                documentId.substring(colon + 1)).toLowerCase(Locale.ROOT));
        if (cached != null && (size < 0 || cached.size == size)) {
            title = clean(cached.title, title);
            artist = clean(cached.artist, artist);
            album = clean(cached.album, album);
            duration = cached.duration;
        } else {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(context, uri);
                title = clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), title);
                artist = clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST), artist);
                album = clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), album);
                String length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (length != null) duration = Long.parseLong(length);
            } catch (Exception ignored) { }
            finally { try { retriever.release(); } catch (Exception ignored) { } }
        }
        ContentValues values = new ContentValues();
        values.put("uri", key);
        values.put("source", source);
        values.put("title", title);
        values.put("artist", artist);
        values.put("album", album);
        values.put("filename", filename);
        values.put("duration", duration);
        values.put("added", modified > 0 ? modified / 1000 : 0);
        values.put("size", size);
        values.put("modified", modified);
        values.put("scan_id", scanId);
        AudioFormatInfo quality = AudioFormatInfo.read(context, uri, filename);
        values.put("audio_format", quality.format());
        values.put("sample_rate", quality.sampleRate());
        values.put("bit_depth", quality.bitDepth());
        values.put("quality_class", quality.qualityClass());
        values.put("quality_scanned", 1);
        db.delete("track_details", "uri=?", new String[]{key});
        db.insertWithOnConflict("songs", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private HashMap<String, MediaTags> loadMediaTags(Context context) {
        HashMap<String, MediaTags> tags = new HashMap<>();
        String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return tags;
        String[] columns = {MediaStore.Audio.Media.VOLUME_NAME, MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE};
        try (Cursor cursor = context.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                columns, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null)) {
            if (cursor == null) return tags;
            while (cursor.moveToNext()) {
                String volume = cursor.getString(0), path = cursor.getString(1), filename = cursor.getString(2);
                if (volume == null || path == null || filename == null) continue;
                String key = (volume + "/" + path + filename).toLowerCase(Locale.ROOT);
                tags.put(key, new MediaTags(cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getLong(6), cursor.getLong(7)));
            }
        } catch (Exception ignored) { }
        return tags;
    }

    private static final class MediaTags {
        final String title, artist, album;
        final long duration, size;
        MediaTags(String title, String artist, String album, long duration, long size) {
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.duration = duration;
            this.size = size;
        }
    }

    private static String clean(String value, String fallback) {
        return value == null || value.isBlank() || "<unknown>".equals(value) ? fallback : value;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static boolean isAudio(String name, String mime) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("._")) return false;
        return lower.endsWith(".flac") || lower.endsWith(".wav") || lower.endsWith(".mp3") ||
                lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".ogg") ||
                lower.endsWith(".aiff") || lower.endsWith(".aif") || lower.endsWith(".ape") ||
                lower.endsWith(".dsf") || lower.endsWith(".dff") ||
                (mime != null && mime.startsWith("audio/"));
    }
}
