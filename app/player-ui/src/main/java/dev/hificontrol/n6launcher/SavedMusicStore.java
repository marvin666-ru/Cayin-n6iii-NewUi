package dev.hificontrol.n6launcher;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

final class SavedMusicStore extends SQLiteOpenHelper {
    static final long FAVORITES = 0;
    static final long NO_PLAYLIST = -1;

    static final class Playlist {
        final long id;
        final String name;
        final int trackCount;

        Playlist(long id, String name, int trackCount) {
            this.id = id;
            this.name = name;
            this.trackCount = trackCount;
        }
    }

    static final class Track {
        final String uri;
        final String title;

        Track(String uri, String title) {
            this.uri = uri;
            this.title = title;
        }
    }

    SavedMusicStore(Context context) {
        super(context, "saved_music.db", null, 1);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT COLLATE NOCASE UNIQUE NOT NULL)");
        db.execSQL("INSERT INTO playlists (id, name) VALUES (0, '')");
        db.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER NOT NULL "
                + "REFERENCES playlists(id) ON DELETE CASCADE, uri TEXT NOT NULL, title TEXT NOT NULL, UNIQUE(playlist_id, uri))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported saved music database version: " + oldVersion);
    }

    ArrayList<Playlist> playlists() {
        ArrayList<Playlist> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, COUNT(e.id) FROM playlists p LEFT JOIN entries e "
                        + "ON e.playlist_id=p.id WHERE p.id>0 GROUP BY p.id ORDER BY p.name COLLATE NOCASE", null)) {
            while (cursor.moveToNext()) result.add(new Playlist(cursor.getLong(0), cursor.getString(1), cursor.getInt(2)));
        }
        return result;
    }

    ArrayList<Track> tracks(long playlistId) {
        ArrayList<Track> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("entries", new String[]{"uri", "title"},
                "playlist_id=?", playlistArgs(playlistId), null, null, "id ASC")) {
            while (cursor.moveToNext()) result.add(new Track(cursor.getString(0), cursor.getString(1)));
        }
        return result;
    }

    boolean contains(long playlistId, String uri) {
        try (Cursor cursor = getReadableDatabase().query("entries", new String[]{"id"},
                "playlist_id=? AND uri=?", trackArgs(playlistId, uri), null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    boolean add(long playlistId, String uri, String title) {
        return insertTrack(getWritableDatabase(), playlistId, uri, title);
    }

    private boolean insertTrack(SQLiteDatabase db, long playlistId, String uri, String title) {
        ContentValues values = new ContentValues();
        values.put("playlist_id", playlistId);
        values.put("uri", uri);
        values.put("title", title);
        return db.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    long create(String name, Track firstTrack) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("name", name);
            long id = db.insertOrThrow("playlists", null, values);
            if (firstTrack != null && !insertTrack(db, id, firstTrack.uri, firstTrack.title)) {
                throw new IllegalStateException("First track could not be saved");
            }
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    void addAll(long playlistId, List<Track> tracks) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Track track : tracks) insertTrack(db, playlistId, track.uri, track.title);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void removeAll(long playlistId, List<String> uris) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String uri : uris) db.delete("entries", "playlist_id=? AND uri=?", trackArgs(playlistId, uri));
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    boolean move(long playlistId, List<Track> snapshot, int from, int to) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ArrayList<Track> current = tracks(playlistId);
            if (current.size() != snapshot.size()) return false;
            for (int i = 0; i < current.size(); i++) if (!current.get(i).uri.equals(snapshot.get(i).uri)) return false;
            if (from < 0 || from >= current.size() || to < 0 || to >= current.size()) return false;
            current.add(to, current.remove(from));
            db.delete("entries", "playlist_id=?", playlistArgs(playlistId));
            for (Track track : current) {
                if (!insertTrack(db, playlistId, track.uri, track.title)) {
                    throw new IllegalStateException("Could not save the new playlist order");
                }
            }
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    void rename(long playlistId, String name) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        getWritableDatabase().update("playlists", values, "id=? AND id>0", playlistArgs(playlistId));
    }

    void remove(long playlistId, String uri) {
        getWritableDatabase().delete("entries", "playlist_id=? AND uri=?", trackArgs(playlistId, uri));
    }

    void delete(long playlistId) {
        getWritableDatabase().delete("playlists", "id=? AND id>0", playlistArgs(playlistId));
    }

    private String[] playlistArgs(long playlistId) {
        return new String[]{Long.toString(playlistId)};
    }

    private String[] trackArgs(long playlistId, String uri) {
        return new String[]{Long.toString(playlistId), uri};
    }
}
