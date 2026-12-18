package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Full-screen controls for an external Android media session. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class ExternalPlayerContent extends LinearLayout {
    interface Actions {
        void more();
        void seekPreview(int seconds);
        void seekStart();
        void seekStop(SeekBar bar);
        void previous();
        void playPause();
        void next();
    }

    final RecordArtwork artwork;
    final TextView title, artist, album, time, duration, sourceMarker;
    final SeekBar progress;
    final TransportButton previousButton, playButton, nextButton;

    ExternalPlayerContent(Context context, Palette palette, Palette playerPalette,
                          Bitmap cover, Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        artwork = new RecordArtwork(context);
        artwork.setArtwork(cover);
        int screenWidth = getResources().getDisplayMetrics().widthPixels - dp(40);
        int side = Math.min(dp(317), screenWidth);
        LayoutParams artSize = new LayoutParams(Math.min(dp(378), screenWidth), side);
        artSize.gravity = Gravity.CENTER_HORIZONTAL;
        addView(artwork, artSize);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        addView(buttons, new LayoutParams(-1, dp(45)));
        ImageView more = new ImageView(context);
        more.setScaleType(ImageView.ScaleType.CENTER);
        more.setColorFilter(Palette.ICON);
        more.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        more.setImageResource(R.drawable.player_more);
        more.setContentDescription(UiText.get(R.string.hifi_source_actions_6e5dd0));
        more.setOnClickListener(v -> actions.more());
        buttons.addView(more, new LayoutParams(dp(44), -1));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        LayoutParams labelsSize = new LayoutParams(-1, -2);
        labelsSize.topMargin = dp(12);
        addView(labels, labelsSize);
        title = label(labels, 23, palette.text, true, 2);
        artist = label(labels, 13, playerPalette.accent, false, 2);
        album = label(labels, 12, palette.muted, false, 0);

        progress = new SeekBar(context);
        ColorStateList accent = ColorStateList.valueOf(playerPalette.accent);
        progress.setProgressTintList(accent);
        progress.setThumbTintList(accent);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) actions.seekPreview(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { actions.seekStart(); }
            @Override public void onStopTrackingTouch(SeekBar bar) { actions.seekStop(bar); }
        });
        addView(progress, new LayoutParams(-1, dp(36)));
        LinearLayout times = new LinearLayout(context);
        times.setOrientation(HORIZONTAL);
        addView(times);
        time = new TextView(context);
        time.setTextSize(11);
        time.setTextColor(palette.muted);
        times.addView(time, new LayoutParams(0, -2, 1));
        duration = new TextView(context);
        duration.setTextSize(11);
        duration.setTextColor(palette.muted);
        times.addView(duration);

        PlaybackDeck controls = new PlaybackDeck(context, playerPalette, false);
        LayoutParams deckSize = new LayoutParams(-1, dp(62));
        deckSize.topMargin = dp(6);
        deckSize.bottomMargin = dp(6);
        addView(controls, deckSize);
        previousButton = controls.addTransport(TransportButton.PREVIOUS, false, actions::previous);
        playButton = controls.addTransport(TransportButton.PLAY, true, actions::playPause);
        nextButton = controls.addTransport(TransportButton.NEXT, false, actions::next);
        sourceMarker = new TextView(context);
    }

    private TextView label(LinearLayout parent, int sp, int color, boolean bold, int bottom) {
        TextView label = new TextView(getContext());
        label.setTextSize(sp);
        label.setTextColor(color);
        if (bold) label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams size = new LayoutParams(-1, -2);
        size.bottomMargin = dp(bottom);
        parent.addView(label, size);
        return label;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
