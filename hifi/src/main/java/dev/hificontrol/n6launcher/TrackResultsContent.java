package dev.hificontrol.n6launcher;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import java.util.List;

/** Incremental track rows used by library and scoped search. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class TrackResultsContent extends LinearLayout {
    interface Rows {
        View create(LinearLayout parent, LibraryStore.Song song);
        void bind(View row, LibraryStore.Song song, Runnable play);
        void play(List<LibraryStore.Song> songs, int index, int playbackMode);
        void hideKeyboard();
        void artworkChanged();
    }

    private final List<LibraryStore.Song> tracks;
    private final int playbackMode;
    private final Rows rows;
    private int shown;

    TrackResultsContent(Context context, List<LibraryStore.Song> tracks,
                        int playbackMode, Rows rows) {
        super(context);
        setOrientation(VERTICAL);
        this.tracks = tracks;
        this.playbackMode = playbackMode;
        this.rows = rows;
    }

    List<LibraryStore.Song> tracks() { return tracks; }
    int shown() { return shown; }
    boolean hasMore() { return shown < tracks.size(); }

    void append(int count) {
        int end = Math.min(shown + count, tracks.size());
        for (int i = shown; i < end; i++) {
            int index = i;
            LibraryStore.Song song = tracks.get(i);
            View row = rows.create(this, song);
            rows.bind(row, song, () -> {
                rows.hideKeyboard();
                rows.play(tracks, index, playbackMode);
            });
        }
        shown = end;
        post(rows::artworkChanged);
    }
}
