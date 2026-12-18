package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** Display brightness and lock-screen controls used by the settings screen. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class DisplaySettingsContent extends LinearLayout {
    DisplaySettingsContent(Context context, Palette palette, int brightnessValue,
                           boolean showMusicLock, boolean musicLockEnabled,
                           Consumer<Integer> setBrightness, Runnable openSystemDisplay,
                           Consumer<Boolean> setMusicLock) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout panel = ui.group(UiText.get(R.string.hifi_display_097fa0));
        int current = Math.max(1, Math.min(255, brightnessValue));
        TextView value = ui.row(panel, UiText.get(R.string.hifi_brightness_94b041), percent(current), LibraryIconView.BRIGHTNESS, null);
        SeekBar brightness = new SeekBar(context);
        brightness.setMax(254);
        brightness.setProgress(current - 1);
        brightness.setContentDescription(UiText.get(R.string.hifi_screen_brightness_b95fd0));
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
        ui.row(panel, UiText.get(R.string.hifi_display_settings_94f991), UiText.get(R.string.hifi_font_size_9f9d63), -1, openSystemDisplay);
        if (showMusicLock) {
            ui.toggle(panel, UiText.get(R.string.hifi_music_on_lock_screen_179650), LibraryIconView.TRACK,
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
