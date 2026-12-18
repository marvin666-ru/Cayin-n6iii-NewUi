package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Track rows on an album, artist, or all-tracks library page. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class LibraryDetailContent extends LinearLayout {
    interface Actions {
        View create(LinearLayout parent, LibraryStore.Song song);
        void bind(View row, LibraryStore.Song song, Runnable play);
        void play(int index);
        void playAll(LinearLayout parent);
        void more();
    }

    LibraryDetailContent(Context context, Palette palette, List<LibraryStore.Song> tracks,
                         int visibleCount, Supplier<FrameLayout> albumCover,
                         Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        ui.addText(this, UiText.tracks(tracks.size()), 12, palette.muted, false, 8, 12);
        if (albumCover != null && !tracks.isEmpty()) {
            addView(albumCover.get(), new LayoutParams(dp(136), dp(136)));
            actions.playAll(this);
        }
        int visible = Math.min(visibleCount, tracks.size());
        for (int i = 0; i < visible; i++) {
            int index = i;
            LibraryStore.Song song = tracks.get(i);
            View row = actions.create(this, song);
            actions.bind(row, song, () -> actions.play(index));
        }
        if (visible < tracks.size()) {
            TextView more = new TextView(context);
            more.setText(UiText.format(R.string.hifi_show_more_2b95a0, tracks.size() - visible));
            more.setTextSize(13);
            more.setTextColor(palette.text);
            more.setTypeface(null, android.graphics.Typeface.BOLD);
            more.setGravity(Gravity.CENTER);
            GradientDrawable background = new GradientDrawable();
            background.setColor(palette.panel);
            background.setCornerRadius(dp(8));
            more.setBackground(background);
            LayoutParams size = new LayoutParams(-1, dp(48));
            size.topMargin = dp(10);
            size.rightMargin = dp(6);
            addView(more, size);
            more.setOnClickListener(v -> actions.more());
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
