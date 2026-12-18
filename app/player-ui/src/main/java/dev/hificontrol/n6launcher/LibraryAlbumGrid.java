package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Album tiles appended to a scrolling library list. */
final class LibraryAlbumGrid {
    private LibraryAlbumGrid() { }

    static void append(LinearLayout parent, List<String> keys, int start, int end,
                       LibraryIndex library, Palette palette,
                       BiFunction<String, LibraryStore.Song, FrameLayout> makeCover,
                       Consumer<String> openAlbum) {
        Context context = parent.getContext();
        SettingsUi ui = new SettingsUi(context, palette, parent);
        int coverDp = Math.max(100, Math.round(
                (context.getResources().getDisplayMetrics().widthPixels /
                        context.getResources().getDisplayMetrics().density - 58) / 2));
        for (int i = start; i < end; i += 2) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            parent.addView(row);
            for (int column = 0; column < 2; column++) {
                int index = i + column;
                if (index >= end) {
                    row.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
                    continue;
                }
                String key = keys.get(index);
                List<LibraryStore.Song> songs = library.albums.get(key);
                String[] parts = key.split("\u001f", 2);
                LinearLayout tile = new LinearLayout(context);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding(dp(context, 5), dp(context, 5), dp(context, 5), dp(context, 10));
                tile.setBackground(PlaybackDeck.flatKey(palette, dp(context, 7)));
                LinearLayout.LayoutParams tileSize = new LinearLayout.LayoutParams(0, -2, 1);
                tileSize.setMargins(dp(context, 2), dp(context, 3), dp(context, 2), dp(context, 3));
                row.addView(tile, tileSize);
                FrameLayout cover = makeCover.apply(key, songs.get(0));
                tile.addView(cover, new LinearLayout.LayoutParams(-1, dp(context, coverDp)));
                TextView title = ui.addText(tile, parts[0], 13, palette.text, true, 7, 0);
                title.setMaxLines(2);
                title.setEllipsize(TextUtils.TruncateAt.END);
                TextView detail = ui.addText(tile,
                        parts.length > 1 && !parts[1].isEmpty() ? parts[1] : UiText.tracks(songs.size()),
                        11, palette.muted, false, 3, 0);
                detail.setMaxLines(1);
                detail.setEllipsize(TextUtils.TruncateAt.END);
                tile.setOnClickListener(v -> openAlbum.accept(key));
            }
        }
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }
}
