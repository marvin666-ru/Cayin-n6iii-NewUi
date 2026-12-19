package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Collection header and album/artist/track tabs. */
final class CollectionChrome {
    private CollectionChrome() { }

    record Header(LinearLayout view, FrameLayout menuButton) { }

    static Header header(Context context, Palette palette, Runnable openMenu, Runnable openLibrary) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        FrameLayout menuButton = addHeaderButton(header, palette, LibraryIconView.MENU,
                UiText.get(R.string.hifi_menu_122f71), openMenu);
        TextView title = new TextView(context);
        title.setText(UiText.get(R.string.hifi_collection_287491));
        title.setTextSize(21);
        title.setTextColor(palette.text);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        addHeaderButton(header, palette, LibraryIconView.LIBRARY, UiText.get(R.string.hifi_library_0a20dd), openLibrary);
        return new Header(header, menuButton);
    }

    static LinearLayout tabs(Context context, Palette palette, int currentMode,
                             IntConsumer selectMode) {
        LinearLayout tabs = new LinearLayout(context);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(context, 3), dp(context, 3), dp(context, 3), dp(context, 3));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff18181c);
        background.setCornerRadius(dp(context, 13));
        tabs.setBackground(background);
        int[] modes = {1, 2, 0};
        String[] labels = {UiText.get(R.string.hifi_albums_90c141), UiText.get(R.string.hifi_artists_edcf9d), UiText.get(R.string.hifi_tracks_042185)};
        for (int i = 0; i < modes.length; i++) {
            int mode = modes[i];
            boolean selected = currentMode == mode;
            TextView tab = new TextView(context);
            tab.setText(labels[i]);
            tab.setTextSize(13);
            tab.setTextColor(selected ? palette.accent : palette.text);
            tab.setTypeface(null, android.graphics.Typeface.BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setSelected(selected);
            if (selected) tab.setBackground(PlaybackDeck.selectedKey(palette, dp(context, 11)));
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -1, 1);
            cell.setMargins(dp(context, 1), 0, dp(context, 1), 0);
            tabs.addView(tab, cell);
            tab.setOnClickListener(v -> {
                if (currentMode != mode) selectMode.accept(mode);
            });
        }
        return tabs;
    }

    private static FrameLayout addHeaderButton(LinearLayout header, Palette palette, int kind,
                                               String label, Runnable action) {
        Context context = header.getContext();
        FrameLayout button = new FrameLayout(context);
        LibraryIconView icon = new LibraryIconView(context, kind, Palette.ICON);
        icon.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(icon, new FrameLayout.LayoutParams(dp(context, 24), dp(context, 24), Gravity.CENTER));
        button.setBackground(PlaybackDeck.flatKey(palette, dp(context, 10)));
        header.addView(button, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        button.setContentDescription(label);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }
}
