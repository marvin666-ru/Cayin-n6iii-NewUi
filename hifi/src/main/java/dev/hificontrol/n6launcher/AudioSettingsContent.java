package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** Audio-tract controls. Root and system-setting writes are supplied by MainActivity. */
final class AudioSettingsContent extends LinearLayout {
    static final class State {
        String dac, gain, dsd, dlnaVolume, knob, wheel, mqa, peq;
        int balance, maximum;
        boolean showWheel;
    }

    interface Actions {
        void selectDac();
        void selectGain();
        void selectDsd();
        void setBalance(int value);
        void setMaximum(int value);
        void selectDlnaVolume();
        void selectKnob();
        void openWheelLight();
        void selectMqa();
        void openPeq();
    }

    final TextView volumeValue, wheelValue;
    final SeekBar volume;

    AudioSettingsContent(Context context, Palette palette, State state, Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout converter = ui.group("ЦАП и усиление");
        ui.row(converter, "Режим ЦАП", state.dac, -1, actions::selectDac);
        ui.row(converter, "Gain", state.gain, -1, actions::selectGain);
        ui.row(converter, "Фильтр DSD", state.dsd, -1, actions::selectDsd);

        LinearLayout volumePanel = ui.group("Громкость");
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        volumeValue = ui.row(volumePanel, "Громкость мультимедиа", "", -1, null);
        volume = slider(context, palette, "Громкость мультимедиа",
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC), value -> {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                    setText(volumeValue, value + " / " + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                }, null);
        volumePanel.addView(volume, new LayoutParams(-1, dp(36)));
        setText(volumeValue, volume.getProgress() + " / " + volume.getMax());
        ui.row(volumePanel, "Начальная громкость DLNA", state.dlnaVolume, LibraryIconView.VOLUME,
                actions::selectDlnaVolume);

        TextView balanceTitle = ui.row(volumePanel, "Баланс каналов", Integer.toString(state.balance), -1, null);
        SeekBar balance = slider(context, palette, "Баланс каналов", 40, state.balance + 20,
                value -> balanceTitle.setText(Integer.toString(value - 20)),
                value -> actions.setBalance(value - 20));
        volumePanel.addView(balance, new LayoutParams(-1, dp(36)));

        TextView maximumTitle = ui.row(volumePanel, "Максимальная громкость",
                Integer.toString(state.maximum), -1, null);
        SeekBar maximum = slider(context, palette, "Максимальная громкость", 100, state.maximum,
                value -> maximumTitle.setText(Integer.toString(value)), actions::setMaximum);
        volumePanel.addView(maximum, new LayoutParams(-1, dp(36)));
        ui.row(volumePanel, "Направление ручки", state.knob, -1, actions::selectKnob);
        wheelValue = state.showWheel ? ui.row(volumePanel, "Подсветка колеса", state.wheel,
                LibraryIconView.WHEEL_LIGHT, actions::openWheelLight) : null;

        LinearLayout processing = ui.group("Обработка");
        ui.row(processing, "Декодер MQA", state.mqa, -1, actions::selectMqa);
        ui.row(processing, "Эквалайзер", state.peq, -1, actions::openPeq);
    }

    private SeekBar slider(Context context, Palette palette, String label, int max, int progress,
                           Consumer<Integer> onProgress, Consumer<Integer> onStop) {
        SeekBar bar = new SeekBar(context);
        bar.setMax(max);
        bar.setProgress(progress);
        bar.setContentDescription(label);
        ColorStateList accent = ColorStateList.valueOf(palette.accent);
        bar.setProgressTintList(accent);
        bar.setThumbTintList(accent);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.line));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int value, boolean fromUser) {
                if (fromUser) onProgress.accept(value);
            }
            @Override public void onStartTrackingTouch(SeekBar view) { }
            @Override public void onStopTrackingTouch(SeekBar view) {
                if (onStop != null) onStop.accept(view.getProgress());
            }
        });
        return bar;
    }

    private void setText(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
