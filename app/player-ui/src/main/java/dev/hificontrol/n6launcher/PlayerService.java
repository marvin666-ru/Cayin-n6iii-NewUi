package dev.hificontrol.n6launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.support.v4.media.MediaMetadataCompat;
import android.media.MediaPlayer;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.OperationCanceledException;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONArray;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PlayerService extends Service {
    public static final String STATE = "dev.hificontrol.n6launcher.STATE";
    static final String PROGRESS = "dev.hificontrol.n6launcher.PROGRESS";
    public static final String TOGGLE = "toggle";
    public static final String NEXT = "next";
    public static final String PREVIOUS = "previous";
    static final String SEEK = "seek";
    static final String SEEK_BY = "seek_by";
    static final String SHUFFLE = "shuffle_enabled";
    static final String SET_MODE = "set_mode";
    static final String POSITION = "position";
    static final String MODE = "mode";
    static final int MODE_NORMAL = 0, MODE_REPEAT_ALL = 1, MODE_REPEAT_ONE = 2, MODE_SHUFFLE = 3;
    private static final String CHANNEL = "music_playback";
    private static final int NOTIFICATION_ID = 10;
    private static final String STATE_PREFS = "last_playback";

    private final Handler handler = new Handler(Looper.getMainLooper());
    public final class LocalBinder extends Binder {
        public void requestState() { publish(true); }
        MediaController controller() { return new MediaController(PlayerService.this, session.getSessionToken()); }
        Bitmap artworkFor(String uri) { return artworkUri.equals(uri) ? artwork : null; }
        void refreshBluetoothRemote() { remoteBluetooth.refresh(); }
        ArrayList<String> queueSnapshot() { return new ArrayList<>(queue); }
        long queueRevision() { return queueRevision; }
        boolean playQueueIndex(int position, long revision) {
            return PlayerService.this.playQueueIndex(position, revision);
        }
        CompletableFuture<Boolean> replaceQueue(ArrayList<String> entries, int start) {
            ArrayList<String> snapshot = new ArrayList<>(entries);
            return editQueue(() -> {
                if (start < 0 || start >= snapshot.size()) return null;
                return new QueueEdit(snapshot, () -> {
                    queue.clear();
                    queue.addAll(snapshot);
                    playNext.clear();
                    index = start;
                    queueRevision++;
                    resetShuffleHistory();
                    openCurrent(0);
                });
            });
        }
        CompletableFuture<Boolean> enqueue(String uri, boolean next) {
            return editQueue(() -> insertTrack(uri, next));
        }
        CompletableFuture<Boolean> enqueueAll(ArrayList<String> entries) {
            ArrayList<String> additions = new ArrayList<>(entries);
            return editQueue(() -> {
                if (additions.isEmpty()) return null;
                boolean empty = queue.isEmpty();
                ArrayList<String> updated = new ArrayList<>(queue);
                updated.addAll(additions);
                return new QueueEdit(updated, () -> {
                    queue.addAll(additions);
                    if (empty) index = 0;
                    finishQueueEdit(empty, false);
                });
            });
        }
        CompletableFuture<Boolean> remove(int position, long revision) {
            return editQueue(() -> removeTrack(position, revision));
        }
        CompletableFuture<Boolean> move(int from, int to, long revision) {
            return editQueue(() -> moveTrack(from, to, revision));
        }
        void discoverOutputs(Consumer<ArrayList<DlnaDiscovery.Renderer>> callback,
                             Consumer<String> failure) {
            discoveryExecutor.execute(() -> {
                try {
                    ArrayList<DlnaDiscovery.Renderer> found = DlnaDiscovery.discover(PlayerService.this);
                    handler.post(() -> callback.accept(found));
                } catch (Exception e) { handler.post(() -> failure.accept(e.getMessage())); }
            });
        }
        void selectOutput(DlnaDiscovery.Renderer renderer) { PlayerService.this.selectOutput(renderer); }
        DlnaDiscovery.Renderer currentOutput() { return dlna.currentRenderer(); }
        void setOutputVolume(int level) { if (dlna.selected()) dlna.setVolume(level); }
        void refreshOutputVolume() { if (dlna.selected()) dlna.refreshVolume(); }
        void prepareForUsbStorage() { PlayerService.this.prepareForUsbStorage(); }
    }
    private final LocalBinder binder = new LocalBinder();
    private final ArrayList<String> queue = new ArrayList<>();
    private final ArrayList<Integer> playNext = new ArrayList<>();
    private long queueRevision;
    private MediaPlayer player;
    private DlnaOutputController dlna;
    private final ExecutorService discoveryExecutor = Executors.newSingleThreadExecutor();
    private MediaSession session;
    private RemoteBluetooth remoteBluetooth;
    private AudioFormatInfo audioFormat;
    private int bitrate;
    private long trackIdentity;
    private MediaMetadata publishedMetadata;
    private MediaMetadataCompat publishedValues;
    private PendingIntent openPlayer;
    private TrackMetadataStore metadataStore;
    private TrackMetadataStore.Track trackDetails;
    private final ExecutorService metadataExecutor = Executors.newSingleThreadExecutor();
    private Future<?> metadataRequest;
    private CancellationSignal coverCancellation;
    private final ExecutorService artworkExecutor = Executors.newSingleThreadExecutor();
    private Future<?> artworkRequest;
    private Bitmap artwork, publishedArtwork;
    private String artworkUri = "";
    private boolean destroyed;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private int index = -1;
    private int repeatMode = MODE_NORMAL;
    private boolean shuffleEnabled;
    private final ArrayList<Integer> shuffleHistory = new ArrayList<>();
    private int shufflePosition = -1;
    private final Random random = new Random();
    private int restoredPosition, restoredDuration;
    private long lastSavedAt;
    private boolean prepared;
    private boolean openingTrack;
    private boolean playbackReady;
    private boolean playWhenReady;
    private boolean historyRecorded;
    private String title = "", artist = "", album = "", currentUri = "", error = "";
    private String fileQuality = UiText.get(R.string.hifi_file_format_unknown_229fa6);

    @Override public void onCreate() {
        super.onCreate();
        metadataStore = new TrackMetadataStore(this, LibraryDatabase.get(this), ArtworkDatabase.get(this));
        dlna = new DlnaOutputController(this, new DlnaOutputController.Listener() {
            @Override public void status(boolean remotePlaying, int remotePosition, String remoteError) {
                restoredPosition = remotePosition;
                if (!openingTrack && remoteError.isEmpty() && publishedState != null
                        && publishedState.remote() && publishedState.playing() == remotePlaying) {
                    publishProgress(remotePosition);
                    persistProgress(remotePosition);
                    return;
                }
                if (!remoteError.isEmpty()) error = remoteError;
                openingTrack = false;
                if (publish(false)) {
                    updateNotification();
                    persistState();
                } else {
                    persistProgress(remotePosition);
                }
            }
            @Override public void volume(int level) {
                publish();
            }
            @Override public void ended() {
                if (repeatMode == MODE_REPEAT_ONE) openCurrent(0);
                else skip(1);
            }
        });
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
                new NotificationChannel(CHANNEL, UiText.get(R.string.hifi_music_playback_5317cf), NotificationManager.IMPORTANCE_LOW));
        session = new MediaSession(this, "HiFiLauncherPlayer");
        Intent playerScreen = new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_START_PAGE, MainActivity.START_PLAYER);
        openPlayer = PendingIntent.getActivity(this, 0, playerScreen,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        session.setSessionActivity(openPlayer);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause();
                }).build();
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long pos) { seek((int) pos); }
        });
        restoreLastTrack();
        if (!currentUri.isEmpty()) {
            session.setActive(true);
            loadTrack();
            publish();
            updateNotification();
        }
        remoteBluetooth = new RemoteBluetooth(this, new MediaController(this, session.getSessionToken()), this);
        remoteBluetooth.refresh();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_STICKY;
        String action = intent.getAction();
        if (TOGGLE.equals(action)) {
            if (dlna.selected() ? dlna.playing() : prepared && player != null && player.isPlaying()) pause(); else play();
        } else if (NEXT.equals(action)) {
            skip(1);
        } else if (PREVIOUS.equals(action)) {
            previous();
        } else if (SEEK_BY.equals(action)) {
            if (dlna.selected()) seek(dlna.position() + intent.getIntExtra(POSITION, 0));
            else if (prepared && player != null) seek(player.getCurrentPosition() + intent.getIntExtra(POSITION, 0));
            else if (restoredDuration > 0) seek(Math.min(restoredDuration,
                    Math.max(0, restoredPosition + intent.getIntExtra(POSITION, 0))));
        } else if (SEEK.equals(action)) {
            seek(intent.getIntExtra(POSITION, 0));
        } else if (SET_MODE.equals(action)) {
            applyPlaybackMode(Math.max(MODE_NORMAL, Math.min(MODE_REPEAT_ONE, intent.getIntExtra(MODE, repeatMode))),
                    intent.getBooleanExtra(SHUFFLE, shuffleEnabled));
        }
        return START_STICKY;
    }

    void applyPlaybackMode(int repeat, boolean shuffle) {
        repeatMode = repeat;
        if (shuffleEnabled != shuffle) {
            shuffleEnabled = shuffle;
            resetShuffleHistory();
        }
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().putInt(MODE, repeatMode)
                .putBoolean(SHUFFLE, shuffleEnabled).apply();
        publish();
    }

    RemoteLibrary.Playback remotePlayback() {
        return new RemoteLibrary.Playback(currentUri, title, index, queue.size(), queueRevision,
                shuffleEnabled ? 2 : repeatMode == MODE_REPEAT_ONE ? 1 : repeatMode == MODE_REPEAT_ALL ? 3 : 0);
    }

    RemoteLibrary.QueuePage remoteQueuePage(int requestedOffset, int limit) {
        int offset = Math.min(queue.size(), requestedOffset < 0 ? Math.max(0, index - 16) : requestedOffset);
        int end = offset + Math.min(limit, queue.size() - offset);
        return new RemoteLibrary.QueuePage(remotePlayback(), offset, new ArrayList<>(queue.subList(offset, end)));
    }

    LocalBinder remoteQueue() { return binder; }

    private boolean playQueueIndex(int position, long revision) {
        if (destroyed || revision != queueRevision || position < 0 || position >= queue.size()) return false;
        index = position;
        playNext.remove(Integer.valueOf(index));
        resetShuffleHistory();
        openCurrent(0);
        return true;
    }

    private static final class QueueEdit {
        final ArrayList<String> entries;
        final Runnable apply;

        QueueEdit(ArrayList<String> entries, Runnable apply) {
            this.entries = entries;
            this.apply = apply;
        }
    }

    private static final class PendingQueueEdit {
        final Supplier<QueueEdit> prepare;
        final CompletableFuture<Boolean> result = new CompletableFuture<>();

        PendingQueueEdit(Supplier<QueueEdit> prepare) {
            this.prepare = prepare;
        }
    }

    private final ExecutorService queueWriter = Executors.newSingleThreadExecutor();
    private final ArrayDeque<PendingQueueEdit> queueEdits = new ArrayDeque<>();
    private boolean queueWriteInFlight;

    private CompletableFuture<Boolean> editQueue(Supplier<QueueEdit> prepare) {
        if (destroyed) return CompletableFuture.completedFuture(false);
        PendingQueueEdit pending = new PendingQueueEdit(prepare);
        queueEdits.addLast(pending);
        writeNextQueueEdit();
        return pending.result;
    }

    private void writeNextQueueEdit() {
        while (!destroyed && !queueWriteInFlight && !queueEdits.isEmpty()) {
            PendingQueueEdit pending = queueEdits.removeFirst();
            QueueEdit edit = pending.prepare.get();
            if (edit == null || edit.entries == null) {
                pending.result.complete(edit != null);
                continue;
            }
            queueWriteInFlight = true;
            queueWriter.execute(() -> {
                boolean saved = saveQueue(edit.entries);
                handler.post(() -> {
                    try {
                        if (saved && !destroyed) edit.apply.run();
                        pending.result.complete(saved && !destroyed);
                    } finally {
                        queueWriteInFlight = false;
                        writeNextQueueEdit();
                    }
                });
            });
        }
    }

    private boolean saveQueue(ArrayList<String> entries) {
        try {
            PlaybackQueueStore.save(this, entries);
            return true;
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("HiFiQueue", "Cannot save playback queue", e);
            return false;
        }
    }

    private QueueEdit insertTrack(String uri, boolean next) {
        if (uri == null || uri.isEmpty()) return null;
        boolean empty = queue.isEmpty();
        int at = next && !empty ? index + 1 : queue.size();
        ArrayList<String> updated = new ArrayList<>(queue);
        updated.add(at, uri);
        return new QueueEdit(updated, () -> {
            queue.add(at, uri);
            remapPlayNext(i -> i >= at ? i + 1 : i);
            if (next && !empty) playNext.add(0, at);
            if (empty) index = 0;
            else if (at <= index) index++;
            finishQueueEdit(empty, false);
        });
    }

    private QueueEdit removeTrack(int at, long revision) {
        if (revision != queueRevision || at < 0 || at >= queue.size()) return null;
        ArrayList<String> updated = new ArrayList<>(queue);
        updated.remove(at);
        return new QueueEdit(updated, () -> {
            boolean wasCurrent = at == index;
            boolean shouldPlay = playWhenReady && at < updated.size();
            if (!shouldPlay && wasCurrent) audioManager.abandonAudioFocusRequest(focusRequest);
            queue.remove(at);
            remapPlayNext(i -> i == at ? -1 : i > at ? i - 1 : i);
            if (at < index) index--;
            if (index >= queue.size()) index = queue.size() - 1;
            playNext.remove(Integer.valueOf(index));
            finishQueueEdit(wasCurrent, shouldPlay);
        });
    }

    private QueueEdit moveTrack(int from, int to, long revision) {
        if (revision != queueRevision || from < 0 || to < 0
                || from >= queue.size() || to >= queue.size()) return null;
        if (from == to) return new QueueEdit(null, null);
        ArrayList<String> updated = new ArrayList<>(queue);
        updated.add(to, updated.remove(from));
        return new QueueEdit(updated, () -> {
            queue.add(to, queue.remove(from));
            java.util.function.IntUnaryOperator remap = i -> {
                if (i == from) return to;
                if (from < to && i > from && i <= to) return i - 1;
                if (from > to && i >= to && i < from) return i + 1;
                return i;
            };
            index = remap.applyAsInt(index);
            remapPlayNext(remap);
            // Moving an explicitly queued track gives it its new place in the list.
            playNext.remove(Integer.valueOf(to));
            finishQueueEdit(false, false);
        });
    }

    private void remapPlayNext(java.util.function.IntUnaryOperator remap) {
        for (int i = playNext.size() - 1; i >= 0; i--) {
            int updated = remap.applyAsInt(playNext.get(i));
            if (updated < 0) playNext.remove(i);
            else playNext.set(i, updated);
        }
    }

    private void finishQueueEdit(boolean changedTrack, boolean shouldPlay) {
        queueRevision++;
        resetShuffleHistory();
        if (queue.isEmpty()) {
            releasePlayer();
            playWhenReady = false;
            currentUri = title = artist = album = error = "";
            audioFormat = null;
            loadTrack();
            fileQuality = "";
            restoredPosition = restoredDuration = 0;
            session.setActive(false);
            audioManager.abandonAudioFocusRequest(focusRequest);
            stopForeground(STOP_FOREGROUND_REMOVE);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFICATION_ID);
            getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().clear().putInt(MODE, repeatMode)
                    .putBoolean(SHUFFLE, shuffleEnabled).apply();
            publish();
        } else if (changedTrack) {
            openCurrent(0, shouldPlay);
        } else {
            persistState();
            publish();
        }
    }

    private void openCurrent(int resumePosition) {
        openCurrent(resumePosition, true);
    }

    private void openCurrent(int resumePosition, boolean shouldPlay) {
        releasePlayer();
        if (index < 0 || index >= queue.size()) return;
        currentUri = queue.get(index);
        historyRecorded = false;
        restoredPosition = Math.max(0, resumePosition);
        restoredDuration = 0;
        error = "";
        playWhenReady = shouldPlay;
        session.setActive(true);
        openingTrack = true;
        loadTrack();
        boolean remote = dlna.selected();
        if (remote && trackDetails != null) startRemoteCurrent();
        persistState();
        if (remote) return;

        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(this, Uri.parse(currentUri));
            player.setOnPreparedListener(mp -> {
                prepared = true;
                restoredDuration = mp.getDuration();
                if (restoredPosition > 0) {
                    int target = Math.min(restoredPosition, Math.max(0, restoredDuration - 1000));
                    mp.setOnSeekCompleteListener(seeked -> {
                        seeked.setOnSeekCompleteListener(null);
                        playbackReady = true;
                        finishOpening(seeked);
                    });
                    mp.seekTo(target);
                } else {
                    playbackReady = true;
                    finishOpening(mp);
                }
            });
            player.setOnCompletionListener(mp -> {
                if (repeatMode == MODE_REPEAT_ONE) openCurrent(0);
                else skip(1);
            });
            player.setOnErrorListener((mp, what, extra) -> {
                error = UiText.get(R.string.hifi_playback_error_b3ddb9) + what + ")";
                prepared = false;
                openingTrack = false;
                session.setActive(false);
                publish();
                stopForeground(STOP_FOREGROUND_REMOVE);
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            error = UiText.get(R.string.hifi_could_not_open_file_550957) + e.getClass().getSimpleName();
            releasePlayer();
            session.setActive(false);
            publish();
        }
    }

    private void startRemoteCurrent() {
        if (!dlna.selected() || trackDetails == null || !openingTrack) return;
        if (!"FLAC".equalsIgnoreCase(trackDetails.format.format())
                && !"audio/flac".equalsIgnoreCase(trackDetails.mime)
                && !"audio/x-flac".equalsIgnoreCase(trackDetails.mime)) {
            openingTrack = false;
            error = UiText.get(R.string.hifi_dlna_only_flac_is_currently_supported_d877b1);
            publish(); return;
        }
        restoredDuration = (int) Math.max(0, trackDetails.duration);
        dlna.open(Uri.parse(currentUri), trackDetails, playWhenReady, restoredPosition);
    }

    private void selectOutput(DlnaDiscovery.Renderer renderer) {
        if (renderer == null) {
            if (!dlna.selected()) return;
            int resume = dlna.position();
            dlna.stop(); dlna.select(null);
            if (index >= 0 && index < queue.size()) openCurrent(resume, false);
            else { publish(); updateNotification(); }
            return;
        }
        if (prepared && player != null && player.isPlaying()) pause();
        releasePlayer();
        if (dlna.selected()) dlna.stop();
        dlna.select(renderer);
        dlna.refreshVolume();
        if (index >= 0 && index < queue.size()) openCurrent(restoredPosition);
        else { publish(); updateNotification(); }
    }

    private void finishOpening(MediaPlayer preparedPlayer) {
        if (preparedPlayer != player || !openingTrack || !playbackReady || trackDetails == null) return;
        openingTrack = false;
        if (playWhenReady && requestFocus()) preparedPlayer.start();
        publish();
        updateNotification();
        persistState();
    }

    private void play() {
        if (dlna.selected()) {
            playWhenReady = true;
            if (!openingTrack && !currentUri.isEmpty()) dlna.play();
            else if (currentUri.isEmpty() && !queue.isEmpty()) openCurrent(0);
            return;
        }
        if (player == null && !queue.isEmpty()) { openCurrent(restoredPosition); return; }
        playWhenReady = true;
        if (prepared && !openingTrack && player != null && !player.isPlaying()) {
            if (!requestFocus()) return;
            player.start();
            publish();
            updateNotification();
            persistState();
        }
    }

    private void pause() {
        playWhenReady = false;
        if (dlna.selected()) { dlna.pause(); return; }
        if (prepared && player != null && player.isPlaying()) player.pause();
        audioManager.abandonAudioFocusRequest(focusRequest);
        publish();
        updateNotification();
        persistState();
    }

    private void previous() {
        int elapsed = dlna.selected() ? dlna.position() : prepared && player != null ? player.getCurrentPosition() : restoredPosition;
        if (elapsed > 3000) seek(0);
        else skip(-1);
    }

    private void skip(int direction) {
        if (queue.isEmpty()) return;
        int next;
        if (direction > 0 && !playNext.isEmpty()) {
            next = playNext.remove(0);
            if (shufflePosition + 1 < shuffleHistory.size()) {
                shuffleHistory.subList(shufflePosition + 1, shuffleHistory.size()).clear();
            }
            shuffleHistory.add(next);
            shufflePosition = shuffleHistory.size() - 1;
        } else if (shuffleEnabled) {
            if (shuffleHistory.isEmpty()) resetShuffleHistory();
            if (direction < 0) {
                if (shufflePosition <= 0) return;
                next = shuffleHistory.get(--shufflePosition);
            } else if (shufflePosition + 1 < shuffleHistory.size()) {
                next = shuffleHistory.get(++shufflePosition);
            } else {
                HashSet<Integer> visited = new HashSet<>(shuffleHistory);
                if (visited.size() >= queue.size()) {
                    if (repeatMode != MODE_REPEAT_ALL) {
                        pause();
                        return;
                    }
                    resetShuffleHistory();
                    visited.clear();
                    visited.add(index);
                }
                ArrayList<Integer> candidates = new ArrayList<>();
                for (int i = 0; i < queue.size(); i++) if (!visited.contains(i)) candidates.add(i);
                next = candidates.isEmpty() ? index : candidates.get(random.nextInt(candidates.size()));
                shuffleHistory.add(next);
                shufflePosition++;
            }
        } else {
            next = index + direction;
            if (repeatMode == MODE_REPEAT_ALL) {
                if (next < 0) next = queue.size() - 1;
                if (next >= queue.size()) next = 0;
            }
        }
        if (next < 0 || next >= queue.size()) {
            if (dlna.selected()) dlna.stop();
            if (prepared && player != null && player.isPlaying()) player.pause();
            playWhenReady = false;
            publish();
            updateNotification();
            return;
        }
        index = next;
        openCurrent(0);
    }

    private void resetShuffleHistory() {
        shuffleHistory.clear();
        if (index >= 0 && index < queue.size()) {
            shuffleHistory.add(index);
            shufflePosition = 0;
        } else shufflePosition = -1;
    }

    private void seek(int positionMs) {
        if (dlna.selected()) {
            restoredPosition = Math.max(0, positionMs);
            dlna.seek(restoredPosition);
            publish(); return;
        }
        if (prepared && player != null) {
            restoredPosition = Math.max(0, Math.min(positionMs, player.getDuration()));
            player.seekTo(restoredPosition);
        } else if (!currentUri.isEmpty()) {
            restoredPosition = Math.max(0, positionMs);
        }
        persistState();
        publish();
    }

    private record PlaybackSnapshot(MediaMetadata metadata, Bitmap artwork, String uri,
                                    String error, String quality,
                                    boolean playing, String outputName, boolean remote, int outputVolume,
                                    int queueSize, int queueIndex, long queueRevision, int repeatMode,
                                    boolean shuffleEnabled) { }

    private PlaybackSnapshot publishedState;
    private long stateVersion;
    private int publishedPosition = -1;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (openingTrack || !isPlaying()) return;
            int position = playbackPosition();
            publishProgress(position);
            persistProgress(position);
            handler.postDelayed(this, 1000);
        }
    };

    private boolean isPlaying() {
        return dlna.selected() ? dlna.playing() : prepared && player != null && player.isPlaying();
    }

    private int playbackPosition() {
        return dlna.selected() ? dlna.position()
                : prepared && player != null ? player.getCurrentPosition() : restoredPosition;
    }

    private void publish() { publish(false); }

    private boolean publish(boolean force) {
        if (openingTrack) return false;
        boolean playing = isPlaying();
        if (playing && !historyRecorded && !currentUri.isEmpty()) {
            historyRecorded = true;
            String uri = currentUri;
            String track = title;
            long time = System.currentTimeMillis();
            Context app = getApplicationContext();
            artworkExecutor.execute(() -> {
                try (PlayHistory history = new PlayHistory(app)) { history.record(uri, track, time); }
                catch (RuntimeException e) { android.util.Log.w("HiFiPlayer", "Cannot save playback history", e); }
            });
        }
        int position = playbackPosition();
        int duration = !dlna.selected() && prepared && player != null ? player.getDuration() : restoredDuration;
        publishMetadata(duration);
        if (!playing) handler.removeCallbacks(ticker);
        else if (!handler.hasCallbacks(ticker)) handler.postDelayed(ticker, 1000);

        PlaybackSnapshot snapshot = new PlaybackSnapshot(publishedMetadata, artwork, currentUri, error, fileQuality,
                playing, dlna.name(), dlna.selected(), dlna.volume(), queue.size(), index, queueRevision,
                repeatMode, shuffleEnabled);
        boolean changed = !snapshot.equals(publishedState);
        if (!changed && !force) {
            publishProgress(position);
            return false;
        }

        publishedState = snapshot;
        updateSessionPosition(position, playing);
        Intent state = new Intent(STATE).setPackage(getPackageName());
        state.putExtra("state_version", ++stateVersion);
        state.putExtra("title", title);
        state.putExtra("artist", artist);
        state.putExtra("album", album);
        state.putExtra("uri", currentUri);
        state.putExtra("error", error);
        state.putExtra("quality", UiText.qualityLabel(fileQuality));
        state.putExtra("bitrate", bitrate);
        state.putExtra("playing", playing);
        state.putExtra("output_name", snapshot.outputName());
        state.putExtra("output_remote", snapshot.remote());
        state.putExtra("output_volume", snapshot.outputVolume());
        state.putExtra("position", position);
        state.putExtra("duration", duration);
        state.putExtra("queue_size", snapshot.queueSize());
        state.putExtra("queue_index", index);
        state.putExtra("queue_revision", queueRevision);
        state.putExtra(MODE, repeatMode);
        state.putExtra(SHUFFLE, shuffleEnabled);
        sendBroadcast(state);
        return changed;
    }

    private void publishProgress(int position) {
        if (publishedState == null || publishedPosition == position) return;
        updateSessionPosition(position, publishedState.playing());
        sendBroadcast(new Intent(PROGRESS).setPackage(getPackageName())
                .putExtra("state_version", stateVersion)
                .putExtra("position", position));
    }

    private void updateSessionPosition(int position, boolean playing) {
        publishedPosition = position;
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
                PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT |
                PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position, playing ? 1f : 0f).build());
    }

    private void persistProgress(int position) {
        long now = SystemClock.elapsedRealtime();
        if (currentUri.isEmpty() || now - lastSavedAt < 5000) return;
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().putInt("position", position).apply();
        lastSavedAt = now;
    }

    private void publishMetadata(int duration) {
        String mediaId = currentUri.isEmpty() ? "" : Long.toString(trackIdentity);
        String format = audioFormat == null ? "" : audioFormat.format();
        int bits = audioFormat == null ? 0 : audioFormat.bitDepth();
        int sampleRate = audioFormat == null ? 0 : audioFormat.sampleRate();
        if (publishedMetadata != null && artwork == publishedArtwork
                && Objects.equals(title, publishedValues.getString(MediaMetadata.METADATA_KEY_TITLE))
                && Objects.equals(artist, publishedValues.getString(MediaMetadata.METADATA_KEY_ARTIST))
                && Objects.equals(album, publishedValues.getString(MediaMetadata.METADATA_KEY_ALBUM))
                && mediaId.equals(publishedValues.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))
                && format.equals(publishedValues.getString(RemoteBluetooth.FORMAT))
                && bits == publishedValues.getLong(RemoteBluetooth.BITS)
                && sampleRate == publishedValues.getLong(RemoteBluetooth.SAMPLE_RATE)
                && bitrate == publishedValues.getLong(RemoteBluetooth.BITRATE)
                && duration == publishedValues.getLong(MediaMetadata.METADATA_KEY_DURATION)) return;
        MediaMetadataCompat.Builder metadata = new MediaMetadataCompat.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, artist)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaId)
                .putString(RemoteBluetooth.FORMAT, format)
                .putLong(RemoteBluetooth.BITS, bits)
                .putLong(RemoteBluetooth.SAMPLE_RATE, sampleRate)
                .putLong(RemoteBluetooth.BITRATE, bitrate);
        if (artwork != null) {
            metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork);
            metadata.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork);
        }
        publishedArtwork = artwork;
        publishedValues = metadata.build();
        publishedMetadata = (MediaMetadata) publishedValues.getMediaMetadata();
        session.setMetadata(publishedMetadata);
    }

    private void loadTrack() {
        if (currentUri.equals(artworkUri)
                && (trackDetails == null || !UiText.get(R.string.hifi_audio_file_e5f035).equals(trackDetails.title))) return;
        if (metadataRequest != null) metadataRequest.cancel(true);
        if (coverCancellation != null) coverCancellation.cancel();
        if (artworkRequest != null) artworkRequest.cancel(true);
        artworkUri = currentUri;
        artwork = null;
        trackDetails = null;
        audioFormat = null;
        bitrate = 0;
        long identity = ++trackIdentity;
        if (currentUri.isEmpty()) return;

        Uri uri = Uri.parse(currentUri);
        if (openingTrack) {
            title = LibraryStore.fallbackTitle(uri);
            artist = album = "";
            fileQuality = UiText.get(R.string.hifi_file_format_unknown_229fa6);
        }
        metadataRequest = metadataExecutor.submit(() -> {
            TrackMetadataStore.Track details = metadataStore.load(uri);
            if (Thread.currentThread().isInterrupted()) return;
            handler.post(() -> {
                if (destroyed || identity != trackIdentity) return;
                trackDetails = details;
                title = details.title;
                artist = details.artist;
                album = details.album;
                audioFormat = details.format;
                fileQuality = audioFormat.label();
                bitrate = details.bitrate;
                if (openingTrack && dlna.selected()) startRemoteCurrent();
                else if (openingTrack) finishOpening(player);
                else {
                    publish();
                    if (error.isEmpty()) updateNotification();
                }
                if (error.isEmpty()) requestTrackCover(uri, details, identity);
            });
        });
    }

    private void requestTrackCover(Uri uri, TrackMetadataStore.Track details, long identity) {
        CancellationSignal cancellation = new CancellationSignal();
        coverCancellation = cancellation;
        artworkRequest = artworkExecutor.submit(() -> {
            Bitmap result;
            try { result = metadataStore.cover(uri, details, cancellation); }
            catch (OperationCanceledException ignored) { return; }
            handler.post(() -> {
                if (destroyed || identity != trackIdentity || result == null) return;
                artwork = result;
                publish();
                updateNotification();
            });
        });
    }

    private PendingIntent command(String action, int requestCode) {
        return PendingIntent.getService(this, requestCode,
                new Intent(this, PlayerService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void updateNotification() {
        if (openingTrack || currentUri.isEmpty()) return;
        boolean playing = dlna.selected() ? dlna.playing() : prepared && player != null && player.isPlaying();
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title).setContentText(artist)
                .setContentIntent(openPlayer).setOngoing(playing).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,
                        UiText.get(R.string.hifi_back_1a9fb1), command(PREVIOUS, 1)).build())
                .addAction(new Notification.Action.Builder(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? UiText.get(R.string.hifi_pause_65530f) : UiText.get(R.string.hifi_play_0f8935), command(TOGGLE, 2)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,
                        UiText.get(R.string.hifi_next_ea58bb), command(NEXT, 3)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        if (artwork != null) builder.setLargeIcon(artwork);
        Notification notification = builder.build();
        if (playing) startForeground(NOTIFICATION_ID, notification);
        else {
            stopForeground(STOP_FOREGROUND_REMOVE);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID, notification);
        }
    }

    private void prepareForUsbStorage() {
        if (dlna.selected()) {
            restoredPosition = dlna.position();
            dlna.stop();
            dlna.select(null);
        }
        if (player != null) {
            try {
                if (player.isPlaying()) player.pause();
                restoredPosition = player.getCurrentPosition();
            } catch (IllegalStateException ignored) { }
        }
        playWhenReady = false;
        persistState();
        releasePlayer();
        audioManager.abandonAudioFocusRequest(focusRequest);
        publish();
        updateNotification();
    }

    private void releasePlayer() {
        handler.removeCallbacks(ticker);
        prepared = false;
        openingTrack = false;
        playbackReady = false;
        if (player != null) {
            try { player.reset(); player.release(); } catch (Exception ignored) { }
            player = null;
        }
    }

    private void restoreLastTrack() {
        SharedPreferences saved = getSharedPreferences(STATE_PREFS, MODE_PRIVATE);
        int legacyMode = saved.getInt(MODE, MODE_NORMAL);
        repeatMode = legacyMode == MODE_REPEAT_ALL || legacyMode == MODE_REPEAT_ONE ? legacyMode : MODE_NORMAL;
        shuffleEnabled = saved.getBoolean(SHUFFLE, legacyMode == MODE_SHUFFLE);
        try { queue.addAll(PlaybackQueueStore.load(this)); }
        catch (IOException ignored) { }
        if (queue.isEmpty()) {
            try {
                JSONArray entries = new JSONArray(saved.getString("queue", "[]"));
                for (int i = 0; i < entries.length(); i++) queue.add(entries.getString(i));
                if (!queue.isEmpty()) {
                    try {
                        PlaybackQueueStore.save(this, queue);
                        saved.edit().remove("queue").apply();
                    } catch (IOException ignored) { }
                }
            } catch (Exception ignored) { queue.clear(); }
        }
        if (queue.isEmpty()) return;
        index = Math.max(0, Math.min(saved.getInt("index", 0), queue.size() - 1));
        resetShuffleHistory();
        try {
            JSONArray pending = new JSONArray(saved.getString("play_next", "[]"));
            for (int i = 0; i < pending.length(); i++) {
                int position = pending.getInt(i);
                if (position >= 0 && position < queue.size() && position != index) playNext.add(position);
            }
        } catch (Exception ignored) { }
        currentUri = queue.get(index);
        title = LibraryStore.titleOrFallback(Uri.parse(currentUri), saved.getString("title", null));
        artist = saved.getString("artist", "");
        album = saved.getString("album", "");
        fileQuality = saved.getString("quality", fileQuality);
        restoredPosition = Math.max(0, saved.getInt("position", 0));
        restoredDuration = Math.max(0, saved.getInt("duration", 0));
    }

    private void persistState() {
        if (currentUri.isEmpty()) return;
        int position = prepared && player != null ? player.getCurrentPosition() : restoredPosition;
        int duration = prepared && player != null ? player.getDuration() : restoredDuration;
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit()
                .putInt("index", index).putString("title", title).putString("artist", artist)
                .putString("album", album).putString("quality", fileQuality)
                .putInt("position", position).putInt("duration", duration)
                .putString("play_next", new JSONArray(playNext).toString()).apply();
        lastSavedAt = SystemClock.elapsedRealtime();
    }

    private boolean requestFocus() {
        if (audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return true;
        error = UiText.get(R.string.hifi_another_player_is_using_the_audio_output_eb25f6);
        playWhenReady = false;
        publish();
        return false;
    }

    @Override public void onDestroy() {
        destroyed = true;
        while (!queueEdits.isEmpty()) queueEdits.removeFirst().result.complete(false);
        queueWriter.shutdown();
        remoteBluetooth.close();
        dlna.close();
        discoveryExecutor.shutdownNow();
        if (metadataRequest != null) metadataRequest.cancel(true);
        if (coverCancellation != null) coverCancellation.cancel();
        if (artworkRequest != null) artworkRequest.cancel(true);
        metadataExecutor.shutdown();
        artworkExecutor.shutdown();
        persistState();
        releasePlayer();
        audioManager.abandonAudioFocusRequest(focusRequest);
        session.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return binder; }
}
