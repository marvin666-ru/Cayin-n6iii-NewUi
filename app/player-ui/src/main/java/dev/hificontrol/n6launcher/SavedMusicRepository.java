package dev.hificontrol.n6launcher;

import android.content.Context;
import android.os.Handler;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

/** UI reads a snapshot; database work is ordered on one owned worker. */
final class SavedMusicRepository implements AutoCloseable {
    private final SavedMusicStore store;
    private final Handler ui;
    private final Runnable changed;
    private final Consumer<RuntimeException> failed;
    // Process-wide ordering also covers close/recreate: a new screen reads after
    // all mutations already accepted by the previous screen. No Activity is stored here.
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(action -> {
        Thread thread = new Thread(action, "HiFiSavedMusic");
        thread.setDaemon(true);
        return thread;
    });
    private final ArrayList<Runnable> waiting = new ArrayList<>();
    private ArrayList<SavedMusicStore.Playlist> playlists = new ArrayList<>();
    private Map<Long, ArrayList<SavedMusicStore.Track>> tracks = new HashMap<>();
    private boolean ready;
    private volatile boolean closed;

    SavedMusicRepository(Context context, Handler ui, Runnable changed, Consumer<RuntimeException> failed) {
        store = new SavedMusicStore(context.getApplicationContext());
        this.ui = ui; this.changed = changed; this.failed = failed;
        refresh();
    }
    boolean ready() { return ready; }
    void whenReady(Runnable action) {
        if (closed) return;
        if (ready) action.run(); else { waiting.add(action); refresh(); }
    }
    ArrayList<SavedMusicStore.Playlist> playlists() { return new ArrayList<>(playlists); }
    ArrayList<SavedMusicStore.Track> tracks(long id) {
        ArrayList<SavedMusicStore.Track> rows = tracks.get(id);
        return rows == null ? new ArrayList<>() : new ArrayList<>(rows);
    }
    boolean contains(long id, String uri) {
        ArrayList<SavedMusicStore.Track> rows = tracks.get(id);
        if (rows != null) for (SavedMusicStore.Track row : rows) if (row.uri.equals(uri)) return true;
        return false;
    }
    void refresh() { write(db -> null, ignored -> { }, failed); }
    <T> void write(Function<SavedMusicStore, T> action, Consumer<T> done,
                   Consumer<RuntimeException> error) {
        if (closed) return;
        worker.execute(() -> {
            try {
                T result = action.apply(store);
                ArrayList<SavedMusicStore.Playlist> next = store.playlists();
                Map<Long, ArrayList<SavedMusicStore.Track>> rows = new HashMap<>();
                rows.put(SavedMusicStore.FAVORITES, store.tracks(SavedMusicStore.FAVORITES));
                for (SavedMusicStore.Playlist item : next) rows.put(item.id, store.tracks(item.id));
                ui.post(() -> {
                    if (closed) return;
                    playlists = next; tracks = rows; ready = true;
                    done.accept(result);
                    changed.run();
                    ArrayList<Runnable> callbacks = new ArrayList<>(waiting);
                    waiting.clear();
                    for (Runnable callback : callbacks) callback.run();
                });
            } catch (RuntimeException e) {
                ui.post(() -> { if (!closed) { waiting.clear(); error.accept(e); } });
            }
        });
    }
    @Override public void close() {
        if (closed) return;
        closed = true; waiting.clear();
        // Finish accepted mutations before closing the database on its owner thread.
        worker.execute(store::close);
    }
}
