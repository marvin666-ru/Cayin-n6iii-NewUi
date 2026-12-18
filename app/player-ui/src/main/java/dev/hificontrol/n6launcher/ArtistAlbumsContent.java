package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/** Expandable albums on an artist's library page. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class ArtistAlbumsContent extends LinearLayout {
    ArtistAlbumsContent(Context context, Palette palette, List<String> albums,
                        LibraryIndex library, Set<String> expanded,
                        BiFunction<String, LibraryStore.Song, FrameLayout> makeCover,
                        BiConsumer<LinearLayout, List<LibraryStore.Song>> appendTracks) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        ui.addText(this, UiText.get(R.string.hifi_albums_771f50) + albums.size(), 13, palette.muted, false, 8, 12);
        for (String key : albums) {
            List<LibraryStore.Song> tracks = library.albums.get(key);
            if (tracks == null || tracks.isEmpty()) continue;
            LibraryStore.Song first = tracks.get(0);
            LinearLayout section = new LinearLayout(context);
            section.setOrientation(VERTICAL);
            LayoutParams sectionSize = new LayoutParams(-1, -2);
            sectionSize.bottomMargin = dp(9);
            addView(section, sectionSize);
            LinearLayout heading = new LinearLayout(context);
            heading.setOrientation(HORIZONTAL);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            heading.setPadding(dp(9), dp(8), dp(14), dp(8));
            LayerDrawable divider = new LayerDrawable(new Drawable[]{new ColorDrawable(palette.line)});
            divider.setLayerHeight(0, dp(1));
            divider.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
            heading.setBackground(divider);
            section.addView(heading, new LayoutParams(-1, -2));
            heading.addView(makeCover.apply(key, first), new LayoutParams(dp(54), dp(54)));
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(VERTICAL);
            labels.setPadding(dp(12), 0, dp(8), 0);
            heading.addView(labels, new LayoutParams(0, -2, 1));
            ui.addText(labels, first.album, 15, palette.text, true, 0, 3).setMaxLines(2);
            ui.addText(labels, UiText.tracks(tracks.size()), 12, palette.muted, false, 0, 0);
            View arrow = new LibraryIconView(context, LibraryIconView.CHEVRON_DOWN, Palette.ICON);
            heading.addView(arrow, new LayoutParams(dp(20), dp(20)));
            LinearLayout trackList = new LinearLayout(context);
            trackList.setOrientation(VERTICAL);
            trackList.setPadding(dp(10), dp(10), 0, 0);
            section.addView(trackList, new LayoutParams(-1, -2));
            trackList.setVisibility(View.GONE);
            Runnable expand = () -> {
                trackList.setVisibility(View.VISIBLE);
                arrow.setRotation(180);
                heading.setContentDescription(UiText.get(R.string.hifi_collapse_album_8ded5c) + first.album);
                if (trackList.getChildCount() == 0) appendTracks.accept(trackList, tracks);
            };
            heading.setContentDescription(UiText.get(R.string.hifi_expand_album_82a62a) + first.album);
            if (expanded.contains(key)) expand.run();
            heading.setOnClickListener(v -> {
                if (trackList.getVisibility() == View.VISIBLE) {
                    trackList.setVisibility(View.GONE);
                    arrow.setRotation(0);
                    heading.setContentDescription(UiText.get(R.string.hifi_expand_album_82a62a) + first.album);
                    expanded.remove(key);
                } else {
                    expanded.add(key);
                    expand.run();
                }
            });
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
