package dev.hificontrol.n6launcher;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class MusicLockActivity extends Activity {
    private static final String ENABLED = "music_lockscreen";
    private static final Palette PALETTE = Palette.GRAPHITE;

    static boolean enabled(Context context) {
        return "N6iii".equalsIgnoreCase(Build.DEVICE)
                && context.getSharedPreferences("launcher", Context.MODE_PRIVATE).getBoolean(ENABLED, true);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit()
                .putBoolean(ENABLED, enabled).apply();
        if (!enabled) MusicLockWake.disarm();
    }

    static boolean canShow(Context context) {
        if (!enabled(context)) return false;
        if (MusicLockWake.isArmed()) return true;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard == null || !keyguard.isKeyguardLocked()) return false;
        return !keyguard.isDeviceSecure()
                || (Settings.Secure.getInt(context.getContentResolver(), "lock_screen_show_notifications", 1) != 0
                && Settings.Secure.getInt(context.getContentResolver(), "lock_screen_allow_private_notifications", 0) != 0);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExternalMediaSessions external;
    private ExternalMediaSessions.Session selectedExternal;
    private MediaController local;
    private PlaybackState localState, shownState;
    private MediaMetadata localMetadata;
    private int duration;
    private boolean bound, started, dismissing, scrubbing, swiping;
    private float downX, downY;
    private boolean touchInNotifications;
    private LinearLayout surface;
    private LockNotificationsView notifications;
    private final Rect touchBounds = new Rect();
    private final Runnable refreshNotifications = () -> {
        if (started && notifications != null) notifications.refresh();
    };
    private final Runnable notificationsChanged = () -> {
        handler.removeCallbacks(refreshNotifications);
        handler.post(refreshNotifications);
    };
    private RecordArtwork artwork;
    private Bitmap shownArtwork;
    private TextView title, artist, time;
    private SeekBar progress;
    private TransportButton previous, play, next;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!started || !playing(shownState)) return;
            updateProgress();
            handler.postDelayed(this, 500);
        }
    };
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            PlaybackState previousState = localState;
            localState = state;
            if (previousState != null && state != null
                    && previousState.getState() == state.getState()
                    && previousState.getActions() == state.getActions()) {
                if (selectedExternal == null) {
                    shownState = state;
                    updateProgress();
                    scheduleProgress();
                }
            } else {
                renderTrack();
            }
        }
        @Override public void onMetadataChanged(MediaMetadata metadata) {
            localMetadata = metadata;
            renderTrack();
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            local = ((PlayerService.LocalBinder) service).controller();
            local.registerCallback(callback, handler);
            localState = local.getPlaybackState();
            localMetadata = local.getMetadata();
            renderTrack();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            disconnectLocal();
            renderTrack();
        }
    };
    private final BroadcastReceiver unlockReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!MusicLockWake.isArmed() && !dismissing) finishInstantly();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!canShow(this)) {
            finishInstantly();
            return;
        }
        setShowWhenLocked(true);
        overridePendingTransition(0, 0);
        if (getSystemService(KeyguardManager.class).isDeviceSecure()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarContrastEnforced(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(PALETTE.background);
        external = new ExternalMediaSessions(this, handler, this::renderTrack);
        drawScreen();
        surface.post(this::hideNavigationBar);
        registerReceiver(unlockReceiver, new IntentFilter(Intent.ACTION_USER_PRESENT));
    }

    @Override protected void onStart() {
        super.onStart();
        if (external == null || isFinishing()) return;
        started = true;
        if (!bound) {
            bound = bindService(new Intent(this, PlayerService.class), connection, Context.BIND_AUTO_CREATE);
        }
        external.refresh();
        renderTrack();
        ExternalMediaListener.observe(notificationsChanged);
        refreshNotifications.run();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!canShow(this) && !dismissing) finishInstantly();
        else refreshNotifications.run();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideNavigationBar();
    }

    private void hideNavigationBar() {
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller == null) return;
        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsets.Type.navigationBars());
    }

    @Override protected void onStop() {
        started = false;
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(refreshNotifications);
        ExternalMediaListener.removeObserver(notificationsChanged);
        if (external != null) external.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (external != null) unregisterReceiver(unlockReceiver);
        if (bound) unbindService(connection);
        disconnectLocal();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void disconnectLocal() {
        if (local != null) local.unregisterCallback(callback);
        local = null;
        localState = null;
        localMetadata = null;
    }

    private void drawScreen() {
        surface = new LinearLayout(this);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setGravity(Gravity.CENTER_HORIZONTAL);
        surface.setBackgroundColor(PALETTE.background);
        surface.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int navigationBottom = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            view.setPadding(bars.left + dp(24), bars.top + dp(12), bars.right + dp(24),
                    Math.max(bars.bottom, navigationBottom) + dp(10));
            return insets;
        });
        setContentView(surface);

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        date.setAllCaps(true);
        date.setLetterSpacing(.08f);
        date.setTextColor(PALETTE.muted);
        date.setTextSize(11);
        date.setGravity(Gravity.CENTER);
        surface.addView(date, new LinearLayout.LayoutParams(-1, dp(26)));

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(PALETTE.text);
        clock.setTextSize(64);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);
        clock.setSingleLine(true);
        clock.setGravity(Gravity.CENTER);
        surface.addView(clock, new LinearLayout.LayoutParams(-1, dp(92)));

        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setPadding(dp(12), dp(10), dp(12), dp(4));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(PALETTE.panel);
        panel.setCornerRadius(dp(12));
        player.setBackground(panel);
        LinearLayout.LayoutParams playerSize = new LinearLayout.LayoutParams(-1, -2);
        playerSize.topMargin = dp(8);
        surface.addView(player, playerSize);

        LinearLayout track = new LinearLayout(this);
        track.setGravity(Gravity.CENTER_VERTICAL);
        player.addView(track, new LinearLayout.LayoutParams(-1, -2));
        artwork = new RecordArtwork(this);
        artwork.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        track.addView(artwork, new LinearLayout.LayoutParams(dp(72), dp(59)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(9), 0, 0, 0);
        track.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        title = label(18, PALETTE.text, true);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        labels.addView(title, new LinearLayout.LayoutParams(-1, dp(28)));
        artist = label(13, PALETTE.muted, false);
        artist.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        labels.addView(artist, new LinearLayout.LayoutParams(-1, dp(22)));
        progress = new SeekBar(this);
        progress.setContentDescription(UiText.get(R.string.hifi_playback_position_483ce8));
        progress.setThumbTintList(ColorStateList.valueOf(PALETTE.accent));
        progress.setProgressTintList(ColorStateList.valueOf(PALETTE.accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(PALETTE.line));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) showTime(value, bar.getMax());
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { scrubbing = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                MediaController controller = selectedController();
                if (supports(playback(controller), PlaybackState.ACTION_SEEK_TO)) {
                    controller.getTransportControls().seekTo(bar.getProgress());
                }
                scrubbing = false;
                updateProgress();
            }
        });
        player.addView(progress, new LinearLayout.LayoutParams(-1, dp(26)));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        player.addView(controls, new LinearLayout.LayoutParams(-1, dp(49)));
        time = label(12, PALETTE.muted, false);
        controls.addView(time, new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout transport = new LinearLayout(this);
        transport.setGravity(Gravity.CENTER);
        controls.addView(transport, new LinearLayout.LayoutParams(-2, -1));
        previous = transport(transport, TransportButton.PREVIOUS,
                () -> skip(false));
        play = transport(transport, TransportButton.PLAY, this::toggle);
        next = transport(transport, TransportButton.NEXT, () -> skip(true));

        notifications = new LockNotificationsView(this, PALETTE, this::openNotification);
        surface.addView(notifications, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView unlock = label(13, PALETTE.muted, false);
        unlock.setText(UiText.get(R.string.hifi_swipe_up_ba4d5b));
        unlock.setContentDescription(UiText.get(R.string.hifi_unlock_c57a3d));
        unlock.setFocusable(true);
        unlock.setOnClickListener(v -> requestUnlock());
        surface.addView(unlock, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private TextView label(int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return view;
    }

    private TransportButton transport(LinearLayout row, int symbol, Runnable action) {
        TransportButton button = new TransportButton(this, symbol, Palette.ICON, dp(symbol == TransportButton.PLAY ? 21 : 16));
        button.setBackground(PlaybackDeck.flatKey(PALETTE, dp(28)));
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(48), dp(46));
        size.setMarginStart(dp(2));
        size.setMarginEnd(dp(2));
        row.addView(button, size);
        return button;
    }

    private MediaController selectedController() {
        return selectedExternal != null ? selectedExternal.controller : local;
    }

    private void renderTrack() {
        if (!started) return;
        ExternalMediaSessions.Session other = external.select(selectedExternal, true);
        selectedExternal = !playing(localState) && other != null
                && (other.isPlaying() || localMetadata == null) ? other : null;
        MediaMetadata metadata = selectedExternal == null ? localMetadata : selectedExternal.metadata();
        CharSequence song = metadata == null ? "" : metadata.getDescription().getTitle();
        setLabel(title, TextUtils.isEmpty(song) ? UiText.get(R.string.hifi_now_playing_a94943) : song);
        CharSequence byline = metadata == null ? "" : metadata.getText(MediaMetadata.METADATA_KEY_ARTIST);
        setLabel(artist, TextUtils.isEmpty(byline) && metadata != null ? metadata.getDescription().getSubtitle() : byline);
        Bitmap cover = metadata == null ? null : metadata.getDescription().getIconBitmap();
        if (shownArtwork != cover) {
            artwork.setArtwork(cover);
            shownArtwork = cover;
        }
        shownState = selectedExternal == null ? localState : selectedExternal.playbackState();
        duration = millis(metadata == null ? 0 : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
        play.setSymbol(reportsPlayback(shownState) ? TransportButton.PAUSE : TransportButton.PLAY);
        setTransport(previous, supports(shownState, PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        setTransport(next, supports(shownState, PlaybackState.ACTION_SKIP_TO_NEXT));
        setTransport(play, supports(shownState, (reportsPlayback(shownState) ? PlaybackState.ACTION_PAUSE
                : PlaybackState.ACTION_PLAY) | PlaybackState.ACTION_PLAY_PAUSE));
        updateProgress();
        scheduleProgress();
    }

    private void scheduleProgress() {
        handler.removeCallbacks(ticker);
        if (started && playing(shownState)) handler.postDelayed(ticker, 500);
    }

    private void updateProgress() {
        if (!started || scrubbing) return;
        PlaybackState state = shownState;
        long position = state == null ? 0 : state.getPosition();
        if (playing(state) && state.getLastPositionUpdateTime() > 0) {
            position += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
        }
        int shown = millis(duration > 0 ? Math.min(duration, position) : position);
        if (progress.getMax() != Math.max(1, duration)) progress.setMax(Math.max(1, duration));
        progress.setProgress(shown);
        progress.setEnabled(duration > 0 && supports(state, PlaybackState.ACTION_SEEK_TO));
        showTime(shown, duration);
    }

    private void showTime(int position, int duration) {
        setLabel(time, duration > 0 ? formatTime(position) + "  /  " + formatTime(duration) : "");
    }

    private static void setLabel(TextView view, CharSequence label) {
        if (label instanceof String) label = UiText.metadataLabel((String) label);
        if (!TextUtils.equals(view.getText(), label)) view.setText(label);
    }

    private static int millis(long value) { return (int) Math.min(Integer.MAX_VALUE, Math.max(0, value)); }
    private static String formatTime(int millis) {
        return String.format(Locale.ROOT, "%d:%02d", millis / 60000, millis / 1000 % 60);
    }

    private static PlaybackState playback(MediaController controller) {
        return controller == null ? null : controller.getPlaybackState();
    }
    private static boolean playing(PlaybackState state) {
        return state != null && state.getState() == PlaybackState.STATE_PLAYING;
    }
    private static boolean reportsPlayback(PlaybackState state) {
        return playing(state) || (state != null && (state.getState() == PlaybackState.STATE_BUFFERING
                || state.getState() == PlaybackState.STATE_CONNECTING));
    }
    private static boolean supports(PlaybackState state, long actions) {
        return state != null && (state.getActions() & actions) != 0;
    }
    private static void setTransport(View button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .45f);
    }

    private void skip(boolean forward) {
        MediaController controller = selectedController();
        if (!supports(playback(controller), forward ? PlaybackState.ACTION_SKIP_TO_NEXT
                : PlaybackState.ACTION_SKIP_TO_PREVIOUS)) return;
        if (forward) controller.getTransportControls().skipToNext();
        else controller.getTransportControls().skipToPrevious();
    }

    private void toggle() {
        MediaController controller = selectedController();
        PlaybackState state = playback(controller);
        boolean pause = reportsPlayback(state);
        if (supports(state, pause ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)) {
            if (pause) controller.getTransportControls().pause();
            else controller.getTransportControls().play();
        } else if (supports(state, PlaybackState.ACTION_PLAY_PAUSE)) {
            controller.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            controller.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            boolean inSeekBar = containsTouch(progress, event);
            touchInNotifications = containsTouch(notifications, event);
            boolean inScrollableNotifications = touchInNotifications
                    && (notifications.canScrollVertically(-1) || notifications.canScrollVertically(1));
            swiping = !inSeekBar && !inScrollableNotifications;
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            swiping = false;
        } else if (action == MotionEvent.ACTION_UP && swiping) {
            swiping = false;
            float rise = downY - event.getY();
            boolean cardSwipe = touchInNotifications && notifications.isHorizontalGesture();
            if (!cardSwipe && rise >= dp(60) && rise > Math.abs(event.getX() - downX) * 1.25f) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                requestUnlock();
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean containsTouch(View view, MotionEvent event) {
        return view != null && view.getGlobalVisibleRect(touchBounds)
                && touchBounds.contains((int) event.getRawX(), (int) event.getRawY());
    }

    private void openNotification(LockNotificationsView.OpenTarget target) {
        PendingIntent contentIntent = target.intent();
        PendingIntent destination = contentIntent != null && contentIntent.isActivity() ? contentIntent : null;
        Intent app = getPackageManager().getLaunchIntentForPackage(target.packageName());
        if (destination == null && app == null) {
            showNotificationOpenError();
            return;
        }
        requestUnlock(() -> {
            if (destination != null) {
                try {
                    destination.send();
                    ExternalMediaListener.dismissAfterOpen(target);
                    return;
                } catch (PendingIntent.CanceledException | SecurityException unavailable) {
                    // The notification may have been withdrawn during authentication.
                }
            }
            if (app != null) {
                try {
                    startActivity(app);
                    ExternalMediaListener.dismissAfterOpen(target);
                    return;
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    // The app may have been removed or disabled during authentication.
                }
            }
            showNotificationOpenError();
        });
    }

    private void showNotificationOpenError() {
        Toast.makeText(this, UiText.get(R.string.hifi_could_not_open_app_61f147), Toast.LENGTH_SHORT).show();
    }

    private void requestUnlock() {
        requestUnlock(null);
    }

    private void requestUnlock(Runnable afterUnlock) {
        if (dismissing) return;
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null) return;
        dismissing = true;
        if (!keyguard.isKeyguardLocked()) {
            finishUnlock(afterUnlock);
            return;
        }
        keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { finishUnlock(afterUnlock); }
            @Override public void onDismissCancelled() { dismissing = false; }
            @Override public void onDismissError() { dismissing = false; }
        });
    }

    private void finishUnlock(Runnable afterUnlock) {
        if (isFinishing() || isDestroyed()) return;
        MusicLockWake.disarm();
        if (afterUnlock != null) afterUnlock.run();
        super.finish();
        overridePendingTransition(0, R.anim.hifi_lock_exit_up);
    }

    private void finishInstantly() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
