package dev.hificontrol.n6launcher;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.support.v4.media.MediaMetadataCompat;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.util.Size;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Secure RFCOMM endpoint for the phone app's Hi-Fi Control mode. */
final class RemoteBluetooth {
    static final String ENABLED = "remote_bluetooth_enabled";
    static final String FORMAT = "dev.hificontrol.format";
    static final String BITS = "dev.hificontrol.bits";
    static final String SAMPLE_RATE = "dev.hificontrol.sample_rate";
    static final String BITRATE = "dev.hificontrol.bitrate";

    private static final UUID SERVICE = UUID.fromString("b6917c60-2071-4c5b-998b-18e81abf11a1");
    private static final String TAG = "HiFiRemoteBluetooth";
    private static final int COVER_EDGE = 512;
    private static final int MAX_ART_BYTES = 192_000;
    private static final long SESSION_RECHECK_MS = 3000;

    private record TrackInfo(String player, MediaMetadata metadata, String id, String title,
                             String artist, String album, long duration, String format,
                             long bits, long sampleRate, long bitrate) {
        static TrackInfo read(String player, MediaMetadata metadata) {
            MediaMetadataCompat values = MediaMetadataCompat.fromMediaMetadata(metadata);
            String title = tag(metadata, MediaMetadata.METADATA_KEY_TITLE);
            String artist = tag(metadata, MediaMetadata.METADATA_KEY_ARTIST);
            String album = tag(metadata, MediaMetadata.METADATA_KEY_ALBUM);
            String mediaId = tag(metadata, MediaMetadata.METADATA_KEY_MEDIA_ID);
            String id = Integer.toUnsignedString(Objects.hash(player, mediaId, title, artist, album));
            return new TrackInfo(player, metadata, id, title, artist, album,
                    Math.max(0, metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)),
                    Objects.toString(values.getString(FORMAT), ""), values.getLong(BITS), values.getLong(SAMPLE_RATE),
                    values.getLong(BITRATE));
        }
    }

    private final Context context;
    private final BluetoothAdapter adapter;
    private final MediaController local;
    private final PlayerService service;
    private final BatteryManager battery;
    private final AudioManager audio;
    private final MediaSessionManager sessions;
    private final ComponentName listener;
    private Listener worker;
    private boolean closed;
    private final BroadcastReceiver radio = new BroadcastReceiver() {
        @Override public void onReceive(Context ignored, Intent intent) { refresh(); }
    };

    RemoteBluetooth(Context context, MediaController local, PlayerService service) {
        this.context = context;
        this.local = local;
        this.service = service;
        battery = context.getSystemService(BatteryManager.class);
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        audio = context.getSystemService(AudioManager.class);
        sessions = context.getSystemService(MediaSessionManager.class);
        listener = new ComponentName(context, ExternalMediaListener.class);
        context.registerReceiver(radio, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
    }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("launcher", Context.MODE_PRIVATE).getBoolean(ENABLED, false);
    }

    synchronized void refresh() {
        boolean allowed = !closed && enabled(context) && adapter != null
                && (Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED);
        if (allowed) allowed = adapter.isEnabled();
        if (allowed && worker == null) {
            worker = new Listener();
            worker.thread.start();
        } else if (!allowed && worker != null) {
            Listener previous = worker;
            worker = null;
            previous.close();
        }
    }

    synchronized void close() {
        closed = true;
        refresh();
        context.unregisterReceiver(radio);
    }

    private final class Listener implements Closeable {
        final Thread thread = new Thread(this::run, "HiFiRemote-accept");
        private BluetoothServerSocket server;
        private BluetoothSocket peer;
        private volatile boolean stopped;

        private void run() {
            try (BluetoothServerSocket socket = adapter.listenUsingRfcommWithServiceRecord("Hi-Fi Control", SERVICE)) {
                synchronized (this) {
                    if (stopped) return;
                    server = socket;
                }
                Log.i(TAG, "Listening for paired phones");
                while (!stopped) {
                    try (BluetoothSocket incoming = socket.accept()) {
                        synchronized (this) {
                            if (stopped) return;
                            peer = incoming;
                        }
                        if (incoming.getRemoteDevice().getBondState() != BluetoothDevice.BOND_BONDED) continue;
                        new Connection(incoming).exchange();
                    } catch (IOException | JSONException e) {
                        if (!stopped && peer == null) throw e;
                    } finally {
                        synchronized (this) { peer = null; }
                    }
                }
            } catch (IOException | JSONException | SecurityException e) {
                if (!stopped) Log.w(TAG, "Bluetooth listener stopped", e);
            } finally {
                synchronized (RemoteBluetooth.this) {
                    if (worker == this) worker = null;
                }
            }
        }

        @Override public synchronized void close() {
            stopped = true;
            closeQuietly(peer);
            closeQuietly(server);
            thread.interrupt();
        }
    }

    private final class Connection {
        private final BluetoothSocket socket;
        private volatile boolean open = true;
        private volatile String selected = "";
        private volatile Map<String, RemotePlayer> available = Collections.emptyMap();
        private final Handler callbacks = new Handler(Looper.getMainLooper());
        private final AtomicBoolean sessionsChanged = new AtomicBoolean(true);
        private final AtomicBoolean playerRowsChanged = new AtomicBoolean(true);
        private final MediaSessionManager.OnActiveSessionsChangedListener sessionListener =
                ignored -> sessionsChanged.set(true);
        private Map<MediaSession.Token, RemotePlayer> observed = new LinkedHashMap<>();
        private List<MediaSession.Token> availableTokens = Collections.emptyList();
        private RemotePlayer localPlayer;
        private JSONArray playerRows;
        private TrackInfo currentTrack;
        private boolean observingSessions;
        private long nextSessionCheck;
        private volatile MediaController target;
        private String coverTrack = "";
        private boolean coverSent;
        private final RemoteLibrary library = new RemoteLibrary(service);
        private final LinkedBlockingQueue<JSONObject> responses = new LinkedBlockingQueue<>(24);
        private long nextCoverAttempt;

        Connection(BluetoothSocket socket) { this.socket = socket; }

        void exchange() throws IOException, JSONException {
            Thread input = new Thread(this::readCommands, "HiFiRemote-commands");
            input.start();
            try {
                OutputStream output = socket.getOutputStream();
                localPlayer = new RemotePlayer(local);
                long nextState = 0;
                while (open) {
                    long now = SystemClock.elapsedRealtime();
                    JSONObject packet;
                    if (now >= nextState) {
                        packet = state();
                        nextState = now + 650;
                    } else packet = responses.poll(nextState - now, TimeUnit.MILLISECONDS);
                    if (packet == null) continue;
                    output.write((packet + "\n").getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                open = false;
                closeQuietly(socket);
                input.interrupt();
                stopObserving();
                library.close();
            }
        }

        private final class RemotePlayer {
            final MediaController controller;
            final String name;
            final String label;
            volatile MediaMetadata metadata;
            final MediaController.Callback callback = new MediaController.Callback() {
                @Override public void onMetadataChanged(MediaMetadata data) {
                    updateMetadata(data);
                }
                @Override public void onSessionDestroyed() {
                    updateMetadata(null);
                    sessionsChanged.set(true);
                }
            };

            RemotePlayer(MediaController controller) {
                this.controller = controller;
                name = controller.getPackageName();
                label = RemoteBluetooth.this.label(name);
                synchronized (this) {
                    controller.registerCallback(callback, callbacks);
                    metadata = controller.getMetadata();
                }
            }

            private synchronized void updateMetadata(MediaMetadata data) {
                metadata = data;
                playerRowsChanged.set(true);
            }

            void close() {
                controller.unregisterCallback(callback);
            }
        }

        private void refreshSessions(long now) {
            if (!sessionsChanged.getAndSet(false) && now < nextSessionCheck) return;
            nextSessionCheck = now + SESSION_RECHECK_MS;
            List<MediaController> active = Collections.emptyList();
            if (sessions != null) {
                try {
                    if (!observingSessions) {
                        sessions.addOnActiveSessionsChangedListener(sessionListener, listener, callbacks);
                        observingSessions = true;
                    }
                    active = sessions.getActiveSessions(listener);
                } catch (SecurityException ignored) {
                    stopSessionListener();
                }
            }
            Map<MediaSession.Token, RemotePlayer> refreshed = new LinkedHashMap<>();
            for (MediaController controller : active) {
                if (localPlayer.name.equals(controller.getPackageName())) continue;
                MediaSession.Token token = controller.getSessionToken();
                if (refreshed.containsKey(token)) continue;
                RemotePlayer player = observed.remove(token);
                refreshed.put(token, player == null ? new RemotePlayer(controller) : player);
            }
            List<MediaSession.Token> orderedTokens = List.copyOf(refreshed.keySet());
            for (RemotePlayer player : observed.values()) player.close();
            observed = refreshed;
            if (!orderedTokens.equals(availableTokens)) {
                availableTokens = orderedTokens;
                playerRowsChanged.set(true);
            }
        }

        private void stopSessionListener() {
            if (!observingSessions) return;
            sessions.removeOnActiveSessionsChangedListener(sessionListener);
            observingSessions = false;
        }

        private void stopObserving() {
            stopSessionListener();
            for (RemotePlayer player : observed.values()) player.close();
            if (localPlayer != null) localPlayer.close();
        }

        private void refreshPlayerRows() throws JSONException {
            if (!playerRowsChanged.getAndSet(false)) return;
            Map<String, RemotePlayer> listed = new LinkedHashMap<>();
            listed.put(localPlayer.name, localPlayer);
            for (RemotePlayer player : observed.values()) {
                if (listed.size() == 16) break;
                if (player.metadata != null) listed.putIfAbsent(player.name, player);
            }
            JSONArray rows = new JSONArray();
            for (RemotePlayer player : listed.values()) {
                rows.put(new JSONObject().put("package", player.name).put("label", player.label)
                        .put("title", tag(player.metadata, MediaMetadata.METADATA_KEY_TITLE)));
            }
            available = listed;
            playerRows = rows;
        }

        private JSONObject state() throws JSONException {
            refreshSessions(SystemClock.elapsedRealtime());
            refreshPlayerRows();
            String preferred = selected;
            RemotePlayer active = preferred.isEmpty() ? localPlayer : available.get(preferred);
            target = active == null ? null : active.controller;
            MediaMetadata metadata = active == null ? null : active.metadata;
            if (metadata == null) currentTrack = null;
            else if (currentTrack == null || currentTrack.metadata() != metadata
                    || !currentTrack.player().equals(active.name)) {
                currentTrack = TrackInfo.read(active.name, metadata);
            }
            TrackInfo track = currentTrack;
            boolean ready = track != null && !track.title().isEmpty();
            JSONObject data = new JSONObject().put("type", "state").put("version", 1)
                    .put("ready", ready).put("player", active == null ? "" : active.name)
                    .put("waitingForPlayer", ready ? "" : preferred)
                    .put("volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                    .put("maxVolume", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int charge = battery == null ? -1 : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (charge >= 0 && charge <= 100) data.put("batteryPercent", charge).put("charging", battery.isCharging());
            boolean nativeSource = active == localPlayer;
            data.put("nativeLibrary", nativeSource);
            if (nativeSource) {
                try { library.publish(data); }
                catch (RuntimeException e) { Log.w(TAG, "Cannot read library playback state", e); }
            }
            data.put("players", playerRows);
            if (!ready) {
                coverTrack = "";
                return data;
            }

            long duration = track.duration();
            PlaybackState playback = active.controller.getPlaybackState();
            boolean playing = playback != null && playback.getState() == PlaybackState.STATE_PLAYING;
            long position = playback == null ? 0 : Math.max(0, playback.getPosition());
            if (playing && playback.getLastPositionUpdateTime() > 0) {
                position += (long) (Math.max(0, SystemClock.elapsedRealtime() - playback.getLastPositionUpdateTime())
                        * playback.getPlaybackSpeed());
            }
            position = Math.max(0, duration > 0 ? Math.min(duration, position) : position);
            data.put("trackId", track.id()).put("title", track.title())
                    .put("artist", track.artist()).put("album", track.album())
                    .put("durationMs", duration).put("positionMs", position).put("playing", playing)
                    .put("format", track.format()).put("bits", track.bits())
                    .put("sampleRate", track.sampleRate()).put("bitrate", track.bitrate());
            addArtwork(data, track.id(), metadata);
            return data;
        }

        private void addArtwork(JSONObject data, String track, MediaMetadata metadata) throws JSONException {
            if (!track.equals(coverTrack)) {
                coverTrack = track;
                coverSent = false;
                nextCoverAttempt = 0;
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (coverSent || now < nextCoverAttempt) return;
            nextCoverAttempt = now + 2500;
            Bitmap image = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (image == null) image = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
            MediaDescription description = metadata.getDescription();
            if (image == null) image = description.getIconBitmap();
            if (image == null) {
                Uri uri = description.getIconUri();
                if (uri == null || !"content".equals(uri.getScheme())) return;
                try { image = context.getContentResolver().loadThumbnail(uri, new Size(COVER_EDGE, COVER_EDGE), null); }
                catch (IOException | SecurityException ignored) { return; }
            }
            if (image == null || image.isRecycled()) return;
            if (image.getConfig() == Bitmap.Config.HARDWARE) image = image.copy(Bitmap.Config.ARGB_8888, false);
            float scale = Math.min(1f, (float) COVER_EDGE / Math.max(image.getWidth(), image.getHeight()));
            Bitmap small = Bitmap.createScaledBitmap(image, Math.max(1, Math.round(image.getWidth() * scale)),
                    Math.max(1, Math.round(image.getHeight() * scale)), true);
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            boolean encoded = small.compress(Bitmap.CompressFormat.JPEG, 82, jpeg);
            if (encoded && jpeg.size() > MAX_ART_BYTES) {
                jpeg.reset();
                encoded = small.compress(Bitmap.CompressFormat.JPEG, 68, jpeg);
            }
            if (encoded && jpeg.size() <= MAX_ART_BYTES) {
                data.put("artwork", Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP));
                coverSent = true;
            }
            if (small != image) small.recycle();
        }

        private void readCommands() {
            try (BufferedInputStream input = new BufferedInputStream(socket.getInputStream())) {
                ByteArrayOutputStream line = new ByteArrayOutputStream(256);
                int next;
                while (open && (next = input.read()) != -1) {
                    if (next == '\n') {
                        try { command(new JSONObject(line.toString(StandardCharsets.UTF_8.name()))); }
                        catch (JSONException ignored) { }
                        line.reset();
                    } else {
                        if (line.size() == 4096) break;
                        line.write(next);
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // A disconnected phone or a revoked session closes this connection.
            } finally {
                open = false;
                closeQuietly(socket);
            }
        }

        private void command(JSONObject request) throws JSONException, IOException {
            String name = request.optString("cmd");
            if (RemoteLibrary.supports(name)) {
                if (target == local && (selected.isEmpty() || local.getPackageName().equals(selected))
                        && local.getPackageName().equals(request.optString("player"))) {
                    if (!responses.offer(library.command(name, request))) throw new IOException("Response queue full");
                }
                return;
            }
            if ("selectPlayer".equals(name)) {
                String chosen = request.optString("package");
                if (chosen.isEmpty() || available.containsKey(chosen)) selected = chosen;
                return;
            }
            if ("setVolume".equals(name)) {
                int value = request.optInt("value", -1);
                int stream = AudioManager.STREAM_MUSIC;
                if (value >= audio.getStreamMinVolume(stream) && value <= audio.getStreamMaxVolume(stream))
                    audio.setStreamVolume(stream, value, 0);
                return;
            }
            MediaController controller = target;
            String expected = selected.isEmpty() ? local.getPackageName() : selected;
            if (controller == null || !controller.getPackageName().equals(request.optString("player"))
                    || !expected.equals(controller.getPackageName())) return;
            PlaybackState state = controller.getPlaybackState();
            if (state == null) return;
            long actions = state.getActions();
            MediaController.TransportControls controls = controller.getTransportControls();
            switch (name) {
                case "play" -> { if ((actions & PlaybackState.ACTION_PLAY) != 0) controls.play(); }
                case "pause" -> { if ((actions & PlaybackState.ACTION_PAUSE) != 0) controls.pause(); }
                case "next" -> { if ((actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0) controls.skipToNext(); }
                case "previous" -> { if ((actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0) controls.skipToPrevious(); }
                case "seek" -> {
                    long pos = request.optLong("positionMs", -1);
                    MediaMetadata data = controller.getMetadata();
                    long duration = data == null ? 0 : data.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    if (pos >= 0 && pos <= Integer.MAX_VALUE && (actions & PlaybackState.ACTION_SEEK_TO) != 0)
                        controls.seekTo(duration > 0 ? Math.min(duration, pos) : pos);
                }
            }
        }
    }

    private String label(String name) {
        if (name.equals(local.getPackageName())) return "Hi-Fi Control";
        PackageManager manager = context.getPackageManager();
        try { return manager.getApplicationLabel(manager.getApplicationInfo(name, 0)).toString(); }
        catch (PackageManager.NameNotFoundException ignored) { return name; }
    }

    private static String tag(MediaMetadata metadata, String key) {
        String value = metadata == null ? null : metadata.getString(key);
        return value == null ? "" : value.substring(0, Math.min(2048, value.length()));
    }

    private static void closeQuietly(Closeable socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) { }
    }
}
