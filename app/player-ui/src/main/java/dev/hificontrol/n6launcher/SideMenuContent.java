package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Fixed drawer header and grouped quick actions. Navigation stays with MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class SideMenuContent extends LinearLayout {
    private final Palette palette;
    private final LinearLayout body;

    SideMenuContent(Context context, Palette palette, Runnable settings, Runnable close) {
        super(context);
        this.palette = palette;
        setOrientation(VERTICAL);
        setBackgroundColor(0xff141418);
        setClickable(true);
        setAccessibilityPaneTitle(UiText.get(R.string.hifi_menu_122f71));
        setPadding(dp(14), dp(8), dp(14), 0);

        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        addView(toolbar, new LayoutParams(-1, dp(54)));
        TextView title = label(UiText.get(R.string.hifi_menu_122f71), 22, palette.text, true);
        title.setPadding(dp(6), 0, 0, 0);
        title.setAccessibilityHeading(true);
        toolbar.addView(title, new LayoutParams(0, -2, 1));
        headerButton(toolbar, LibraryIconView.SETTINGS, UiText.get(R.string.hifi_settings_985b5e), settings);
        headerButton(toolbar, LibraryIconView.CLOSE, UiText.get(R.string.hifi_close_menu_980d22), close);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LayoutParams(-1, 0, 1));
        body = new LinearLayout(context);
        body.setOrientation(VERTICAL);
        body.setPadding(0, 0, 0, dp(16));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
    }

    LinearLayout section(String name) {
        TextView heading = label(name, 11, palette.muted, true);
        heading.setLetterSpacing(.08f);
        heading.setAccessibilityHeading(true);
        LayoutParams caption = new LayoutParams(-1, -2);
        caption.setMargins(dp(6), dp(body.getChildCount() == 0 ? 8 : 22), dp(6), dp(7));
        body.addView(heading, caption);
        LinearLayout section = new LinearLayout(getContext());
        section.setOrientation(VERTICAL);
        body.addView(section, new LayoutParams(-1, -2));
        return section;
    }

    TextView item(LinearLayout section, String name, String value, int kind,
                  boolean highlighted, Runnable action) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(7), dp(8), dp(6), dp(8));
        row.setMinimumHeight(dp(52));
        row.setBackground(highlighted ? PlaybackDeck.selectedKey(palette, dp(6))
                : PlaybackDeck.flatKey(palette, dp(6)));
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        section.addView(row, new LayoutParams(-1, -2));
        LibraryIconView icon = new LibraryIconView(getContext(), kind, Palette.ICON, true);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconSize = new LayoutParams(dp(22), dp(22));
        iconSize.rightMargin = dp(10);
        row.addView(icon, iconSize);
        TextView title = label(name, 15, palette.text, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, new LayoutParams(0, -2, 1));
        TextView current = label(value == null ? "" : value, 12,
                highlighted ? palette.accent : palette.muted, false);
        current.setGravity(Gravity.END);
        current.setMaxWidth(dp(112));
        current.setSingleLine(true);
        current.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams currentSize = new LayoutParams(-2, -2);
        currentSize.leftMargin = dp(8);
        row.addView(current, currentSize);
        LibraryIconView arrow = new LibraryIconView(getContext(), LibraryIconView.CHEVRON_RIGHT, palette.muted);
        arrow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams arrowSize = new LayoutParams(dp(16), dp(16));
        arrowSize.leftMargin = dp(4);
        row.addView(arrow, arrowSize);
        View divider = new View(getContext());
        divider.setBackgroundColor(0xff29292d);
        section.addView(divider, new LayoutParams(-1, Math.max(1, dp(.5f))));
        return current;
    }

    private void headerButton(LinearLayout row, int kind, String description, Runnable action) {
        FrameLayout button = new FrameLayout(getContext());
        LibraryIconView icon = new LibraryIconView(getContext(), kind, Palette.ICON, true);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        button.setContentDescription(description);
        button.setFocusable(true);
        button.setBackground(PlaybackDeck.flatKey(palette, dp(8)));
        button.setOnClickListener(v -> action.run());
        row.addView(button, new LayoutParams(dp(48), dp(48)));
    }

    private TextView label(String value, int sp, int color, boolean bold) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
