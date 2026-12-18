package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Battery settings card, updated in place when Android reports a new battery state. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class BatterySettingsContent extends LinearLayout {
    private final TextView level;
    private final TextView state;
    private final TextView source;
    private final ProgressBar meter;

    BatterySettingsContent(Context context, Palette palette, DeviceStatus.Battery battery) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout charge = ui.group(UiText.get(R.string.hifi_charge_1b4734));
        level = ui.addText(charge, "", 30, palette.text, true, 10, 9);
        level.setPadding(dp(8), 0, dp(8), 0);
        meter = ui.meter(charge);
        meter.setContentDescription(UiText.get(R.string.hifi_battery_level_569598));
        LinearLayout power = ui.group(UiText.get(R.string.hifi_power_9418b4));
        state = ui.row(power, UiText.get(R.string.hifi_status_ca285d), "", LibraryIconView.BATTERY, null);
        source = ui.row(power, UiText.get(R.string.hifi_source_56e469), "", -1, null);
        update(battery);
    }

    void update(DeviceStatus.Battery battery) {
        setTextIfChanged(level, battery.level());
        setTextIfChanged(state, battery.status());
        setTextIfChanged(source, battery.source());
        meter.setProgress(Math.max(0, battery.percent));
    }

    private void setTextIfChanged(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
