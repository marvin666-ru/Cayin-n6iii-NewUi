package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Browsing state belongs to one Bluetooth connection. Only indices and revisions leave the player. */
final class RemoteLibrary implements AutoCloseable {
    static final String SAVED_CHANGED = "dev.hificontrol.n6launcher.REMOTE_SAVED_CHANGED";
    private static final int PAGE_SIZE = 50;
    private static final int LYRIC_LIMIT = 48_000;

    static final class Playback {
        final String uri, title;
        final int index, size, mode;
        final long revision;
        Playback(String uri, String title, int index, int size, long revision, int mode) {
            this.uri = uri;
            this.title = title;
            this.index = index;
            this.size = size;
            this.revision = revision;
            this.mode = mode;
        }
    }

    record QueuePage(Playback playback, int offset, List<String> entries) { }

    private static final class Entry {
        final String kind, title, subtitle, uri, key;
        final long duration;
        Entry(String kind, String title, String subtitle, String uri, String key, long duration) {
            this.kind = kind;
            this.title = title;
            this.subtitle = subtitle;
            this.uri = uri;
            this.key = key;
            this.duration = duration;
        }
    }

    private final PlayerService service;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LibraryDatabase database;
    private final SavedMusicStore saved;
    private LibraryIndex index;
    private String indexedSource;
    private long indexUpdated;
    private String tree = "";
    private String kind = "", container = "", query = "", title = "";
    private List<Entry> view = Collections.emptyList();
    private final java.util.ArrayDeque<String[]> history = new java.util.ArrayDeque<>();
    private long revision;
    private long currentPlaylist = -1;
    private String favoriteUri = "";
    private volatile long favoriteUpdated;
    private boolean favorite;
    private volatile boolean closed;

    RemoteLibrary(PlayerService service) {
        this.service = service;
        context = service.getApplicationContext();
        prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE);
        database = LibraryDatabase.get(context);
        saved = new SavedMusicStore(context);
    }

    void publish(JSONObject state) throws JSONException {
        Playback playback = onPlayer(service::remotePlayback);
        long now = SystemClock.elapsedRealtime();
        if (!playback.uri.equals(favoriteUri) || now >= favoriteUpdated) {
            favoriteUri = playback.uri;
            favorite = !favoriteUri.isEmpty() && saved.contains(SavedMusicStore.FAVORITES, favoriteUri);
            favoriteUpdated = now + 1600;
        }
        state.put("queueRevision", playback.revision).put("queueTotal", playback.size)
                .put("queueIndex", playback.index).put("playMode", playback.mode).put("favorite", favorite);
    }

    static boolean supports(String name) {
        return switch (name) {
            case "library", "libraryOpen", "libraryMore", "libraryPlayAll", "libraryBack", "queuePage", "queuePlay",
                 "queueRemove", "queueMove", "queueAdd", "playMode", "favorite", "lyrics",
                 "playlistCreate", "playlistRename", "playlistDelete", "playlistAdd", "playlistRemove", "playlistChoices" -> true;
            default -> false;
        };
    }

    synchronized JSONObject command(String name, JSONObject request) throws JSONException {
        JSONObject out = new JSONObject().put("type", "libraryResult").put("version", 1)
                .put("requestId", request.optLong("requestId")).put("command", name);
        try {
            switch (name) {
                case "library" -> {
                    history.clear();
                    browse(request.optString("kind"), "", request.optString("query"));
                    page(out, 0);
                }
                case "libraryMore" -> {
                    requireView(request);
                    page(out, request.optInt("offset"));
                }
                case "libraryOpen" -> {
                    Entry entry = entry(request);
                    if ("song".equals(entry.kind)) play(request.optInt("index"));
                    else {
                        history.push(new String[]{kind, container, query});
                        browse(entry.kind, entry.key, "");
                        page(out, 0);
                    }
                }
                case "libraryBack" -> {
                    if (!history.isEmpty()) {
                        String[] previous = history.pop();
                        browse(previous[0], previous[1], previous[2]);
                    }
                    page(out, 0);
                }
                case "libraryPlayAll" -> { requireView(request); play(0); }
                case "queuePage" -> queuePage(out, request.optInt("offset", -1));
                case "queuePlay" -> requireChange(onPlayer(() -> service.remoteQueue().playQueueIndex(
                        request.optInt("index", -1), request.optLong("revision", -1))));
                case "queueRemove" -> requireChange(onQueueEdit(() -> service.remoteQueue().remove(
                        request.optInt("index", -1), request.optLong("revision", -1))));
                case "queueMove" -> requireChange(onQueueEdit(() -> service.remoteQueue().move(request.optInt("index", -1),
                        request.optInt("to", -1), request.optLong("revision", -1))));
                case "queueAdd" -> {
                    Entry track = mutationTrack(request);
                    requireChange(onQueueEdit(() -> service.remoteQueue().enqueue(track.uri, request.optBoolean("next"))));
                }
                case "playMode" -> {
                    int mode = request.optInt("value", -1);
                    if (mode < 0 || mode > 3) throw new IllegalArgumentException(UiText.get(R.string.hifi_unknown_mode_a0f99d));
                    onPlayer(() -> {
                        service.applyPlaybackMode(mode == 1 ? PlayerService.MODE_REPEAT_ONE
                                : mode == 3 ? PlayerService.MODE_REPEAT_ALL : PlayerService.MODE_NORMAL, mode == 2);
                        return true;
                    });
                }
                case "favorite" -> favorite(request);
                case "lyrics" -> lyrics(out, request);
                case "playlistChoices" -> {
                    JSONArray choices = new JSONArray();
                    for (SavedMusicStore.Playlist item : saved.playlists())
                        choices.put(new JSONObject().put("id", item.id).put("name", trim(item.name)));
                    out.put("playlistChoices", choices);
                }
                case "playlistCreate" -> {
                    Entry first = request.has("index") || request.optBoolean("current") ? mutationTrack(request) : null;
                    saved.create(playlistName(request), first == null ? null : new SavedMusicStore.Track(first.uri, first.title));
                    savedChanged();
                    playlists(out, request);
                }
                case "playlistRename" -> {
                    long id = playlistId(request);
                    saved.rename(id, playlistName(request));
                    savedChanged();
                    playlists(out, request);
                }
                case "playlistDelete" -> {
                    saved.delete(playlistId(request));
                    savedChanged();
                    playlists(out, request);
                }
                case "playlistAdd" -> {
                    long id = playlistId(request);
                    Entry track = mutationTrack(request);
                    saved.add(id, track.uri, track.title);
                    savedChanged();
                }
                case "playlistRemove" -> {
                    Entry track = entry(request);
                    if (currentPlaylist < 0 || track.uri.isEmpty()) throw new IllegalArgumentException(UiText.get(R.string.hifi_open_a_playlist_958be0));
                    saved.remove(currentPlaylist, track.uri);
                    savedChanged();
                    browse(kind, container, query);
                    page(out, 0);
                }
                default -> throw new IllegalArgumentException(UiText.get(R.string.hifi_unknown_action_a19ba9));
            }
        } catch (RuntimeException e) {
            String message = e instanceof IllegalArgumentException ? e.getMessage() : UiText.get(R.string.hifi_could_not_perform_action_on_player_42d602);
            out.put("error", message);
        }
        return out;
    }

    private void playlists(JSONObject out, JSONObject request) throws JSONException {
        if (!request.optBoolean("refresh")) return;
        browse("playlists", "", "");
        page(out, 0);
    }

    private void browse(String category, String key, String input) {
        LibraryIndex data = index();
        ArrayList<Entry> entries = new ArrayList<>();
        long playlist = -1;
        switch (category) {
            case "songs" -> songs(entries, data.titleSortedSongs);
            case "search" -> {
                String needle = input.trim().toLowerCase(Locale.ROOT);
                if (!needle.isEmpty()) for (LibraryStore.Song item : data.titleSortedSongs) {
                    if (item.matchesSearch(needle)) entries.add(song(item));
                }
            }
            case "albums" -> {
                for (String album : data.albumKeys) {
                    LibraryStore.Song first = data.albums.get(album).get(0);
                    entries.add(new Entry("album", first.album, first.artist, "", album, 0));
                }
            }
            case "artists" -> {
                for (String artist : data.artistKeys) entries.add(new Entry("artist", artist,
                        UiText.tracks(data.artists.get(artist).size()), "", artist, 0));
            }
            case "album" -> songs(entries, data.albums.get(key));
            case "artist" -> songs(entries, data.artists.get(key));
            case "folders", "folder" -> folder(entries, data, key);
            case "playlists" -> {
                for (SavedMusicStore.Playlist item : saved.playlists())
                    entries.add(new Entry("playlist", item.name, UiText.tracks(item.trackCount), "", Long.toString(item.id), 0));
            }
            case "playlist", "favorites" -> {
                playlist = "favorites".equals(category) ? SavedMusicStore.FAVORITES : Long.parseLong(key);
                for (SavedMusicStore.Track item : saved.tracks(playlist)) entries.add(lookup(data, item.uri, item.title));
            }
            case "hires" -> songs(entries, data.hiResSongs);
            case "recent", "frequent" -> {
                try (PlayHistory plays = new PlayHistory(context)) {
                    for (SavedMusicStore.Track item : plays.tracks("frequent".equals(category))) {
                        LibraryStore.Song track = data.trackByUri.get(item.uri);
                        if (track != null) entries.add(song(track));
                    }
                }
            }
            default -> throw new IllegalArgumentException(UiText.get(R.string.hifi_section_unavailable_77e9bd));
        }
        kind = category;
        container = key;
        query = input;
        currentPlaylist = playlist;
        view = entries;
        revision++;
        title = switch (category) {
            case "songs" -> UiText.get(R.string.hifi_tracks_042185);
            case "albums" -> UiText.get(R.string.hifi_albums_90c141);
            case "artists" -> UiText.get(R.string.hifi_artists_edcf9d);
            case "folders" -> UiText.get(R.string.hifi_folders_3005c1);
            case "playlists" -> UiText.get(R.string.hifi_playlists_2efea0);
            case "favorites" -> UiText.get(R.string.hifi_favorites_e4c1d0);
            case "hires" -> "Hi-Res";
            case "recent" -> UiText.get(R.string.hifi_recent_f4edea);
            case "frequent" -> UiText.get(R.string.hifi_frequently_played_c5a7e8);
            case "search" -> UiText.get(R.string.hifi_search_180f58);
            case "album" -> key.split("\u001f", 2)[0];
            case "folder" -> folderName(key);
            case "playlist" -> saved.playlists().stream().filter(item -> Long.toString(item.id).equals(key))
                    .map(item -> item.name).findFirst().orElse(UiText.get(R.string.hifi_playlist_77f9db));
            default -> key;
        };
    }

    private static String folderName(String path) {
        int end = path.endsWith("/") ? path.length() - 1 : path.length();
        return path.substring(path.lastIndexOf('/', end - 1) + 1, end);
    }

    private LibraryIndex index() {
        String selectedTree = prefs.getString("tree", "");
        String source = selectedTree.equals(prefs.getString("library_source", "")) ? selectedTree : "";
        long now = SystemClock.elapsedRealtime();
        if (index == null || !source.equals(indexedSource) || now - indexUpdated >= 20_000) {
            index = new LibraryIndex(source.isEmpty() ? LibraryStore.load(context) : database.load(source),
                    new java.util.HashMap<>());
            indexedSource = source;
            tree = selectedTree;
            indexUpdated = now;
        }
        return index;
    }

    private void folder(List<Entry> entries, LibraryIndex data, String path) {
        java.util.TreeSet<String> folders = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<Entry> tracks = new ArrayList<>();
        for (LibraryStore.Song item : data.titleSortedSongs) {
            String relative = relativePath(item.uri);
            if (!relative.startsWith(path)) continue;
            String name = relative.substring(path.length());
            int slash = name.indexOf('/');
            if (slash >= 0) folders.add(name.substring(0, slash));
            else tracks.add(song(item));
        }
        for (String name : folders) entries.add(new Entry("folder", name, "", "", path + name + "/", 0));
        entries.addAll(tracks);
    }

    private String relativePath(Uri uri) {
        if (!tree.isEmpty()) {
            try {
                Uri root = Uri.parse(tree);
                if (java.util.Objects.equals(root.getAuthority(), uri.getAuthority())) {
                    String prefix = DocumentsContract.getTreeDocumentId(root);
                    if (!prefix.endsWith(":")) prefix += "/";
                    String id = DocumentsContract.getDocumentId(uri);
                    if (id.startsWith(prefix)) return id.substring(prefix.length());
                }
            } catch (IllegalArgumentException ignored) { }
        }
        return "";
    }

    private void page(JSONObject out, int start) throws JSONException {
        int offset = Math.max(0, Math.min(start, view.size()));
        JSONArray rows = new JSONArray();
        for (int i = offset; i < Math.min(view.size(), offset + PAGE_SIZE); i++) {
            Entry item = view.get(i);
            JSONObject json = json(item, i);
            if ("playlist".equals(item.kind)) json.put("playlistId", Long.parseLong(item.key));
            rows.put(json);
        }
        out.put("library", new JSONObject().put("revision", revision).put("title", title).put("kind", kind)
                .put("playlistId", currentPlaylist).put("canGoBack", !history.isEmpty()).put("offset", offset).put("total", view.size()).put("items", rows));
    }

    private void queuePage(JSONObject out, int requestedOffset) throws JSONException {
        QueuePage page = onPlayer(() -> service.remoteQueuePage(requestedOffset, PAGE_SIZE));
        Playback playback = page.playback();
        LibraryIndex data = index();
        int offset = page.offset();
        JSONArray rows = new JSONArray();
        for (String uri : page.entries()) {
            rows.put(json(lookup(data, uri, uri.equals(playback.uri) ? playback.title : ""), offset + rows.length()));
        }
        out.put("queue", new JSONObject().put("revision", playback.revision).put("total", playback.size)
                .put("offset", offset).put("index", playback.index).put("items", rows));
    }

    private static JSONObject json(Entry entry, int id) throws JSONException {
        return new JSONObject().put("kind", entry.kind).put("id", id).put("title", trim(entry.title))
                .put("subtitle", trim(entry.subtitle)).put("durationMs", entry.duration);
    }

    private static String trim(String value) { return value.substring(0, Math.min(256, value.length())); }

    private static Entry song(LibraryStore.Song item) {
        String detail = item.artist.isEmpty() ? item.album : item.album.isEmpty() ? item.artist : item.artist + " · " + item.album;
        return new Entry("song", item.title, detail, item.uri.toString(), "", item.duration);
    }

    private static void songs(List<Entry> out, List<LibraryStore.Song> songs) {
        if (songs != null) for (LibraryStore.Song item : songs) out.add(song(item));
    }

    private static Entry lookup(LibraryIndex data, String uri, String fallback) {
        LibraryStore.Song found = data.trackByUri.get(uri);
        if (found != null) return song(found);
        String label = LibraryStore.titleOrFallback(Uri.parse(uri), fallback);
        return new Entry("song", label, "", uri, "", 0);
    }

    private void requireView(JSONObject request) {
        if (request.optLong("revision", -1) != revision) throw new IllegalArgumentException(UiText.get(R.string.hifi_the_list_has_already_changed_768817));
    }

    private Entry entry(JSONObject request) {
        requireView(request);
        int row = request.optInt("index", -1);
        if (row < 0 || row >= view.size()) throw new IllegalArgumentException(UiText.get(R.string.hifi_item_no_longer_available_b8362c));
        return view.get(row);
    }

    private Entry mutationTrack(JSONObject request) {
        if (request.optBoolean("current")) {
            Playback playback = onPlayer(service::remotePlayback);
            if (playback.uri.isEmpty()) throw new IllegalArgumentException(UiText.get(R.string.hifi_choose_a_track_e1c1db));
            return new Entry("song", playback.title, "", playback.uri, "", 0);
        }
        Entry item = entry(request);
        if (item.uri.isEmpty()) throw new IllegalArgumentException(UiText.get(R.string.hifi_choose_a_track_e1c1db));
        return item;
    }

    private void play(int start) {
        ArrayList<String> entries = new ArrayList<>();
        for (Entry item : view) if (!item.uri.isEmpty()) entries.add(item.uri);
        int index = 0;
        for (int i = 0; i < Math.min(start, view.size()); i++) if (!view.get(i).uri.isEmpty()) index++;
        final int position = index;
        if (entries.isEmpty() || position >= entries.size()) throw new IllegalArgumentException(UiText.get(R.string.hifi_no_tracks_in_this_list_bc55fb));
        requireChange(onQueueEdit(() -> service.remoteQueue().replaceQueue(entries, position)));
    }

    private void favorite(JSONObject request) {
        Playback playback = onPlayer(service::remotePlayback);
        if (playback.uri.isEmpty()) throw new IllegalArgumentException(UiText.get(R.string.hifi_choose_a_track_e1c1db));
        if (request.optBoolean("value")) saved.add(SavedMusicStore.FAVORITES, playback.uri, playback.title);
        else saved.remove(SavedMusicStore.FAVORITES, playback.uri);
        favoriteUpdated = 0;
        savedChanged();
    }

    private void lyrics(JSONObject out, JSONObject request) throws JSONException {
        Playback playback = onPlayer(service::remotePlayback);
        String text = "";
        if (!playback.uri.isEmpty()) {
            Uri uri = Uri.parse(playback.uri);
            String location = prefs.getString("tree", "");
            Uri root = location.isEmpty() ? null : Uri.parse(location);
            String folderId = null;
            if (root != null) {
                String oldTree = tree;
                tree = location;
                if (!relativePath(uri).isEmpty()) {
                    String id = DocumentsContract.getDocumentId(uri);
                    String rootId = DocumentsContract.getTreeDocumentId(root);
                    int slash = id.lastIndexOf('/');
                    folderId = slash >= rootId.length() ? id.substring(0, slash) : rootId;
                }
                tree = oldTree;
            }
            text = TrackLyrics.read(context, uri, root, folderId);
        }
        out.put("lyrics", text.substring(0, Math.min(LYRIC_LIMIT, text.length())))
                .put("trackId", request.optString("trackId"));
    }

    private long playlistId(JSONObject request) {
        long id = request.optLong("playlistId", -1);
        if (id <= 0 || saved.playlists().stream().noneMatch(item -> item.id == id))
            throw new IllegalArgumentException(UiText.get(R.string.hifi_playlist_no_longer_available_7a1859));
        return id;
    }

    private static String playlistName(JSONObject request) {
        String name = request.optString("name").trim();
        if (name.isEmpty() || name.length() > 80) throw new IllegalArgumentException(UiText.get(R.string.hifi_enter_a_name_of_up_to_80_characters_18fcb0));
        return name;
    }

    private void savedChanged() {
        context.sendBroadcast(new Intent(SAVED_CHANGED).setPackage(context.getPackageName()));
    }

    private static void requireChange(boolean ok) {
        if (!ok) throw new IllegalArgumentException(UiText.get(R.string.hifi_queue_already_changed_or_action_unavailable_130dd3));
    }

    private boolean onQueueEdit(Callable<CompletableFuture<Boolean>> action) {
        try { return onPlayer(action).get(5, TimeUnit.SECONDS); }
        catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private <T> T onPlayer(Callable<T> action) {
        FutureTask<T> task = new FutureTask<>(() -> {
            if (closed) throw new IllegalStateException(UiText.get(R.string.hifi_connection_closed_f60fc9));
            return action.call();
        });
        main.post(task);
        try { return task.get(5, TimeUnit.SECONDS); }
        catch (Exception e) {
            task.cancel(false);
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Override public synchronized void close() {
        closed = true;
        saved.close();
    }
}
