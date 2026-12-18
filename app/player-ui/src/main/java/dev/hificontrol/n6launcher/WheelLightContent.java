package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Current wheel-light mode and color controls; hardware operations stay in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class WheelLightContent extends LinearLayout {
    final TextView modeView;

    WheelLightContent(Context context, Palette palette, String modeLabel,
                      boolean fixed, String colorLabel, boolean automatic,
                      Runnable chooseMode, Runnable chooseColor) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout styles = ui.group(UiText.get(R.string.hifi_indicator_284bb3));
        modeView = ui.row(styles, UiText.get(R.string.hifi_mode_3f53fb), modeLabel, LibraryIconView.WHEEL_LIGHT, chooseMode);
        if (fixed) ui.row(styles, UiText.get(R.string.hifi_color_92ab62), colorLabel, -1, chooseColor);
        if (automatic) ui.addText(this,
                UiText.get(R.string.hifi_the_color_follows_sample_rate_stock_charging_indication_takes_pri_0e57eb),
                13, palette.muted, false, 12, 0);
    }
}
