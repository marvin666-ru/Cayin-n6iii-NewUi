package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Current wheel-light mode and color controls; hardware operations stay in MainActivity. */
final class WheelLightContent extends LinearLayout {
    final TextView modeView;

    WheelLightContent(Context context, Palette palette, String modeLabel,
                      boolean fixed, String colorLabel, boolean automatic,
                      Runnable chooseMode, Runnable chooseColor) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout styles = ui.group("Индикатор");
        modeView = ui.row(styles, "Режим", modeLabel, LibraryIconView.WHEEL_LIGHT, chooseMode);
        if (fixed) ui.row(styles, "Цвет", colorLabel, -1, chooseColor);
        if (automatic) ui.addText(this,
                "Цвет зависит от частоты дискретизации. При зарядке работает штатная индикация.",
                13, palette.muted, false, 12, 0);
    }
}
