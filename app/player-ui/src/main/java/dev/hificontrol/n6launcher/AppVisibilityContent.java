package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** App visibility choices for the launcher app grid. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class AppVisibilityContent extends LinearLayout {
    AppVisibilityContent(Context context, Palette palette, List<ResolveInfo> apps,
                         PackageManager manager, Predicate<ResolveInfo> isVisible,
                         BiConsumer<ResolveInfo, Boolean> setVisible,
                         Runnable openAndroidApps) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        ui.deviceRow(this, UiText.get(R.string.hifi_android_settings_apps_15a4d9),
                UiText.get(R.string.hifi_permissions_and_installed_app_management_647545), null, null,
                openAndroidApps, true);
        ui.addText(this, UiText.get(R.string.hifi_show_in_list_13f75d), 15, palette.text, true, 18, 10);
        for (ResolveInfo app : apps) {
            if (app.activityInfo.packageName.equals(context.getPackageName())) continue;
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(12), dp(8), dp(12), dp(8));
            GradientDrawable background = new GradientDrawable();
            background.setColor(palette.panel);
            background.setCornerRadius(dp(8));
            item.setBackground(background);
            LayoutParams size = new LayoutParams(-1, dp(62));
            size.bottomMargin = dp(6);
            addView(item, size);
            ImageView icon = new ImageView(context);
            icon.setImageDrawable(app.loadIcon(manager));
            item.addView(icon, new LayoutParams(dp(22), dp(22)));
            TextView label = new TextView(context);
            label.setText(app.loadLabel(manager));
            label.setTextSize(14);
            label.setTextColor(palette.text);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams nameSize = new LayoutParams(0, -2, 1);
            nameSize.leftMargin = dp(12);
            item.addView(label, nameSize);
            Switch visible = new Switch(context);
            visible.setChecked(isVisible.test(app));
            int[][] states = {{android.R.attr.state_checked}, {}};
            visible.setThumbTintList(new ColorStateList(states,
                    new int[]{palette.accent, palette.muted}));
            visible.setTrackTintList(new ColorStateList(states,
                    new int[]{(palette.accent & 0x00ffffff) | 0x66000000, palette.line}));
            item.addView(visible);
            visible.setOnCheckedChangeListener((button, checked) -> setVisible.accept(app, checked));
            item.setOnClickListener(v -> visible.setChecked(!visible.isChecked()));
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
