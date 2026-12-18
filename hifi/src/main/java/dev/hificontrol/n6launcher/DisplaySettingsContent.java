package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** Display brightness and lock-screen controls used by the settings screen. */
final class DisplaySettingsContent extends LinearLayout {
    DisplaySettingsContent(Context context, Palette palette, int brightnessValue,
                           boolean showMusicLock, boolean musicLockEnabled,
                           Consumer<Integer> setBrightness, Runnable openSystemDisplay,
                           Consumer<Boolean> setMusicLock) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout panel = ui.group("Дисплей");
        int current = Math.max(1, Math.min(255, brightnessValue));
        TextView value = ui.row(panel, "Яркость", percent(current), LibraryIconView.BRIGHTNESS, null);
        SeekBar brightness = new SeekBar(context);
        brightness.setMax(254);
        brightness.setProgress(current - 1);
        brightness.setContentDescription("Яркость экрана");
        ColorStateList accent = ColorStateList.valueOf(palette.accent);
        brightness.setProgressTintList(accent);
        brightness.setThumbTintList(accent);
        brightness.setProgressBackgroundTintList(ColorStateList.valueOf(palette.line));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    String label = percent(progress + 1);
                    if (!label.contentEquals(value.getText())) value.setText(label);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                setBrightness.accept(bar.getProgress() + 1);
            }
        });
        panel.addView(brightness, new LinearLayout.LayoutParams(-1, dp(36)));
        ui.row(panel, "Настройки экрана", "Размер шрифта", -1, openSystemDisplay);
        if (showMusicLock) {
            ui.toggle(panel, "Музыка на экране блокировки", LibraryIconView.TRACK,
                    musicLockEnabled, setMusicLock);
        }
    }

    private static String percent(int value) {
        return Math.round(value * 100f / 255) + "%";
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
