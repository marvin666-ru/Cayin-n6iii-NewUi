package dev.hificontrol.n6launcher;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;

/** One row per track, shared by recent plays and frequency sorting. */
final class PlayHistory extends SQLiteOpenHelper {
    PlayHistory(Context context) { super(context, "play_history.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE plays (uri TEXT PRIMARY KEY, title TEXT NOT NULL, "
                + "last_played INTEGER NOT NULL, plays INTEGER NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported play history version");
    }

    void record(String uri, String title, long time) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("uri", uri);
            values.put("title", title);
            values.put("last_played", time);
            db.insertWithOnConflict("plays", null, values, SQLiteDatabase.CONFLICT_IGNORE);
            db.execSQL("UPDATE plays SET title=?, last_played=?, plays=plays+1 WHERE uri=?",
                    new Object[]{title, time, uri});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    ArrayList<SavedMusicStore.Track> tracks(boolean frequent) {
        ArrayList<SavedMusicStore.Track> result = new ArrayList<>();
        String order = frequent ? "plays DESC, last_played DESC, uri" : "last_played DESC, uri";
        try (Cursor cursor = getReadableDatabase().query("plays", new String[]{"uri", "title"}, null, null, null, null, order)) {
            while (cursor.moveToNext()) result.add(new SavedMusicStore.Track(cursor.getString(0), cursor.getString(1)));
        }
        return result;
    }
}
