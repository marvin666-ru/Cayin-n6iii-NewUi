package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Local now-playing layout. Playback commands remain with the owning Activity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class NowPlayingContent extends LinearLayout {
    interface Callbacks {
        void onLyrics();
        void onFavorite();
        void onMore();
        void onOutput();
        void onAlbum();
        void onSeekChanged(int position);
        void onSeekStart();
        void onSeekStop(int position);
        void onRemainingTime();
        void onRepeat();
        void onPrevious();
        void onPlayPause();
        void onNext();
        void onShuffle();
    }

    static final class State {
        final Bitmap cover;
        final String title, artist, album, quality, time, duration, error;
        final boolean hiRes, playing, qualityKnown;
        final int repeatMode;

        State(Bitmap cover, String title, String artist, String album, String quality,
              String time, String duration, String error, boolean hiRes, boolean qualityKnown, boolean playing,
              int repeatMode) {
            this.cover = cover;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.quality = quality;
            this.time = time;
            this.duration = duration;
            this.error = error;
            this.hiRes = hiRes;
            this.qualityKnown = qualityKnown;
            this.playing = playing;
            this.repeatMode = repeatMode;
        }
    }

    final RecordArtwork artwork;
    final ImageView favorite;
    final TextView quality, hiResBadge, title, artist, album, time, queuePosition, duration;
    final SeekBar progress;
    final PlayerSideButton repeat, shuffle;
    final TransportButton previous, play, next;

    NowPlayingContent(Context context, Palette palette, Palette playerPalette,
                      State state, Callbacks callbacks) {
        super(context);
        setOrientation(VERTICAL);

        artwork = new RecordArtwork(context);
        artwork.setArtwork(state.cover);
        artwork.setOnClickListener(v -> callbacks.onLyrics());
        artwork.setContentDescription(UiText.get(R.string.hifi_lyrics_94172b));
        int screenWidth = getResources().getDisplayMetrics().widthPixels - dp(40);
        int side = Math.min(dp(317), screenWidth);
        LayoutParams artworkParams = new LayoutParams(Math.min(dp(378), screenWidth), side);
        artworkParams.gravity = Gravity.CENTER_HORIZONTAL;
        artworkParams.topMargin = dp(8);
        addView(artwork, artworkParams);

        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams actionParams = new LayoutParams(-1, dp(45));
        actionParams.topMargin = dp(8);
        addView(actions, actionParams);
        favorite = actionButton(actions, palette, R.drawable.player_heart_outline,
                UiText.get(R.string.hifi_add_to_favorites_2a6b5f), callbacks::onFavorite);
        hiResBadge = text(state.hiRes ? "HR" : "SR", 10,
                state.hiRes ? palette.background : palette.text, true);
        hiResBadge.setGravity(Gravity.CENTER);
        hiResBadge.setBackground(rounded(state.hiRes ? Palette.HI_RES : palette.panel, 4));
        LayoutParams badgeParams = new LayoutParams(dp(28), dp(18));
        badgeParams.leftMargin = dp(3);
        actions.addView(hiResBadge, badgeParams);
        hiResBadge.setVisibility(state.qualityKnown ? VISIBLE : GONE);
        LinearLayout format = row();
        format.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        actions.addView(format, new LayoutParams(0, -1, 1));
        quality = text(state.quality, 11, palette.muted, false);
        quality.setSingleLine(true);
        quality.setEllipsize(TextUtils.TruncateAt.END);
        format.addView(quality, new LayoutParams(-2, -2));
        ImageView more = actionButton(actions, palette, R.drawable.player_more,
                UiText.get(R.string.hifi_current_track_actions_19559f), callbacks::onMore, 38);

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        labels.setPadding(0, dp(10), 0, dp(4));
        addView(labels, new LayoutParams(-1, -2));
        title = metadata(labels, state.title, 26, palette.text, true, 0, 2);
        artist = metadata(labels, state.artist, 16, palette.text, false, 0, 2);
        album = metadata(labels, state.album, 12, palette.muted, false, 0, 0);
        labels.setContentDescription(UiText.get(R.string.hifi_open_artist_albums_and_current_album_tracks_5a3def));
        labels.setOnClickListener(v -> callbacks.onAlbum());

        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        labels.removeView(title);
        labels.addView(heading, 0, new LayoutParams(-1, dp(44)));
        heading.addView(title, new LayoutParams(0, -1, 1));
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        actions.removeView(favorite);
        actions.removeView(more);
        heading.addView(favorite, new LayoutParams(dp(42), dp(44)));
        heading.addView(more, new LayoutParams(dp(36), dp(44)));
        actions.removeView(hiResBadge);
        actions.addView(hiResBadge, badgeParams);
        removeView(labels);
        addView(labels, 1);

        progress = new SeekBar(context);
        ColorStateList accent = ColorStateList.valueOf(playerPalette.accent);
        progress.setProgressTintList(accent);
        progress.setThumbTintList(accent);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) callbacks.onSeekChanged(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { callbacks.onSeekStart(); }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                callbacks.onSeekStop(bar.getProgress());
            }
        });
        LayoutParams progressParams = new LayoutParams(-1, dp(36));
        progressParams.topMargin = dp(8);
        addView(progress, progressParams);
        progress.setTranslationY(-dp(6));
        LinearLayout times = row();
        times.setTranslationY(-dp(6));
        addView(times);
        time = addText(times, state.time, 11, palette.muted, false, 0, 0);
        time.setLayoutParams(new LayoutParams(0, -2, 1));
        queuePosition = addText(times, "", 11, palette.muted, false, 0, 0);
        queuePosition.setSingleLine(true);
        queuePosition.setGravity(Gravity.CENTER);
        queuePosition.setLayoutParams(new LayoutParams(0, -2, 2));
        duration = addText(times, state.duration, 11, palette.muted, false, 0, 0);
        duration.setGravity(Gravity.END);
        duration.setLayoutParams(new LayoutParams(0, -2, 1));
        duration.setOnClickListener(v -> callbacks.onRemainingTime());

        PlaybackDeck controls = new PlaybackDeck(context, playerPalette, true);
        LayoutParams controlsParams = new LayoutParams(-1, dp(62));
        controlsParams.topMargin = dp(6);
        controlsParams.bottomMargin = dp(6);
        addView(controls, controlsParams);
        repeat = controls.addMode(state.repeatMode, callbacks::onRepeat);
        previous = controls.addTransport(TransportButton.PREVIOUS, false, callbacks::onPrevious);
        play = controls.addTransport(state.playing ? TransportButton.PAUSE : TransportButton.PLAY,
                true, callbacks::onPlayPause);
        next = controls.addTransport(TransportButton.NEXT, false, callbacks::onNext);
        shuffle = controls.addMode(PlayerService.MODE_SHUFFLE, callbacks::onShuffle);
        if (!state.error.isEmpty()) addText(this, state.error, 12, 0xffe38f85, false, 12, 0);
    }

    /** Reserve space for all controls inside the actual window, including system bar insets. */
    void fitToHeight(int availableHeight) {
        if (availableHeight <= 0 || getMeasuredHeight() == 0) return;
        int fixedHeight = getMeasuredHeight() - artwork.getMeasuredHeight();
        int target = Math.min(dp(317), Math.max(dp(200), availableHeight - fixedHeight));
        LayoutParams params = (LayoutParams) artwork.getLayoutParams();
        if (params.height != target) {
            params.height = target;
            artwork.setLayoutParams(params);
        }
    }

    private ImageView actionButton(LinearLayout parent, Palette palette, int icon,
                                   String label, Runnable action) {
        return actionButton(parent, palette, icon, label, action, 44);
    }

    private ImageView actionButton(LinearLayout parent, Palette palette, int icon,
                                   String label, Runnable action, int widthDp) {
        ImageView button = new ImageView(getContext());
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setColorFilter(Palette.ICON);
        button.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        button.setImageResource(icon);
        button.setContentDescription(label);
        button.setOnClickListener(v -> action.run());
        parent.addView(button, new LayoutParams(dp(widthDp), -1));
        return button;
    }

    private TextView metadata(LinearLayout parent, String value, int sp, int color,
                              boolean bold, int top, int bottom) {
        TextView label = addText(parent, value, sp, color, bold, top, bottom);
        label.setLayoutParams(new LayoutParams(-1, -2));
        label.setGravity(Gravity.START);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private TextView addText(LinearLayout parent, String value, int sp, int color,
                             boolean bold, int top, int bottom) {
        TextView label = text(value, sp, color, bold);
        LayoutParams params = new LayoutParams(-2, -2);
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(label, params);
        return label;
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView label = new TextView(getContext());
        label.setText(UiText.metadataLabel(value));
        label.setTextSize(sp);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private LinearLayout row() {
        LinearLayout line = new LinearLayout(getContext());
        line.setOrientation(HORIZONTAL);
        return line;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
