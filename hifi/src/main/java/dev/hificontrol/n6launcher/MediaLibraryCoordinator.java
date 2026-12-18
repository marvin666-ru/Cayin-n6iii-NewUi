package dev.hificontrol.n6launcher;

import android.content.Context;
import android.database.Cursor;
import android.provider.DocumentsContract;
import java.util.Locale;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.OperationCanceledException;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Owns library IO and cancellation. Callbacks are delivered on the UI handler. */
final class MediaLibraryCoordinator implements AutoCloseable {
    interface FillListener {
        void progress(int count, boolean finished);
        void metadataChanged();
    }
    private final Context context;
    private final Handler ui;
    private final LibraryDatabase database;
    private final TrackMetadataStore metadata;
    private final ExecutorService reads = Executors.newSingleThreadExecutor();
    private final ExecutorService scans = Executors.newSingleThreadExecutor();
    private final ExecutorService quality = Executors.newSingleThreadExecutor();
    private final ExecutorService fill = Executors.newFixedThreadPool(4);
    private final ArrayList<Future<?>> fills = new ArrayList<>();
    private final ArrayList<CancellationSignal> signals = new ArrayList<>();
    private Future<?> qualityTask;
    private volatile boolean closed;
    private long fillGeneration;
    private long folderRevision;

    MediaLibraryCoordinator(Context context, Handler ui) {
        this.context = context.getApplicationContext(); this.ui = ui;
        database = LibraryDatabase.get(this.context);
        metadata = new TrackMetadataStore(this.context, database, ArtworkDatabase.get(this.context));
    }
    private void post(Runnable action) { if (!closed) ui.post(() -> { if (!closed) action.run(); }); }
    void execute(Runnable action) {
        if (!closed) reads.execute(() -> { if (!closed) action.run(); });
    }
    void deliver(Runnable action) { post(action); }
    TrackMetadataStore.Track track(Uri uri) { return metadata.load(uri); }
    long folderRevision() { return folderRevision; }
    void invalidateFolder() { folderRevision++; }
    void folder(Uri tree, Uri folder, Consumer<ArrayList<FileEntry>> done, Consumer<RuntimeException> failed) {
        if (closed) return;
        reads.execute(() -> {
            try {
                ArrayList<FileEntry> result = readFolder(tree, folder);
                post(() -> done.accept(result));
            } catch (RuntimeException error) { post(() -> failed.accept(error)); }
        });
    }
    private ArrayList<FileEntry> readFolder(Uri tree, Uri folder) {
        ArrayList<FileEntry> entries = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getDocumentId(folder));
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE};
        try (Cursor cursor = context.getContentResolver().query(children, columns, null, null, null)) {
            if (cursor == null) return entries;
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (name == null || name.startsWith(".") || "__MACOSX".equalsIgnoreCase(name)) continue;
                boolean directory = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                if (!directory && !isAudio(name, mime)) continue;
                entries.add(new FileEntry(name, mime, directory,
                        DocumentsContract.buildDocumentUriUsingTree(tree, id)));
            }
            entries.sort((a, b) -> {
                if (a.folder != b.folder) return a.folder ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            });

        }
        return entries;
    }

    private static boolean isAudio(String name, String mime) {
        if (mime != null && mime.startsWith("audio/")) return true;
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".flac") || lower.endsWith(".wav") || lower.endsWith(".mp3") ||
                lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".ogg") ||
                lower.endsWith(".aiff") || lower.endsWith(".ape") || lower.endsWith(".dsf") || lower.endsWith(".dff");
    }

    void load(String source, Consumer<LibraryIndex> done, Consumer<RuntimeException> failed) {
        if (closed) return;
        reads.execute(() -> {
            try {
                ArrayList<LibraryStore.Song> songs = source == null ? LibraryStore.load(context) : database.load(source);
                LibraryIndex result = new LibraryIndex(songs, LibraryIndex.loadAlbumArtUris(context));
                post(() -> done.accept(result));
            } catch (RuntimeException e) { post(() -> failed.accept(e)); }
        });
    }
    void scan(Uri tree, IntConsumer progress, IntConsumer done, Consumer<Exception> failed) {
        if (closed) return;
        scans.execute(() -> {
            try {
                int result = database.scan(context, tree, count -> post(() -> progress.accept(count)));
                post(() -> done.accept(result));
            } catch (Exception e) { post(() -> failed.accept(e)); }
        });
    }
    void cancelFill() {
        fillGeneration++;
        for (CancellationSignal signal : signals) signal.cancel();
        for (Future<?> task : fills) task.cancel(true);
        fills.clear(); signals.clear();
    }
    void fill(LibraryIndex snapshot, FillListener listener) {
        cancelFill();
        if (closed || snapshot.songs.isEmpty()) return;
        long generation = fillGeneration;
        int workers = Math.min(4, snapshot.songs.size());
        AtomicInteger next = new AtomicInteger(), processed = new AtomicInteger();
        AtomicInteger updated = new AtomicInteger(), remaining = new AtomicInteger(workers);
        for (int i = 0; i < workers; i++) {
            CancellationSignal signal = new CancellationSignal(); signals.add(signal);
            fills.add(fill.submit(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                boolean logged = false;
                try {
                    while (!Thread.currentThread().isInterrupted() && !signal.isCanceled()) {
                        int index = next.getAndIncrement();
                        if (index >= snapshot.songs.size()) break;
                        try {
                            if (metadata.warmMediaStoreTrack(snapshot.songs.get(index), signal)
                                    && updated.incrementAndGet() == 50)
                                postFill(generation, listener::metadataChanged);
                        } catch (OperationCanceledException e) { break; }
                        catch (RuntimeException e) {
                            if (!logged) android.util.Log.w("HiFiMusicDb", "Cannot warm some MediaStore entries", e);
                            logged = true;
                        }
                        int count = processed.incrementAndGet();
                        if (count == 1 || count % 25 == 0)
                            postFill(generation, () -> listener.progress(count, false));
                    }
                } finally {
                    if (remaining.decrementAndGet() == 0 && !signal.isCanceled()) {
                        postFill(generation, () -> listener.progress(processed.get(), true));
                        if (updated.get() > 0) postFill(generation, listener::metadataChanged);
                    }
                }
            }));
        }
    }
    private void postFill(long generation, Runnable action) {
        post(() -> { if (generation == fillGeneration) action.run(); });
    }
    void cancelQuality() { if (qualityTask != null) qualityTask.cancel(true); }
    void backfillQuality(String source, Runnable changed) {
        if (closed || (qualityTask != null && !qualityTask.isDone())) return;
        qualityTask = quality.submit(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                if (database.countMissingQuality(source) != 0) {
                    database.backfillQuality(context, source, count -> { });
                    post(changed);
                }
                database.backfillTrackDetails(source, metadata);
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            catch (RuntimeException e) { android.util.Log.w("HiFiMusicDb", "Quality backfill failed", e); }
        });
    }
    @Override public void close() {
        closed = true; cancelFill(); cancelQuality();
        reads.shutdownNow(); scans.shutdownNow(); quality.shutdownNow(); fill.shutdownNow();
    }
}
