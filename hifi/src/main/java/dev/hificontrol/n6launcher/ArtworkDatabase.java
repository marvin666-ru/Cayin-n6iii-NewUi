package dev.hificontrol.n6launcher;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Small album thumbnail store. A zero-length blob records a confirmed missing cover. */
final class ArtworkDatabase extends SQLiteOpenHelper {
    private static ArtworkDatabase instance;

    static synchronized ArtworkDatabase get(Context context) {
        if (instance == null) instance = new ArtworkDatabase(context.getApplicationContext());
        return instance;
    }

    private ArtworkDatabase(Context context) {
        super(context, "music-covers.db", null, 2);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE covers (cache_key TEXT PRIMARY KEY, jpeg BLOB NOT NULL)");
        createTrackCovers(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1 && newVersion == 2) createTrackCovers(db);
        else throw new IllegalStateException("Unsupported artwork database version: " + oldVersion);
    }

    private static void createTrackCovers(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE track_covers (uri TEXT PRIMARY KEY NOT NULL, size INTEGER NOT NULL, " +
                "modified INTEGER NOT NULL, cache_key TEXT)");
        db.execSQL("CREATE INDEX track_covers_image ON track_covers(cache_key)");
    }

    byte[] getTrackCover(String uri, long size, long modified) {
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT track_covers.cache_key,covers.jpeg FROM track_covers " +
                "LEFT JOIN covers ON covers.cache_key=track_covers.cache_key " +
                "WHERE track_covers.uri=? AND track_covers.size=? AND track_covers.modified=?",
                new String[]{uri, Long.toString(size), Long.toString(modified)})) {
            if (!row.moveToFirst()) return null;
            return row.isNull(0) ? new byte[0] : row.getBlob(1);
        }
    }

    boolean hasTrackCover(String uri, long size, long modified) {
        try (Cursor row = getReadableDatabase().rawQuery(
                "SELECT 1 FROM track_covers WHERE uri=? AND size=? AND modified=?",
                new String[]{uri, Long.toString(size), Long.toString(modified)})) {
            return row.moveToFirst();
        }
    }

    void putTrackCover(String uri, long size, long modified, byte[] jpeg) {
        String key = jpeg == null ? null : coverKey(jpeg);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            String previous = null;
            try (Cursor row = db.rawQuery("SELECT cache_key FROM track_covers WHERE uri=?", new String[]{uri})) {
                if (row.moveToFirst()) previous = row.getString(0);
            }
            if (jpeg != null) {
                ContentValues image = new ContentValues();
                image.put("cache_key", key);
                image.put("jpeg", jpeg);
                db.insertWithOnConflict("covers", null, image, SQLiteDatabase.CONFLICT_IGNORE);
            }
            ContentValues link = new ContentValues();
            link.put("uri", uri);
            link.put("size", size);
            link.put("modified", modified);
            link.put("cache_key", key);
            db.insertWithOnConflict("track_covers", null, link, SQLiteDatabase.CONFLICT_REPLACE);
            if (previous != null && !previous.equals(key)) {
                db.delete("covers", "cache_key=? AND NOT EXISTS " +
                        "(SELECT 1 FROM track_covers WHERE cache_key=?)", new String[]{previous, previous});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static String coverKey(byte[] jpeg) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(jpeg);
            return "track:" + android.util.Base64.encodeToString(hash,
                    android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    byte[] get(String key) {
        try (Cursor cursor = getReadableDatabase().query("covers", new String[]{"jpeg"}, "cache_key=?",
                new String[]{key}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getBlob(0) : null;
        }
    }

    boolean contains(String key) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT 1 FROM covers WHERE cache_key=?", new String[]{key})) {
            return cursor.moveToFirst();
        }
    }

    void put(String key, byte[] jpeg) {
        ContentValues values = new ContentValues();
        values.put("cache_key", key);
        values.put("jpeg", jpeg);
        getWritableDatabase().insertWithOnConflict("covers", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    void delete(String key) {
        getWritableDatabase().delete("covers", "cache_key=?", new String[]{key});
    }
}
