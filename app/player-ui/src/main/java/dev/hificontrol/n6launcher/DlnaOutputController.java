package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owns the remote renderer, active track URL, and AVTransport polling. */
final class DlnaOutputController implements AutoCloseable {
    interface Listener {
        void status(boolean playing, int positionMs, String error);
        void ended();
        void volume(int level);
    }
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PowerManager.WakeLock cpuLock;
    private final WifiManager.WifiLock wifiLock;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private DlnaDiscovery.Renderer renderer;
    private DlnaTransport transport;
    private LocalTrackServer server;
    private String ownAddress;
    private int generation, position, duration, volume = -1;
    private int initialVolume = -1;
    private boolean initialVolumePending;
    private boolean playing, opening, closed, requestedStop;
    private boolean pausedSeekPosition;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (renderer == null || closed || opening) return;
            int ticket = generation;
            io.execute(() -> {
                try {
                    if (!ownAddress.equals(DlnaDiscovery.wifiAddress(context)))
                        throw new IOException(UiText.get(R.string.hifi_connection_lost_wi_fi_network_changed_4277b6));
                    String state = transport.state();
                    int remotePosition = transport.positionMs();
                    int remoteVolume = -1;
                    try { if (!renderer.volumeControlUrl.isEmpty()) remoteVolume = transport.volume(); }
                    catch (Exception ignored) { /* Volume support is optional for other renderers. */ }
                    final int reportedVolume = remoteVolume;
                    main.post(() -> {
                        if (ticket != generation || renderer == null) return;
                        int previousPosition = position;
                        // WiiM may report the old RelTime until it starts playing again.
                        if ("PLAYING".equals(state) || "STOPPED".equals(state)) pausedSeekPosition = false;
                        if (remotePosition >= 0 && !pausedSeekPosition) position = remotePosition;
                        if ("PLAYING".equals(state)) playing = true;
                        else if ("PAUSED_PLAYBACK".equals(state)) playing = false;
                        else if ("STOPPED".equals(state)) {
                            boolean naturalEnd = playing && !requestedStop && duration > 0
                                    && Math.max(previousPosition, position) >= duration - 2500;
                            playing = false;
                            if (naturalEnd) listener.ended();
                        }
                        if (reportedVolume >= 0 && reportedVolume != volume) { volume = reportedVolume; listener.volume(volume); }
                        listener.status(playing, position, "");
                    });
                } catch (Exception e) { fail(ticket, e); }
            });
            main.postDelayed(this, 1500);
        }
    };

    DlnaOutputController(Context context, Listener listener) {
        this.context = context.getApplicationContext(); this.listener = listener;
        PowerManager power = (PowerManager) this.context.getSystemService(Context.POWER_SERVICE);
        WifiManager wifi = (WifiManager) this.context.getSystemService(Context.WIFI_SERVICE);
        cpuLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HiFiControl:DlnaTrack");
        cpuLock.setReferenceCounted(false);
        wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "HiFiDlnaStream");
        wifiLock.setReferenceCounted(false);
    }
    boolean selected() { return renderer != null; }
    DlnaDiscovery.Renderer currentRenderer() { return renderer; }
    String name() { return renderer == null ? UiText.get(R.string.hifi_this_player_3fde8d) : renderer.name; }
    int position() { return position; }
    boolean playing() { return playing; }
    int volume() { return volume; }
    void refreshVolume() {
        if (transport == null || renderer.volumeControlUrl.isEmpty()) return;
        int ticket = generation;
        io.execute(() -> {
            try {
                int result = transport.volume();
                main.post(() -> { if (ticket == generation) { volume = result; listener.volume(result); } });
            } catch (Exception e) { fail(ticket, e); }
        });
    }
    void setVolume(int level) {
        if (transport == null || renderer.volumeControlUrl.isEmpty()) return;
        int bounded = Math.max(0, Math.min(100, level));
        int ticket = generation;
        io.execute(() -> {
            try {
                transport.setVolume(bounded);
                main.post(() -> { if (ticket == generation) { volume = bounded; listener.volume(bounded); } });
            } catch (Exception e) { fail(ticket, e); }
        });
    }
    void select(DlnaDiscovery.Renderer target) {
        generation++; main.removeCallbacks(poll);
        if (server != null) { server.close(); server = null; }
        renderer = target; ownAddress = DlnaDiscovery.wifiAddress(context);
        transport = target == null || ownAddress == null ? null : new DlnaTransport(target, ownAddress);
        playing = opening = requestedStop = pausedSeekPosition = false;
        position = duration = 0; volume = -1;
        initialVolume = target == null ? -1 : context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
                .getInt("dlna_default_volume", -1);
        initialVolumePending = initialVolume >= 0;
    }
    // The foreground playback session may exceed any fixed timeout. stop(), fail() and close()
    // release both locks; imposing a track timer would interrupt long remote playback.
    @android.annotation.SuppressLint("WakelockTimeout")
    void open(Uri uri, TrackMetadataStore.Track metadata, boolean autoPlay, int startMs) {
        if (transport == null) { listener.status(false, 0, UiText.get(R.string.hifi_not_connected_to_wi_fi_401223)); return; }
        int ticket = ++generation; opening = true; playing = false; requestedStop = pausedSeekPosition = false;
        if (!cpuLock.isHeld()) cpuLock.acquire();
        if (!wifiLock.isHeld()) wifiLock.acquire();
        position = startMs; duration = (int) Math.max(0, metadata.duration);
        main.removeCallbacks(poll);
        io.execute(() -> {
            try {
                if (!ownAddress.equals(DlnaDiscovery.wifiAddress(context)))
                    throw new IOException(UiText.get(R.string.hifi_connection_lost_wi_fi_network_changed_4277b6));
                if (server == null) server = new LocalTrackServer(context.getContentResolver(), ownAddress);
                String url = server.serve(uri);
                transport.open(url, metadata.title, metadata.artist, metadata.album, metadata.duration);
                if (startMs > 0) transport.seek(startMs);
                if (autoPlay) {
                    applyInitialVolume(ticket);
                    transport.play();
                }
                main.post(() -> {
                    if (ticket != generation) return;
                    opening = false; playing = autoPlay;
                    listener.status(playing, position, "");
                    refreshVolume();
                    main.postDelayed(poll, 1500);
                });
            } catch (Exception e) { fail(ticket, e); }
        });
    }
    private void applyInitialVolume(int ticket) {
        if (!initialVolumePending || transport == null || ticket != generation) return;
        initialVolumePending = false;
        if (renderer.volumeControlUrl.isEmpty()) return;
        try {
            transport.setVolume(initialVolume);
            int applied = initialVolume;
            main.post(() -> {
                if (ticket == generation) { volume = applied; listener.volume(applied); }
            });
        } catch (Exception e) {
            android.util.Log.w("HiFiDlna", "Initial volume unavailable", e);
        }
    }
    void play() { command("play", 0); }
    void pause() { command("pause", 0); }
    void seek(int ms) { command("seek", ms); }
    private void command(String action, int ms) {
        if (transport == null) return;
        int ticket = generation;
        DlnaTransport active = transport;
        io.execute(() -> {
            try {
                boolean seekWasPaused;
                if ("play".equals(action)) {
                    applyInitialVolume(ticket);
                    active.play();
                    seekWasPaused = false;
                } else if ("pause".equals(action)) {
                    active.pause();
                    seekWasPaused = false;
                } else {
                    seekWasPaused = active.seekPreservingPause(ms);
                }
                main.post(() -> {
                    if (ticket != generation) return;
                    if ("play".equals(action)) playing = true;
                    if ("pause".equals(action)) playing = false;
                    if ("seek".equals(action)) {
                        position = ms;
                        pausedSeekPosition = seekWasPaused;
                        if (seekWasPaused) playing = false;
                    }
                    listener.status(playing, position, "");
                    if (!main.hasCallbacks(poll)) main.postDelayed(poll, 1500);
                });
            } catch (Exception e) { fail(ticket, e); }
        });
    }
    void stop() {
        main.removeCallbacks(poll); requestedStop = true;
        int ticket = ++generation;
        DlnaTransport old = transport;
        if (old != null) io.execute(() -> {
            try { old.stop(); }
            catch (Exception e) { android.util.Log.w("HiFiDlna", "Remote stop failed", e); }
        });
        playing = opening = pausedSeekPosition = false;
        if (server != null) { server.close(); server = null; }
        if (cpuLock.isHeld()) cpuLock.release();
        if (wifiLock.isHeld()) wifiLock.release();
        listener.status(false, position, "");
    }
    private void fail(int ticket, Exception error) {
        main.post(() -> {
            if (ticket != generation) return;
            playing = opening = pausedSeekPosition = false;
            main.removeCallbacks(poll);
            if (server != null) { server.close(); server = null; }
            if (cpuLock.isHeld()) cpuLock.release();
            if (wifiLock.isHeld()) wifiLock.release();
            listener.status(false, position, UiText.get(R.string.hifi_connection_lost_eacc6f) + error.getMessage());
        });
    }
    @Override public void close() {
        closed = true; stop(); renderer = null; transport = null; io.shutdown();
    }
}
