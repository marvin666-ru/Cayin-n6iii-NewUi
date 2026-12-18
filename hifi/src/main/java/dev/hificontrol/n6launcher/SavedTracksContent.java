package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Visible rows of a favorites or playlist page. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class SavedTracksContent extends LinearLayout {
    interface Rows {
        View create(LinearLayout parent, LibraryStore.Song song);
        void bind(View row, LibraryStore.Song song, Runnable play);
        void reorder(LinearLayout row, int index);
        void play(int index);
        void more();
    }

    SavedTracksContent(Context context, Palette palette, List<SavedMusicStore.Track> tracks,
                       LibraryIndex library, int visible, boolean editing, Rows rows) {
        super(context);
        setOrientation(VERTICAL);
        int end = Math.min(visible, tracks.size());
        for (int i = 0; i < end; i++) {
            int index = i;
            SavedMusicStore.Track track = tracks.get(i);
            LibraryStore.Song song = library.trackByUri.get(track.uri);
            if (song == null) {
                Uri uri = Uri.parse(track.uri);
                String title = LibraryStore.titleOrFallback(uri, track.title);
                song = new LibraryStore.Song(uri, title, "", "", title, 0, 0);
            }
            View item = rows.create(this, song);
            if (editing) rows.reorder((LinearLayout) item, index);
            else rows.bind(item, song, () -> rows.play(index));
        }
        if (end < tracks.size()) {
            TextView more = new TextView(context);
            more.setText(UiText.get(R.string.hifi_show_more_c6826c));
            more.setTextSize(13);
            more.setTextColor(palette.text);
            more.setTypeface(null, android.graphics.Typeface.BOLD);
            more.setGravity(Gravity.CENTER);
            GradientDrawable background = new GradientDrawable();
            background.setColor(palette.panel);
            background.setCornerRadius(dp(8));
            more.setBackground(background);
            LayoutParams size = new LayoutParams(-1, dp(48));
            size.topMargin = dp(4);
            size.rightMargin = dp(6);
            addView(more, size);
            more.setOnClickListener(v -> rows.more());
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
