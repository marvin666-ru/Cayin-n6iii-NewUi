package dev.hificontrol.n6launcher;

import android.graphics.Bitmap;
import android.os.Handler;
import android.util.LruCache;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Bounded preview work. Queues and subscriptions belong to the UI handler. */
final class CoverPreviewLoader {
    static final int MAX_JOBS = 10;
    static final class Source {
        final String key;
        final Supplier<Bitmap> decode;
        Source(String key, Supplier<Bitmap> decode) { this.key = key; this.decode = decode; }
    }
    private static final class Subscription {
        final Consumer<Bitmap> ready;
        final BooleanSupplier needed;
        Subscription(Consumer<Bitmap> ready, BooleanSupplier needed) { this.ready = ready; this.needed = needed; }
    }
    private static final class Job {
        final Source source;
        final ArrayList<Subscription> listeners = new ArrayList<>();
        boolean target, warm, running, background;
        Job(Source source) { this.source = source; }
        boolean visible() {
            listeners.removeIf(listener -> !listener.needed.getAsBoolean());
            return target || !listeners.isEmpty();
        }
    }
    private final Handler ui;
    private final LruCache<String, Bitmap> previews, full;
    private final Predicate<String> missing;
    private final java.util.function.BiConsumer<String, Bitmap> completed;
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final LinkedHashMap<String, Job> jobs = new LinkedHashMap<>();
    private int running, backgroundRunning;
    private boolean closed;

    CoverPreviewLoader(Handler ui, LruCache<String, Bitmap> previews, LruCache<String, Bitmap> full,
                       Predicate<String> missing, java.util.function.BiConsumer<String, Bitmap> completed) {
        this.ui = ui; this.previews = previews; this.full = full;
        this.missing = missing; this.completed = completed;
    }
    private Bitmap cached(String key) {
        Bitmap value = full.get(key);
        return value != null ? value : previews.get(key);
    }
    private void prune() {
        jobs.entrySet().removeIf(entry -> {
            Job job = entry.getValue();
            return !job.running && !job.visible() && !job.warm;
        });
    }
    boolean request(Source source, Consumer<Bitmap> ready, BooleanSupplier needed) {
        if (closed) return false;
        Bitmap value = cached(source.key);
        if (value != null || missing.test(source.key)) { if (needed.getAsBoolean()) ready.accept(value); return true; }
        prune();
        Job job = jobs.get(source.key);
        if (job == null) {
            if (jobs.size() >= MAX_JOBS) {
                // Visible requests can displace queued speculative work.
                String evict = null;
                for (Map.Entry<String, Job> entry : jobs.entrySet()) {
                    if (!entry.getValue().running && !entry.getValue().visible()) { evict = entry.getKey(); break; }
                }
                if (evict == null) return false;
                jobs.remove(evict);
            }
            job = new Job(source); jobs.put(source.key, job);
        }
        job.listeners.add(new Subscription(ready, needed));
        dispatch();
        return true;
    }
    /** Replace the old browsing plan; stale queued targets never block a new one. */
    void prepare(List<Source> targets, List<Source> nearby) {
        if (closed) return;
        for (Job job : jobs.values()) { job.target = false; job.warm = false; }
        prune();
        for (Source source : targets) plan(source, true);
        for (Source source : nearby) plan(source, false);
        prune(); dispatch();
    }
    private void plan(Source source, boolean target) {
        if (cached(source.key) != null || missing.test(source.key)) return;
        Job job = jobs.get(source.key);
        if (job == null) {
            if (jobs.size() >= MAX_JOBS) return;
            job = new Job(source); jobs.put(source.key, job);
        }
        if (target) job.target = true;
        else job.warm = true;
    }
    private void dispatch() {
        if (closed) return;
        prune();
        while (running < 2) {
            Job next = null;
            for (Job job : jobs.values()) if (!job.running && job.target) { next = job; break; }
            if (next == null) {
                for (Job job : jobs.values()) if (!job.running && job.visible()) { next = job; break; }
            }
            if (next == null && backgroundRunning == 0) {
                for (Job job : jobs.values()) if (!job.running && job.warm) { next = job; break; }
            }
            if (next == null) return;
            Job job = next;
            job.running = true; job.background = !job.visible();
            running++;
            if (job.background) backgroundRunning++;
            workers.execute(() -> {
                Bitmap decoded = null;
                boolean failed = false;
                try { decoded = job.source.decode.get(); }
                catch (RuntimeException error) { failed = true; android.util.Log.w("CoverPreviewLoader", "Preview read failed", error); }
                Bitmap result = decoded;
                boolean error = failed;
                if (result != null) previews.put(job.source.key, result);
                ui.post(() -> finish(job, result, error));
            });
        }
    }
    private void finish(Job job, Bitmap result, boolean failed) {
        if (closed) return;
        jobs.remove(job.source.key); running--;
        if (job.background) backgroundRunning--;
        try {
            // Failed reads are retryable; confirmed absence may be cached by the caller.
            if (!failed) completed.accept(job.source.key, result);
            for (Subscription listener : job.listeners) {
                if (listener.needed.getAsBoolean()) listener.ready.accept(result);
            }
        } finally { dispatch(); }
    }
    void close() {
        closed = true;
        jobs.clear();
        workers.shutdownNow();
    }
}
