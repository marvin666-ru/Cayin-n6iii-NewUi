package dev.hificontrol.n6launcher;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ExternalMediaSessions {
    private final Context context;
    private final Handler handler;
    private final Runnable onChanged;
    private final MediaSessionManager manager;
    private final ComponentName listenerComponent;
    private final Map<MediaSession.Token, Session> sessions = new LinkedHashMap<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener listener = this::replaceSessions;
    private boolean registered;

    ExternalMediaSessions(Context context, Handler handler, Runnable onChanged) {
        this.context = context;
        this.handler = handler;
        this.onChanged = onChanged;
        manager = context.getSystemService(MediaSessionManager.class);
        listenerComponent = new ComponentName(context, ExternalMediaListener.class);
    }

    boolean hasAccess() {
        return context.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(listenerComponent);
    }

    void refresh() {
        if (manager == null || !hasAccess()) {
            stop();
            onChanged.run();
            return;
        }
        try {
            if (!registered) {
                manager.addOnActiveSessionsChangedListener(listener, listenerComponent, handler);
                registered = true;
            }
            replaceSessions(manager.getActiveSessions(listenerComponent));
        } catch (SecurityException ignored) {
            stop();
            onChanged.run();
        }
    }

    void stop() {
        if (registered) manager.removeOnActiveSessionsChangedListener(listener);
        registered = false;
        for (Session session : sessions.values()) session.controller.unregisterCallback(session.callback);
        sessions.clear();
    }

    private void replaceSessions(List<MediaController> active) {
        if (!registered) return;
        Map<MediaSession.Token, Session> updated = new LinkedHashMap<>();
        if (active != null) {
            for (MediaController controller : active) {
                if (context.getPackageName().equals(controller.getPackageName())) continue;
                MediaSession.Token token = controller.getSessionToken();
                if (updated.containsKey(token)) continue;
                Session session = sessions.remove(token);
                if (session == null) session = new Session(controller);
                updated.put(token, session);
            }
        }
        for (Session session : sessions.values()) session.controller.unregisterCallback(session.callback);
        sessions.clear();
        sessions.putAll(updated);
        onChanged.run();
    }

    Session select(Session previous, boolean showPaused) {
        Session retained = previous == null ? null : sessions.get(previous.controller.getSessionToken());
        // MediaSessionManager returns active sessions in system priority order.
        for (Session session : sessions.values()) {
            if (session.isPlaying()) return session;
        }
        for (Session session : sessions.values()) {
            if (session.isStarting()) return session;
        }
        if (retained != null && retained.isPaused() && retained.hasTrack()) return retained;
        if (showPaused) {
            for (Session session : sessions.values()) {
                if (session.isPaused() && session.hasTrack()) return session;
            }
        }
        return null;
    }

    Session selectPinned(String packageName) {
        Session paused = null;
        for (Session session : sessions.values()) {
            if (!packageName.equals(session.controller.getPackageName())) continue;
            if (session.isPlaying()) return session;
            if (paused == null && (session.hasTrack() || session.isStarting() || session.canToggle())) {
                paused = session;
            }
        }
        return paused;
    }

    Set<String> playerPackages() {
        Set<String> packages = new HashSet<>();
        for (Session session : sessions.values()) {
            if (session.isPlaying() || session.isStarting() || session.hasTrack()) {
                packages.add(session.controller.getPackageName());
            }
        }
        return packages;
    }

    final class Session {
        final MediaController controller;
        final String appLabel;
        private PlaybackState state;
        private MediaMetadata metadata;
        private final MediaController.Callback callback = new MediaController.Callback() {
            @Override public void onPlaybackStateChanged(PlaybackState newState) {
                state = newState;
                if (registered) onChanged.run();
            }

            @Override public void onMetadataChanged(MediaMetadata newMetadata) {
                metadata = newMetadata;
                if (registered) onChanged.run();
            }

            @Override public void onQueueChanged(List<MediaSession.QueueItem> queue) {
                if (registered) onChanged.run();
            }

            @Override public void onSessionDestroyed() {
                MediaSession.Token token = controller.getSessionToken();
                if (sessions.get(token) != Session.this) return;
                sessions.remove(token);
                controller.unregisterCallback(this);
                if (registered) onChanged.run();
            }
        };

        Session(MediaController controller) {
            this.controller = controller;
            PackageManager packages = context.getPackageManager();
            String label = controller.getPackageName();
            try { label = packages.getApplicationInfo(label, 0).loadLabel(packages).toString(); }
            catch (PackageManager.NameNotFoundException ignored) { }
            appLabel = label;
            controller.registerCallback(callback, handler);
            state = controller.getPlaybackState();
            metadata = controller.getMetadata();
        }

        String title() {
            String value = string(MediaMetadata.METADATA_KEY_TITLE);
            if (value.isEmpty()) value = string(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            return value.isEmpty() ? UiText.get(R.string.hifi_external_player_04b0e5) : value;
        }

        String artist() {
            String value = string(MediaMetadata.METADATA_KEY_ARTIST);
            return value.isEmpty() ? string(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) : value;
        }

        String album() { return string(MediaMetadata.METADATA_KEY_ALBUM); }

        String subtitle() {
            String artist = artist();
            return artist.isEmpty() ? appLabel : appLabel + " · " + artist;
        }

        private String string(String key) {
            String value = metadata == null ? null : metadata.getString(key);
            return value == null ? "" : value;
        }

        private boolean hasTrack() {
            return !TextUtils.isEmpty(string(MediaMetadata.METADATA_KEY_TITLE))
                    || !TextUtils.isEmpty(string(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        }

        MediaMetadata metadata() { return metadata; }
        PlaybackState playbackState() { return state; }

        Bitmap artwork() {
            return metadata == null ? null : metadata.getDescription().getIconBitmap();
        }

        Uri artworkUri() {
            return metadata == null ? null : metadata.getDescription().getIconUri();
        }

        int duration() {
            return metadata == null ? 0 : asMillis(metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
        }

        int position() {
            if (state == null || state.getPosition() < 0) return 0;
            double current = state.getPosition();
            long updated = state.getLastPositionUpdateTime();
            if (isPlaying() && updated > 0) {
                current += Math.max(0, SystemClock.elapsedRealtime() - updated) * (double) state.getPlaybackSpeed();
            }
            int end = duration();
            return asMillis(end > 0 ? Math.min(current, end) : current);
        }

        boolean isPlaying() { return state != null && state.getState() == PlaybackState.STATE_PLAYING; }

        private boolean isPaused() {
            return state != null && state.getState() == PlaybackState.STATE_PAUSED;
        }

        private boolean isStarting() {
            return state != null && (state.getState() == PlaybackState.STATE_BUFFERING
                    || state.getState() == PlaybackState.STATE_CONNECTING);
        }

        boolean supports(long actions) { return state != null && (state.getActions() & actions) != 0; }

        boolean canToggle() { return supports(toggleAction() | PlaybackState.ACTION_PLAY_PAUSE); }

        private long toggleAction() {
            return isPlaying() || isStarting() ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY;
        }

        boolean showsPause() { return toggleAction() == PlaybackState.ACTION_PAUSE; }

        void toggle() {
            if (supports(toggleAction())) {
                if (showsPause()) controller.getTransportControls().pause();
                else controller.getTransportControls().play();
            } else if (supports(PlaybackState.ACTION_PLAY_PAUSE)) {
                controller.dispatchMediaButtonEvent(new android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                controller.dispatchMediaButtonEvent(new android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            }
        }

        List<MediaSession.QueueItem> queue() {
            List<MediaSession.QueueItem> items = controller.getQueue();
            return items == null ? java.util.Collections.emptyList() : items;
        }

        boolean hasQueue() { return !queue().isEmpty(); }

        void skipTo(long queueId) {
            if (supports(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)) {
                controller.getTransportControls().skipToQueueItem(queueId);
            }
        }

        void next() {
            if (supports(PlaybackState.ACTION_SKIP_TO_NEXT)) controller.getTransportControls().skipToNext();
        }

        void previous() {
            if (supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) controller.getTransportControls().skipToPrevious();
        }

        void seek(int position) {
            if (duration() > 0 && supports(PlaybackState.ACTION_SEEK_TO)) {
                controller.getTransportControls().seekTo(position);
            }
        }
    }

    private static int asMillis(double value) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, value));
    }
}
