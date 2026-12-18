package dev.hificontrol.n6launcher;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Size;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Objects;

/** Persistent file metadata and playback artwork. Call from a worker thread. */
final class TrackMetadataStore {
    static final class Track {
        final String title;
        final String artist;
        final String album;
        final String albumArtist;
        final String composer;
        final String genre;
        final String year;
        final String trackNumber;
        final String discNumber;
        final String filename;
        final String mime;
        final long duration;
        final int bitrate;
        final long size;
        final long modified;
        final AudioFormatInfo format;

        Track(String title, String artist, String album, String albumArtist, String composer,
                 String genre, String year, String trackNumber, String discNumber, String filename,
                 String mime, long duration, int bitrate, long size, long modified, AudioFormatInfo format) {
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.albumArtist = albumArtist;
            this.composer = composer;
            this.genre = genre;
            this.year = year;
            this.trackNumber = trackNumber;
            this.discNumber = discNumber;
            this.filename = filename;
            this.mime = mime;
            this.duration = duration;
            this.bitrate = bitrate;
            this.size = size;
            this.modified = modified;
            this.format = format;
        }
    }

    private static final class FileInfo {
        final String title;
        final String artist;
        final String album;
        final String filename;
        final long duration;
        final long size;
        final long modified;
        final AudioFormatInfo format;

        FileInfo(String title, String artist, String album, String filename,
                            long duration, long size, long modified, AudioFormatInfo format) {
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.filename = filename;
            this.duration = duration;
            this.size = size;
            this.modified = modified;
            this.format = format;
        }
    }
    private static final String[] TAG_COLUMNS = {"title", "artist", "album", "album_artist",
            "composer", "genre", "year", "track_number", "disc_number", "mime"};
    private static final int[] TAG_KEYS = {MediaMetadataRetriever.METADATA_KEY_TITLE,
            MediaMetadataRetriever.METADATA_KEY_ARTIST, MediaMetadataRetriever.METADATA_KEY_ALBUM,
            MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, MediaMetadataRetriever.METADATA_KEY_COMPOSER,
            MediaMetadataRetriever.METADATA_KEY_GENRE, MediaMetadataRetriever.METADATA_KEY_YEAR,
            MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER,
            MediaMetadataRetriever.METADATA_KEY_MIMETYPE};
    private final Context context;
    private final LibraryDatabase library;
    private final ArtworkDatabase artwork;

    TrackMetadataStore(Context context, LibraryDatabase library, ArtworkDatabase artwork) {
        this.context = context.getApplicationContext();
        this.library = library;
        this.artwork = artwork;
    }

    static void createTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE track_details (uri TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, " +
                "artist TEXT NOT NULL, album TEXT NOT NULL, album_artist TEXT NOT NULL, composer TEXT NOT NULL, " +
                "genre TEXT NOT NULL, year TEXT NOT NULL, track_number TEXT NOT NULL, disc_number TEXT NOT NULL, " +
                "mime TEXT NOT NULL, filename TEXT NOT NULL, duration INTEGER NOT NULL, bitrate INTEGER NOT NULL, " +
                "size INTEGER NOT NULL, modified INTEGER NOT NULL, audio_format TEXT NOT NULL, " +
                "sample_rate INTEGER NOT NULL, bit_depth INTEGER NOT NULL)");
    }

    Track load(Uri uri) {
        String key = uri.toString();
        FileInfo indexed = null;
        try { indexed = indexedFile(key); }
        catch (RuntimeException ignored) { }
        FileInfo file = indexed == null ? unindexedFile(uri) : indexed;
        try {
            Track cached = get(key, file);
            if (cached != null && !LibraryStore.isProviderId(uri, cached.title)) return cached;
        } catch (RuntimeException ignored) { }

        return readTrack(uri, file, indexed, null);
    }

    private static final class EmbeddedCover {
        Bitmap bitmap;
        boolean inspected;
    }

    private Track readTrack(Uri uri, FileInfo file, FileInfo indexed, EmbeddedCover cover) {
        String key = uri.toString();
        String[] tags = {LibraryStore.titleOrFallback(uri, file.title), file.artist, file.album,
                "", "", "", "", "", "", ""};
        long duration = file.duration;
        int bitrate = 0;
        boolean read = false;
        try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
            reader.setDataSource(context, uri);
            for (int i = 0; i < TAG_KEYS.length; i++) {
                String value = reader.extractMetadata(TAG_KEYS[i]);
                if (value != null && !value.isBlank()) tags[i] = value;
            }
            duration = number(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), duration);
            bitrate = (int) Math.min(Integer.MAX_VALUE,
                    number(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE), 0));
            read = true;
            if (cover != null) readEmbeddedCover(reader, cover);
        } catch (Exception ignored) {
            // A file on a disconnected card may be available on the next attempt.
        }
        AudioFormatInfo format = file.format == null ? AudioFormatInfo.read(context, uri, file.filename) : file.format;
        Track track = new Track(tags[0], tags[1], tags[2], tags[3], tags[4], tags[5], tags[6], tags[7],
                tags[8], file.filename, tags[9], duration, bitrate, file.size, file.modified, format);
        if ((read || format.sampleRate() > 0) && hasFingerprint(file)
                && !Thread.currentThread().isInterrupted()) {
            try { save(key, indexed, tags, track); }
            catch (RuntimeException e) { android.util.Log.w("HiFiMusicDb", "Cannot save track metadata", e); }
        }
        return track;
    }

    private Track get(String uri, FileInfo file) {
        boolean fingerprintKnown = hasFingerprint(file);
        // After boot the MediaStore volume may not be mounted yet. Its cached metadata remains usable.
        String condition = fingerprintKnown ? "uri=? AND size=? AND modified=?" : "uri=?";
        String[] arguments = fingerprintKnown
                ? new String[]{uri, Long.toString(file.size), Long.toString(file.modified)}
                : new String[]{uri};
        try (Cursor row = library.getReadableDatabase().rawQuery(
                "SELECT title,artist,album,album_artist,composer,genre,year,track_number,disc_number," +
                "filename,mime,duration,bitrate,audio_format,sample_rate,bit_depth,size,modified FROM track_details " +
                "WHERE " + condition, arguments)) {
            if (!row.moveToFirst()) return null;
            return new Track(row.getString(0), row.getString(1), row.getString(2), row.getString(3),
                    row.getString(4), row.getString(5), row.getString(6), row.getString(7), row.getString(8),
                    row.getString(9), row.getString(10), row.getLong(11), row.getInt(12), row.getLong(16), row.getLong(17),
                    new AudioFormatInfo(row.getString(13), row.getInt(14), row.getInt(15)));
        }
    }

    private static boolean hasFingerprint(FileInfo file) {
        return file.size > 0 && file.modified > 0;
    }

    boolean warmMediaStoreTrack(LibraryStore.Song song, CancellationSignal cancellation) {
        FileInfo file = new FileInfo(song.title, song.artist, song.album, song.filename,
                song.duration, song.size, song.modified, null);
        if (!hasFingerprint(file)) return false;
        cancellation.throwIfCanceled();
        String key = song.uri.toString();
        Track track = get(key, file);
        boolean metadataMissing = track == null || LibraryStore.isProviderId(song.uri, track.title);
        boolean coverMissing = !artwork.hasTrackCover(key, song.size, song.modified);
        if (metadataMissing) {
            EmbeddedCover cover = coverMissing ? new EmbeddedCover() : null;
            try {
                track = readTrack(song.uri, file, null, cover);
                if (cover != null) {
                    cover.bitmap = finishCover(song.uri, track, cover, cancellation);
                }
            } finally {
                if (cover != null && cover.bitmap != null) cover.bitmap.recycle();
            }
        } else if (coverMissing) {
            Bitmap bitmap = cover(song.uri, track, cancellation);
            if (bitmap != null) bitmap.recycle();
        }
        return metadataMissing;
    }

    private FileInfo indexedFile(String uri) {
        return indexedFile(library.getReadableDatabase(), uri);
    }

    private FileInfo indexedFile(SQLiteDatabase db, String uri) {
        try (Cursor row = db.rawQuery("SELECT title,artist,album,filename,duration,size,modified," +
                "audio_format,sample_rate,bit_depth FROM songs WHERE uri=?", new String[]{uri})) {
            if (!row.moveToFirst()) return null;
            AudioFormatInfo format = row.getString(7).isEmpty() ? null
                    : new AudioFormatInfo(row.getString(7), row.getInt(8), row.getInt(9));
            return new FileInfo(row.getString(0), row.getString(1), row.getString(2), row.getString(3),
                    row.getLong(4), row.getLong(5), row.getLong(6), format);
        }
    }

    private FileInfo unindexedFile(Uri uri) {
        String filename = "", title = "", artist = "", album = "";
        long size = -1, modified = -1, duration = 0;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            if (file.isFile()) {
                filename = file.getName();
                size = file.length();
                modified = file.lastModified();
            }
        } else if ("content".equals(uri.getScheme())) {
            boolean document = DocumentsContract.isDocumentUri(context, uri);
            String dateColumn = document ? DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    : MediaStore.MediaColumns.DATE_MODIFIED;
            boolean audio = MediaStore.AUTHORITY.equals(uri.getAuthority());
            String[] columns = audio ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, dateColumn,
                    MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION}
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, dateColumn};
            try (Cursor row = context.getContentResolver().query(uri, columns, null, null, null)) {
                if (row != null && row.moveToFirst()) {
                    int name = row.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int bytes = row.getColumnIndex(OpenableColumns.SIZE);
                    int date = row.getColumnIndex(dateColumn);
                    if (name >= 0 && !row.isNull(name)) filename = row.getString(name);
                    if (bytes >= 0 && !row.isNull(bytes)) size = row.getLong(bytes);
                    if (date >= 0 && !row.isNull(date)) modified = row.getLong(date) * (document ? 1 : 1000);
                    if (audio) {
                        title = providerTag(row.getString(3));
                        artist = providerTag(row.getString(4));
                        album = providerTag(row.getString(5));
                        duration = row.getLong(6);
                    }
                }
            } catch (RuntimeException ignored) { }
        }
        if (LibraryStore.isProviderId(uri, filename)) filename = "";
        if (title.isEmpty() || LibraryStore.isProviderId(uri, title)) title = filename;
        return new FileInfo(LibraryStore.titleOrFallback(uri, title), artist, album, filename,
                duration, size, modified, null);
    }

    private static String providerTag(String value) {
        return value == null || MediaStore.UNKNOWN_STRING.equals(value) ? "" : value;
    }

    private void save(String key, FileInfo indexed, String[] tags, Track track) {
        ContentValues values = new ContentValues();
        values.put("uri", key);
        for (int i = 0; i < TAG_COLUMNS.length; i++) values.put(TAG_COLUMNS[i], tags[i]);
        values.put("filename", track.filename);
        values.put("duration", track.duration);
        values.put("bitrate", track.bitrate);
        values.put("size", track.size);
        values.put("modified", track.modified);
        values.put("audio_format", track.format.format());
        values.put("sample_rate", track.format.sampleRate());
        values.put("bit_depth", track.format.bitDepth());
        SQLiteDatabase db = library.getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            FileInfo latest = indexedFile(db, key);
            if (latest == null ? indexed == null
                    : indexed != null && latest.size == indexed.size && latest.modified == indexed.modified) {
                db.insertWithOnConflict("track_details", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    Bitmap cover(Uri uri, Track track, CancellationSignal cancellation) {
        String key = uri.toString();
        byte[] stored = null;
        boolean cacheable = track.size > 0 && track.modified > 0;
        try { if (cacheable) stored = artwork.getTrackCover(key, track.size, track.modified); }
        catch (RuntimeException ignored) { }
        if (stored != null) {
            if (stored.length == 0) return null;
            Bitmap cached = BitmapFactory.decodeByteArray(stored, 0, stored.length);
            if (cached != null) return cached;
        }
        cancellation.throwIfCanceled();
        EmbeddedCover cover = new EmbeddedCover();
        try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
            reader.setDataSource(context, uri);
            readEmbeddedCover(reader, cover);
        } catch (IOException | RuntimeException ignored) { }
        return finishCover(uri, track, cover, cancellation);
    }

    private void readEmbeddedCover(MediaMetadataRetriever reader, EmbeddedCover cover) {
        byte[] picture = reader.getEmbeddedPicture();
        cover.inspected = true;
        if (picture == null) return;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 768) {
            options.inSampleSize *= 2;
        }
        cover.bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.length, options);
    }

    private Bitmap finishCover(Uri uri, Track track, EmbeddedCover cover, CancellationSignal cancellation) {
        try {
            cancellation.throwIfCanceled();
            if (cover.bitmap == null) {
                try { cover.bitmap = context.getContentResolver().loadThumbnail(uri, new Size(512, 512), cancellation); }
                catch (IOException | RuntimeException ignored) { }
            }
            cancellation.throwIfCanceled();
        } catch (android.os.OperationCanceledException e) {
            if (cover.bitmap != null) {
                cover.bitmap.recycle();
                cover.bitmap = null;
            }
            throw e;
        }
        Bitmap bitmap = cover.bitmap;
        if (track.size <= 0 || track.modified <= 0) return bitmap;
        String key = uri.toString();
        try {
            if (bitmap != null) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                if (bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, bytes)) {
                    artwork.putTrackCover(key, track.size, track.modified, bytes.toByteArray());
                }
            } else if (cover.inspected) {
                artwork.putTrackCover(key, track.size, track.modified, null);
            }
        } catch (RuntimeException e) { android.util.Log.w("HiFiMusicDb", "Cannot save playback artwork", e); }
        return bitmap;
    }

    private static long number(String value, long fallback) {
        if (value == null) return fallback;
        try { return Long.parseLong(value); } catch (NumberFormatException ignored) { return fallback; }
    }
}
