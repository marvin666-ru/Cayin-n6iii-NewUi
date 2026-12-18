package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Source selector for the shell mini-player. Session discovery stays in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PlaybackSourcesContent extends LinearLayout {
    private final Palette palette;
    private final SettingsUi ui;
    private final String localPackage;
    private final Consumer<String> chooseSource;
    private String selected;

    PlaybackSourcesContent(Context context, Palette palette, String selected,
                           String localPackage, Consumer<String> chooseSource) {
        super(context);
        this.palette = palette;
        this.selected = selected;
        this.localPackage = localPackage;
        this.chooseSource = chooseSource;
        setOrientation(VERTICAL);
        ui = new SettingsUi(context, palette, this);
        addBaseChoices();
    }

    void showApps(List<ResolveInfo> apps, Map<String, String> rows, PackageManager pm,
                  Consumer<ResolveInfo> launchApp) {
        removeAllViews();
        addBaseChoices();
        if (rows.isEmpty()) {
            ui.addText(this,
                    UiText.get(R.string.hifi_no_music_apps_found_start_playback_in_your_music_app_then_return_64f5fc),
                    14, palette.muted, false, 0, 14);
            return;
        }
        for (ResolveInfo app : apps) {
            String status = rows.get(app.activityInfo.packageName);
            if (status == null) continue;
            String label = app.loadLabel(pm).toString();
            ui.deviceRow(this, label, status, app.loadIcon(pm),
                    sourceChoice(app.activityInfo.packageName, label),
                    () -> launchApp.accept(app), true);
        }
    }

    private void addBaseChoices() {
        ui.addText(this, UiText.get(R.string.hifi_mini_player_source_3aaadd), 14, palette.text, true, 20, 10);
        ui.deviceRow(this, UiText.get(R.string.hifi_automatic_353cf5), UiText.get(R.string.hifi_follow_playback_075ccd), null,
                sourceChoice("", UiText.get(R.string.hifi_automatic_353cf5)), () -> choose(""), true);
        ui.deviceRow(this, UiText.get(R.string.hifi_built_in_player_5a1467), UiText.get(R.string.hifi_hi_fi_control_library_845a8c), null,
                sourceChoice(localPackage, UiText.get(R.string.hifi_built_in_player_5a1467)), () -> choose(localPackage), true);
    }

    private RadioButton sourceChoice(String packageName, String label) {
        RadioButton choice = new RadioButton(getContext());
        choice.setContentDescription(UiText.get(R.string.hifi_mini_player_source_08f2c1) + label);
        choice.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{palette.accent, palette.muted}));
        int size = dp(48);
        choice.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        choice.setTag(packageName);
        choice.setChecked(packageName.equals(selected));
        choice.setOnClickListener(v -> choose(packageName));
        return choice;
    }

    private void choose(String packageName) {
        if (packageName.equals(selected)) return;
        selected = packageName;
        chooseSource.accept(packageName);
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            if (!(row instanceof LinearLayout)) continue;
            LinearLayout line = (LinearLayout) row;
            for (int j = 0; j < line.getChildCount(); j++) {
                View child = line.getChildAt(j);
                if (child instanceof RadioButton) {
                    RadioButton radio = (RadioButton) child;
                    radio.setChecked(packageName.equals(radio.getTag()));
                }
            }
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
