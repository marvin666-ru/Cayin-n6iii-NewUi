package dev.hificontrol.n6launcher;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;

/** Prepared once after loading the database, then reused by every library screen. */
final class LibraryIndex {
    final ArrayList<LibraryStore.Song> songs;
    final ArrayList<LibraryStore.Song> titleSortedSongs;
    final ArrayList<LibraryStore.Song> hiResSongs = new ArrayList<>();
    final LinkedHashMap<String, ArrayList<LibraryStore.Song>> albums = new LinkedHashMap<>();
    final LinkedHashMap<String, ArrayList<LibraryStore.Song>> artists = new LinkedHashMap<>();
    final HashMap<String, ArrayList<String>> artistAlbums = new HashMap<>();
    final HashMap<String, ArrayList<LibraryStore.Song>> artistCovers = new HashMap<>();
    final HashMap<String, Uri> albumArtUris;
    final HashMap<String, LibraryStore.Song> trackByUri = new HashMap<>();
    final ArrayList<String> albumKeys;
    final ArrayList<String> artistKeys;

    LibraryIndex(ArrayList<LibraryStore.Song> songs, HashMap<String, Uri> albumArtUris) {
        this.songs = songs;
        this.albumArtUris = albumArtUris;
        titleSortedSongs = new ArrayList<>(songs);
        titleSortedSongs.sort(Comparator.comparing(s -> s.sortableTitle));
        HashMap<String, HashSet<String>> seenArtistAlbums = new HashMap<>();
        for (LibraryStore.Song song : songs) {
            if (song.qualityClass == 2) hiResSongs.add(song);
            String albumKey = albumKey(song);
            trackByUri.put(song.uri.toString(), song);
            albums.computeIfAbsent(albumKey, ignored -> new ArrayList<>()).add(song);
            artists.computeIfAbsent(song.artist, ignored -> new ArrayList<>()).add(song);
            ArrayList<LibraryStore.Song> covers = artistCovers.computeIfAbsent(song.artist, ignored -> new ArrayList<>());
            if (covers.size() < 4 && seenArtistAlbums.computeIfAbsent(song.artist, ignored -> new HashSet<>()).add(albumKey))
                covers.add(song);
        }
        albumKeys = new ArrayList<>(albums.keySet());
        artistKeys = new ArrayList<>(artists.keySet());
        albumKeys.sort(String.CASE_INSENSITIVE_ORDER);
        for (String albumKey : albumKeys) {
            String artist = albums.get(albumKey).get(0).artist;
            artistAlbums.computeIfAbsent(artist, ignored -> new ArrayList<>()).add(albumKey);
        }
        artistKeys.sort(String.CASE_INSENSITIVE_ORDER);
    }

    static String albumKey(LibraryStore.Song song) { return song.album + "\u001f" + song.artist; }

    static HashMap<String, Uri> loadAlbumArtUris(Context context) {
        HashMap<String, Uri> art = new HashMap<>();
        String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return art;
        String[] columns = {MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM, MediaStore.Audio.Albums.ARTIST};
        try (Cursor cursor = context.getContentResolver().query(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                columns, null, null, null)) {
            if (cursor == null) return art;
            Uri base = Uri.parse("content://media/external/audio/albumart");
            while (cursor.moveToNext()) {
                String album = cursor.getString(1), artist = cursor.getString(2);
                if (album != null && artist != null)
                    art.put(album + "\u001f" + artist, ContentUris.withAppendedId(base, cursor.getLong(0)));
            }
        } catch (Exception ignored) { }
        return art;
    }
}
