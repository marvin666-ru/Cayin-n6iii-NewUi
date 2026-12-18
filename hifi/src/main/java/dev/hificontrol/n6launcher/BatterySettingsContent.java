package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Battery settings card, updated in place when Android reports a new battery state. */
final class BatterySettingsContent extends LinearLayout {
    private final TextView level;
    private final TextView state;
    private final TextView source;
    private final ProgressBar meter;

    BatterySettingsContent(Context context, Palette palette, DeviceStatus.Battery battery) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout charge = ui.group("Заряд");
        level = ui.addText(charge, "", 30, palette.text, true, 10, 9);
        level.setPadding(dp(8), 0, dp(8), 0);
        meter = ui.meter(charge);
        meter.setContentDescription("Уровень заряда");
        LinearLayout power = ui.group("Питание");
        state = ui.row(power, "Состояние", "", LibraryIconView.BATTERY, null);
        source = ui.row(power, "Источник", "", -1, null);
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
