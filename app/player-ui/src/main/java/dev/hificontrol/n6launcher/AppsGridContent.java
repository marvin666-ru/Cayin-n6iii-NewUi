package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Pinned shortcut above a four-column grid; all actions stay with MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class AppsGridContent extends LinearLayout {
    interface ReorderBinder {
        void bind(LinearLayout tile, int index, List<ResolveInfo> apps);
    }

    AppsGridContent(Context context, Palette palette, PackageManager manager,
                    List<ResolveInfo> apps, ResolveInfo pinned, boolean editing,
                    Consumer<ResolveInfo> launch, BiConsumer<ResolveInfo, PackageManager> showActions,
                    ReorderBinder reorder) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        if (pinned != null) {
            section(ui, palette, UiText.get(R.string.hifi_pinned_7dc4c6), 12);
            ResolveInfo target = pinned;
            LinearLayout shortcut = new LinearLayout(context);
            shortcut.setGravity(Gravity.CENTER_VERTICAL);
            shortcut.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable surface = new GradientDrawable();
            surface.setColor(palette.panel);
            surface.setCornerRadius(dp(9));
            shortcut.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x38ffc79f), surface, null));
            shortcut.setFocusable(true);
            addView(shortcut, new LayoutParams(-1, -2));
            ImageView image = new ImageView(context);
            image.setImageDrawable(target.loadIcon(manager));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams imageSize = new LayoutParams(dp(38), dp(38));
            imageSize.rightMargin = dp(12);
            shortcut.addView(image, imageSize);
            TextView title = new TextView(context);
            title.setText(target.loadLabel(manager));
            title.setTextSize(15);
            title.setTextColor(palette.text);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            shortcut.addView(title, new LayoutParams(0, -2, 1));
            LibraryIconView arrow = new LibraryIconView(context, LibraryIconView.CHEVRON_RIGHT, palette.muted);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            shortcut.addView(arrow, new LayoutParams(dp(20), dp(20)));
            shortcut.setOnClickListener(v -> launch.accept(target));
            shortcut.setOnLongClickListener(v -> { showActions.accept(target, manager); return true; });
        }
        section(ui, palette, UiText.get(R.string.hifi_all_apps_62335c), pinned == null ? 12 : 22);
        if (editing) ui.addText(this, UiText.get(R.string.hifi_touch_and_drag_an_icon_ba6e91),
                12, palette.muted, false, 0, 8);
        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(4);
        addView(grid, new LayoutParams(-1, -2));
        for (int i = 0; i < apps.size(); i++) {
            ResolveInfo app = apps.get(i);
            LinearLayout tile = new LinearLayout(context);
            tile.setOrientation(VERTICAL);
            tile.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(3), dp(10), dp(3), dp(4));
            tile.setBackground(editing ? PlaybackDeck.selectedKey(palette, dp(8))
                    : PlaybackDeck.flatKey(palette, dp(8)));
            tile.setFocusable(true);
            GridLayout.LayoutParams cell = new GridLayout.LayoutParams(
                    GridLayout.spec(i / 4), GridLayout.spec(i % 4, 1f));
            cell.width = 0;
            cell.height = dp(94);
            cell.setMargins(dp(2), dp(2), dp(2), dp(2));
            grid.addView(tile, cell);
            ImageView icon = new ImageView(context);
            icon.setImageDrawable(app.loadIcon(manager));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.addView(icon, new LayoutParams(dp(42), dp(42)));
            TextView name = ui.addText(tile, app.loadLabel(manager).toString(),
                    11, palette.text, false, 6, 0);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams nameSize = (LayoutParams) name.getLayoutParams();
            nameSize.width = -1;
            name.setLayoutParams(nameSize);
            if (editing) reorder.bind(tile, i, apps);
            else {
                tile.setOnClickListener(v -> launch.accept(app));
                tile.setOnLongClickListener(v -> { showActions.accept(app, manager); return true; });
            }
        }
        if (apps.isEmpty()) ui.addText(this,
                UiText.get(R.string.hifi_the_list_is_empty_choose_apps_from_the_menu_a3863f),
                13, palette.muted, false, 14, 0);
    }

    private void section(SettingsUi ui, Palette palette, String title, int top) {
        TextView heading = ui.addText(this, title, 11, palette.muted, true, top, 8);
        heading.setPadding(dp(5), 0, 0, 0);
        heading.setLetterSpacing(.06f);
        heading.setAccessibilityHeading(true);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
