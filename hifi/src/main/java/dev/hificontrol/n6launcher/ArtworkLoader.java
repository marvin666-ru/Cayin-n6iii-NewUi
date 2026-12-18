package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns artwork caches, pending full-size requests and bounded preview work. */
final class ArtworkLoader implements AutoCloseable {
    private static final int ALBUM_ARTWORK_WORKERS = 4;
    private static final int PREVIEW_COVER_EDGE = CoverDecoder.PREVIEW_EDGE;
    private static final int PREVIEW_COVER_CACHE_BYTES = 24 * 1024 * 1024;
    private final Context context;
    private final Handler uiHandler;
    private final ArtworkDatabase artworkDatabase;
    private final BiConsumer<ImageView, Bitmap> ready;
    private final Runnable fullChanged;
    private volatile boolean closed;
    private volatile long externalGeneration;
    private final ExecutorService externalWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService albumArtworkExecutor = Executors.newFixedThreadPool(ALBUM_ARTWORK_WORKERS);
    private final LruCache<String, Bitmap> albumArtwork = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private final LruCache<String, Bitmap> previewArtwork = new LruCache<String, Bitmap>(PREVIEW_COVER_CACHE_BYTES) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private final CoverPreviewLoader previewLoader;
    private final HashMap<String, ArrayList<ImageView>> albumArtworkPending = new HashMap<>();
    private final HashSet<String> missingAlbumArtwork = new HashSet<>();

    ArtworkLoader(Context context, Handler ui, BiConsumer<ImageView, Bitmap> ready,
                  Runnable previewChanged, Runnable fullChanged) {
        this.context = context.getApplicationContext(); uiHandler = ui; this.ready = ready;
        this.fullChanged = fullChanged; artworkDatabase = ArtworkDatabase.get(this.context);
        previewLoader = new CoverPreviewLoader(ui, previewArtwork, albumArtwork,
                missingAlbumArtwork::contains, (key, bitmap) -> {
                    if (closed) return;
                    if (bitmap == null) missingAlbumArtwork.add(key);
                    previewChanged.run();
                });
    }
    void external(Uri uri, Consumer<Bitmap> done) {
        if (closed) return;
        long ticket = ++externalGeneration;
        externalWorker.execute(() -> {
            if (closed || ticket != externalGeneration) return;
            Bitmap decoded = CoverDecoder.content(context, uri, 640);
            if (decoded != null) uiHandler.post(() -> {
                if (!closed && ticket == externalGeneration) done.accept(decoded);
            });
        });
    }
    Bitmap full(String key) { return albumArtwork.get(key); }
    Bitmap preview(String key) { return previewArtwork.get(key); }
    boolean missing(String key) { return missingAlbumArtwork.contains(key); }
    boolean pending(String key, ImageView image) {
        ArrayList<ImageView> waiting = albumArtworkPending.get(key);
        return waiting != null && waiting.contains(image);
    }
    void invalidate() { albumArtwork.evictAll(); missingAlbumArtwork.clear(); }
    boolean request(CoverPreviewLoader.Source source, Consumer<Bitmap> ready, BooleanSupplier needed) {
        return !closed && previewLoader.request(source, ready, needed);
    }
    void prepare(List<CoverPreviewLoader.Source> targets, List<CoverPreviewLoader.Source> nearby) {
        if (!closed) previewLoader.prepare(targets, nearby);
    }
    void load(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image) {
        if (closed) return;
        Bitmap cached = full(key);
        if (cached != null) { ready.accept(image, cached); return; }
        if (missing(key)) return;
        ArrayList<ImageView> waiting = albumArtworkPending.get(key);
        if (waiting != null) { waiting.add(image); return; }
        waiting = new ArrayList<>(); waiting.add(image); albumArtworkPending.put(key, waiting);
        albumArtworkExecutor.execute(() -> {
            Bitmap decoded = null; boolean failed = false;
            try { decoded = loadAlbumArtwork(key, song, albumArtUri); }
            catch (RuntimeException error) { failed = true; android.util.Log.w("HiFiArtwork", "Cover read failed", error); }
            Bitmap result = decoded; boolean readFailed = failed;
            uiHandler.post(() -> {
                if (closed) return;
                ArrayList<ImageView> targets = albumArtworkPending.remove(key);
                if (targets == null) return;
                if (result != null) albumArtwork.put(key, result);
                else if (!readFailed) missingAlbumArtwork.add(key);
                for (ImageView target : targets) {
                    if (target.isAttachedToWindow() && Objects.equals(target.getTag(R.id.hifi_artwork_key), key))
                        ready.accept(target, result);
                }
                fullChanged.run();
            });
        });
    }
    CoverPreviewLoader.Source source(String key, LibraryStore.Song song, Uri albumArtUri) {
        return new CoverPreviewLoader.Source(key, () -> {
            byte[] jpeg = artworkDatabase.get(key);
            if (jpeg != null) {
                if (jpeg.length == 0) return null;
                Bitmap stored = CoverDecoder.preview(jpeg);
                if (stored != null) return stored;
            }
            // Track artwork is already stored during scanning; use it before
            // asking MediaStore or reopening the original audio file.
            byte[] track = song.size > 0 && song.modified > 0
                    ? artworkDatabase.getTrackCover(song.uri.toString(), song.size, song.modified) : null;
            Bitmap bitmap = track == null ? null : CoverDecoder.preview(track);
            if (bitmap == null && albumArtUri != null) bitmap = CoverDecoder.content(context, albumArtUri, PREVIEW_COVER_EDGE);
            if (bitmap == null && track == null) {
                bitmap = CoverDecoder.preview(CoverDecoder.embeddedPicture(context, song.uri));
            }
            return bitmap;
        });
    }

    private Bitmap loadAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri) {
        byte[] stored = null;
        try { stored = artworkDatabase.get(key); } catch (Exception ignored) { }
        if (stored != null) {
            if (stored.length == 0) return null;
            Bitmap decoded = BitmapFactory.decodeByteArray(stored, 0, stored.length);
            if (decoded != null) return decoded;
            try { artworkDatabase.delete(key); } catch (Exception ignored) { }
        }
        File cached = artworkCacheFile(key);
        File missing = new File(cached.getPath() + ".none");
        if (missing.isFile()) {
            try { artworkDatabase.put(key, new byte[0]); } catch (Exception ignored) { }
            missing.delete();
            return null;
        }
        if (cached.isFile()) {
            Bitmap saved = BitmapFactory.decodeFile(cached.getAbsolutePath());
            if (saved != null) {
                storeAlbumArtwork(key, saved);
                cached.delete();
                return saved;
            }
            cached.delete();
        }
        Bitmap bitmap = null;
        boolean inspected = false;
        if (albumArtUri != null) {
            bitmap = CoverDecoder.content(context, albumArtUri, 320);
        }
        if (bitmap == null) {
            try {
                bitmap = loadTrackArtwork(song, 320);
                inspected = true;
            } catch (RuntimeException ignored) { }
        }
        if (bitmap != null && Math.max(bitmap.getWidth(), bitmap.getHeight()) > 320) {
            float scale = 320f / Math.max(bitmap.getWidth(), bitmap.getHeight());
            Bitmap smaller = Bitmap.createScaledBitmap(bitmap,
                    Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (smaller != bitmap) bitmap.recycle();
            bitmap = smaller;
        }
        if (bitmap != null) {
            storeAlbumArtwork(key, bitmap);
        } else if (inspected) {
            try { artworkDatabase.put(key, new byte[0]); } catch (Exception ignored) { }
        }
        return bitmap;
    }

    private Bitmap loadTrackArtwork(LibraryStore.Song song, int targetEdge) {
        byte[] cached = null;
        if (song.size > 0 && song.modified > 0) {
            try { cached = artworkDatabase.getTrackCover(song.uri.toString(), song.size, song.modified); }
            catch (RuntimeException ignored) { }
        }
        if (cached != null) {
            if (cached.length == 0) return null;
            Bitmap bitmap = CoverDecoder.embedded(cached, targetEdge);
            if (bitmap != null) return bitmap;
        }
        return CoverDecoder.embedded(CoverDecoder.embeddedPicture(context, song.uri), targetEdge);
    }

    private void storeAlbumArtwork(String key, Bitmap bitmap) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, bytes)) {
            byte[] jpeg = bytes.toByteArray();
            Bitmap thumbnail = CoverDecoder.preview(jpeg);
            if (thumbnail != null) previewArtwork.put(key, thumbnail);
            try { artworkDatabase.put(key, jpeg); } catch (Exception ignored) { }
        }
    }

    private File artworkCacheFile(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            char[] hex = "0123456789abcdef".toCharArray();
            StringBuilder name = new StringBuilder(digest.length * 2 + 4);
            for (byte value : digest) {
                name.append(hex[(value >> 4) & 15]);
                name.append(hex[value & 15]);
            }
            return new File(new File(context.getCacheDir(), "album-art"), name + ".jpg");
        } catch (Exception e) {
            return new File(new File(context.getCacheDir(), "album-art"), Integer.toHexString(key.hashCode()) + ".jpg");
        }
    }


    @Override public void close() {
        closed = true; albumArtworkPending.clear();
        previewLoader.close(); albumArtworkExecutor.shutdownNow(); externalWorker.shutdownNow();
        albumArtwork.evictAll(); previewArtwork.evictAll(); missingAlbumArtwork.clear();
    }
}
