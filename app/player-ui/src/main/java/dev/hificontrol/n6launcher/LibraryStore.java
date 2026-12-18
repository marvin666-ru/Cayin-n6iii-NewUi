package dev.hificontrol.n6launcher;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Locale;

final class LibraryStore {
    static final class Song {
        final Uri uri;
        final String title, artist, album, filename;
        final long duration, modified, size;
        final int qualityClass;
        final String sortableTitle;
        private String[] searchFields;

        Song(Uri uri, String title, String artist, String album, String filename, long duration, long modified) {
            this(uri, title, artist, album, filename, duration, modified, 0);
        }

        Song(Uri uri, String title, String artist, String album, String filename,
             long duration, long modified, int qualityClass) {
            this(uri, title, artist, album, filename, duration, modified, -1, qualityClass);
        }

        Song(Uri uri, String title, String artist, String album, String filename,
             long duration, long modified, long size, int qualityClass) {
            this.uri = uri;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.filename = filename;
            this.duration = duration;
            this.modified = modified;
            this.size = size;
            this.qualityClass = qualityClass;
            sortableTitle = title.toLowerCase(Locale.ROOT);
        }

        boolean matchesSearch(String query) {
            if (sortableTitle.contains(query)) return true;
            if (searchFields == null) {
                searchFields = new String[]{artist.toLowerCase(Locale.ROOT),
                        album.toLowerCase(Locale.ROOT), filename.toLowerCase(Locale.ROOT)};
            }
            for (String field : searchFields) {
                if (field.contains(query)) return true;
            }
            return false;
        }
    }

    static ArrayList<Song> load(Context context) {
        ArrayList<Song> songs = new ArrayList<>();
        String[] columns = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.SIZE
        };
        // The merged external collection includes internal shared storage and mounted microSD volumes.
        // Keep the existing URI shape so saved queues and playlists still resolve.
        Uri audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String selection = MediaStore.Audio.Media.IS_MUSIC + "!=0 OR "
                + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
        try (Cursor cursor = context.getContentResolver().query(audio,
                columns, selection, new String[]{Environment.DIRECTORY_MUSIC + "/%"},
                MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (cursor == null) return songs;
            while (cursor.moveToNext()) {
                String filename = cursor.getString(4);
                if (filename == null || filename.startsWith(".")) continue;
                long id = cursor.getLong(0);
                String title = clean(cursor.getString(1), filename);
                String artist = clean(cursor.getString(2), "Неизвестный исполнитель");
                String album = clean(cursor.getString(3), "Неизвестный альбом");
                Uri uri = ContentUris.withAppendedId(audio, id);
                if (isProviderId(uri, title)) title = filename;
                songs.add(new Song(uri, title, artist, album, filename,
                        cursor.getLong(5), cursor.isNull(6) ? -1 : cursor.getLong(6) * 1000,
                        cursor.isNull(7) ? -1 : cursor.getLong(7), 0));
            }
        } catch (RuntimeException e) {
            android.util.Log.w("HiFiMusicDb", "Cannot read MediaStore audio", e);
        }
        try { LibraryDatabase.get(context).applyCachedMediaDetails(songs); }
        catch (RuntimeException e) { android.util.Log.w("HiFiMusicDb", "Cannot read cached media details", e); }
        return songs;
    }

    static boolean isProviderId(Uri uri, String value) {
        return value != null && "content".equals(uri.getScheme())
                && value.equals(uri.getLastPathSegment());
    }

    static String fallbackTitle(Uri uri) {
        String filename = "file".equals(uri.getScheme()) ? uri.getLastPathSegment() : null;
        return clean(filename, UiText.get(R.string.hifi_audio_file_e5f035));
    }

    static String titleOrFallback(Uri uri, String value) {
        return isProviderId(uri, value) ? fallbackTitle(uri) : clean(value, fallbackTitle(uri));
    }

    private static String clean(String value, String fallback) {
        return value == null || value.isEmpty() || value.equals("<unknown>") ? fallback : value;
    }
}
