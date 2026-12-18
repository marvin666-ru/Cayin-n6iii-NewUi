package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/** Playlist index and reusable playlist rows for scoped search. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PlaylistListContent extends LinearLayout {
    PlaylistListContent(Context context, Palette palette,
                        List<SavedMusicStore.Playlist> playlists,
                        Runnable create, Consumer<SavedMusicStore.Playlist> open) {
        super(context);
        setOrientation(VERTICAL);
        TextView button = new TextView(context);
        button.setText(UiText.get(R.string.hifi_create_playlist_3315af));
        button.setTextSize(13);
        button.setTextColor(palette.background);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(palette.accent);
        background.setCornerRadius(dp(context, 23));
        button.setBackground(background);
        LayoutParams buttonSize = new LayoutParams(-1, dp(context, 48));
        buttonSize.topMargin = dp(context, 6);
        buttonSize.rightMargin = dp(context, 6);
        addView(button, buttonSize);
        button.setOnClickListener(v -> create.run());
        for (SavedMusicStore.Playlist item : playlists)
            addRow(this, palette, item, () -> open.accept(item));
        if (playlists.isEmpty()) new SettingsUi(context, palette, this)
                .addText(this, UiText.get(R.string.hifi_no_playlists_yet_4ab31c), 13, palette.muted, false, 14, 0);
    }

    static void addRow(LinearLayout parent, Palette palette,
                       SavedMusicStore.Playlist playlist, Runnable open) {
        Context context = parent.getContext();
        SettingsUi ui = new SettingsUi(context, palette, parent);
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 7));
        LayerDrawable divider = new LayerDrawable(new Drawable[]{new ColorDrawable(palette.line)});
        divider.setLayerHeight(0, dp(context, 1));
        divider.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
        item.setBackground(divider);
        LayoutParams spacing = new LayoutParams(-1, -2);
        spacing.bottomMargin = dp(context, 6);
        parent.addView(item, spacing);
        FrameLayout thumbnail = new FrameLayout(context);
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(palette.background);
        surface.setCornerRadius(dp(context, 8));
        thumbnail.setBackground(surface);
        item.addView(thumbnail, new LayoutParams(dp(context, 54), dp(context, 54)));
        thumbnail.addView(new LibraryIconView(context, LibraryIconView.PLAYLIST, Palette.ICON),
                new FrameLayout.LayoutParams(dp(context, 28), dp(context, 28), Gravity.CENTER));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        labels.setPadding(dp(context, 11), 0, dp(context, 8), 0);
        item.addView(labels, new LayoutParams(0, -2, 1));
        TextView name = ui.addText(labels, playlist.name, 14, palette.text, true, 0, 3);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        ui.addText(labels, UiText.tracks(playlist.trackCount), 12, palette.muted, false, 0, 0);
        item.addView(new LibraryIconView(context, LibraryIconView.CHEVRON_RIGHT, Palette.ICON),
                new LayoutParams(dp(context, 20), dp(context, 20)));
        item.setOnClickListener(v -> open.run());
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }
}
