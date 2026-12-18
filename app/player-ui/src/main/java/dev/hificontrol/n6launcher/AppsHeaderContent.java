package dev.hificontrol.n6launcher;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Fixed header for the launcher app grid. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class AppsHeaderContent extends LinearLayout {
    AppsHeaderContent(Context context, Palette palette, boolean editing,
                      Runnable back, Runnable options) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(20), 0, dp(20), 0);
        FrameLayout backButton = new FrameLayout(context);
        LibraryIconView backIcon = new LibraryIconView(context, LibraryIconView.CHEVRON_LEFT, Palette.ICON);
        backIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        backButton.addView(backIcon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        addButton(palette, backButton, UiText.get(R.string.hifi_back_1a9fb1), back);
        TextView title = new TextView(context);
        title.setText(UiText.get(R.string.hifi_apps_39c4b4));
        title.setTextSize(20);
        title.setTextColor(palette.text);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        addView(title, new LayoutParams(0, -2, 1));
        FrameLayout optionButton = new FrameLayout(context);
        int kind = editing ? LibraryIconView.CLOSE : LibraryIconView.OPTIONS;
        LibraryIconView icon = new LibraryIconView(context, kind, Palette.ICON);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        optionButton.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        addButton(palette, optionButton,
                editing ? UiText.get(R.string.hifi_done_ef05d5) : UiText.get(R.string.hifi_app_actions_b740d9), options);
    }

    private void addButton(Palette palette, View button, String label, Runnable action) {
        button.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        addView(button, new LayoutParams(dp(48), dp(48)));
        button.setContentDescription(label);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
