package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.Consumer;

/** Shared cards and controls for the device settings pages. */
final class SettingsUi {
    private final Context context;
    private final Palette palette;
    private final LinearLayout content;

    SettingsUi(Context context, Palette palette, LinearLayout content) {
        this.context = context;
        this.palette = palette;
        this.content = content;
    }

    LinearLayout group(String title) {
        TextView heading = addText(content, title.toUpperCase(java.util.Locale.getDefault()), 11, palette.muted, true, 16, 8);
        heading.setPadding(dp(9), 0, 0, 0);
        heading.setAccessibilityHeading(true);
        heading.setLetterSpacing(.06f);
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(9), 0, dp(9), 0);
        GradientDrawable surface = rounded(palette.panel, 12);
        surface.setStroke(Math.max(1, dp(.5f)), palette.line);
        panel.setBackground(surface);
        content.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        return panel;
    }

    TextView row(LinearLayout group, String title, String value, int icon, Runnable open) {
        LinearLayout line = line(group, title, icon);
        TextView current = text(value == null ? "" : value, 13, palette.muted, false);
        current.setGravity(Gravity.END);
        current.setMaxWidth(Math.min(dp(156), context.getResources().getDisplayMetrics().widthPixels / 3));
        current.setMaxLines(2);
        current.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
        size.leftMargin = dp(9);
        line.addView(current, size);
        if (open != null) {
            LinearLayout.LayoutParams arrow = iconSize();
            arrow.leftMargin = dp(5);
            line.addView(icon(LibraryIconView.CHEVRON_RIGHT), arrow);
            line.setBackground(PlaybackDeck.flatKey(palette, dp(7)));
            line.setFocusable(true);
            line.setOnClickListener(v -> open.run());
        }
        return current;
    }

    void toggle(LinearLayout group, String title, int icon, boolean checked,
                Consumer<Boolean> change) {
        LinearLayout line = line(group, title, icon);
        Switch toggle = new Switch(context);
        toggle.setContentDescription(title);
        toggle.setChecked(checked);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states,
                new int[]{palette.accent, palette.muted}));
        toggle.setTrackTintList(new ColorStateList(states,
                new int[]{(palette.accent & 0x00ffffff) | 0x66000000, palette.line}));
        line.addView(toggle);
        toggle.setOnCheckedChangeListener((button, enabled) -> change.accept(enabled));
        line.setOnClickListener(view -> toggle.setChecked(!toggle.isChecked()));
    }

    void deviceRow(LinearLayout parent, String title, String detail, Drawable image,
                   View trailing, Runnable onClick, boolean settingsPage) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(11), dp(13), dp(11));
        LayerDrawable line = new LayerDrawable(new Drawable[]{new ColorDrawable(palette.line)});
        line.setLayerHeight(0, dp(1));
        line.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
        row.setBackground(line);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        parent.addView(row, params);
        if (image != null) {
            ImageView icon = new ImageView(context);
            icon.setImageDrawable(image);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = settingsPage ? iconSize()
                    : new LinearLayout.LayoutParams(dp(36), dp(36));
            iconParams.rightMargin = dp(12);
            row.addView(icon, iconParams);
        }
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        addText(labels, title, settingsPage ? 15 : 14, palette.text, true, 0, 2);
        addText(labels, detail, settingsPage ? 12 : 11, palette.muted, false, 0, 0);
        if (trailing != null) {
            row.addView(trailing);
        } else if (settingsPage) {
            LinearLayout.LayoutParams arrow = iconSize();
            arrow.leftMargin = dp(8);
            row.addView(icon(LibraryIconView.CHEVRON_RIGHT), arrow);
        } else {
            TextView arrow = text("›", 19, Palette.ICON, false);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(-2, -2);
            arrowParams.leftMargin = dp(8);
            row.addView(arrow, arrowParams);
        }
        row.setOnClickListener(v -> onClick.run());
    }

    ProgressBar meter(LinearLayout panel) {
        ProgressBar meter = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        meter.setMax(100);
        meter.setProgressTintList(ColorStateList.valueOf(palette.accent));
        meter.setProgressBackgroundTintList(ColorStateList.valueOf(palette.line));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, dp(7));
        spacing.setMargins(dp(8), 0, dp(8), dp(10));
        panel.addView(meter, spacing);
        return meter;
    }

    LinearLayout devicePanel() {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(13), dp(12), dp(13), dp(8));
        panel.setBackground(rounded(palette.panel, 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        content.addView(panel, params);
        return panel;
    }

    TextView devicePanelTitle(LinearLayout panel, String title) {
        return addText(panel, title, 15, palette.text, true, 0, 4);
    }

    TextView addText(LinearLayout parent, String value, int sp, int color,
                     boolean bold, int topDp, int bottomDp) {
        TextView label = text(value, sp, color, bold);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.topMargin = dp(topDp);
        params.bottomMargin = dp(bottomDp);
        parent.addView(label, params);
        return label;
    }

    private LinearLayout line(LinearLayout group, String title, int icon) {
        if (group.getChildCount() != 0) {
            View separator = new View(context);
            separator.setBackgroundColor(palette.line);
            group.addView(separator, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(52));
        line.setPadding(dp(4), dp(6), dp(4), dp(6));
        group.addView(line, new LinearLayout.LayoutParams(-1, -2));
        if (icon >= 0) {
            LinearLayout.LayoutParams size = iconSize();
            size.rightMargin = dp(9);
            line.addView(icon(icon), size);
        }
        TextView name = text(title, 15, palette.text, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        return line;
    }

    private LibraryIconView icon(int kind) {
        LibraryIconView icon = new LibraryIconView(context, kind, Palette.ICON, true);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private LinearLayout.LayoutParams iconSize() {
        return new LinearLayout.LayoutParams(dp(22), dp(22));
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView label = new TextView(context);
        label.setText(value);
        label.setTextSize(sp);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private int dp(float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }
}
