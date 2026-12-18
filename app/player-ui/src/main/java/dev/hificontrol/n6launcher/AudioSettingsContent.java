package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** Audio-tract controls. Root and system-setting writes are supplied by MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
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
        LinearLayout converter = ui.group(UiText.get(R.string.hifi_dac_and_gain_32df18));
        ui.row(converter, UiText.get(R.string.hifi_dac_mode_4c955c), state.dac, -1, actions::selectDac);
        ui.row(converter, "Gain", state.gain, -1, actions::selectGain);
        ui.row(converter, UiText.get(R.string.hifi_dsd_filter_022fb5), state.dsd, -1, actions::selectDsd);

        LinearLayout volumePanel = ui.group(UiText.get(R.string.hifi_volume_77e13b));
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        volumeValue = ui.row(volumePanel, UiText.get(R.string.hifi_media_volume_a642e2), "", -1, null);
        volume = slider(context, palette, UiText.get(R.string.hifi_media_volume_a642e2),
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC), value -> {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                    setText(volumeValue, value + " / " + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                }, null);
        volumePanel.addView(volume, new LayoutParams(-1, dp(36)));
        setText(volumeValue, volume.getProgress() + " / " + volume.getMax());
        ui.row(volumePanel, UiText.get(R.string.hifi_initial_dlna_volume_001490), state.dlnaVolume, LibraryIconView.VOLUME,
                actions::selectDlnaVolume);

        TextView balanceTitle = ui.row(volumePanel, UiText.get(R.string.hifi_channel_balance_da73b8), Integer.toString(state.balance), -1, null);
        SeekBar balance = slider(context, palette, UiText.get(R.string.hifi_channel_balance_da73b8), 40, state.balance + 20,
                value -> balanceTitle.setText(UiText.number(value - 20)),
                value -> actions.setBalance(value - 20));
        volumePanel.addView(balance, new LayoutParams(-1, dp(36)));

        TextView maximumTitle = ui.row(volumePanel, UiText.get(R.string.hifi_maximum_volume_12f517),
                Integer.toString(state.maximum), -1, null);
        SeekBar maximum = slider(context, palette, UiText.get(R.string.hifi_maximum_volume_12f517), 100, state.maximum,
                value -> maximumTitle.setText(UiText.number(value)), actions::setMaximum);
        volumePanel.addView(maximum, new LayoutParams(-1, dp(36)));
        ui.row(volumePanel, UiText.get(R.string.hifi_wheel_direction_ea05e9), state.knob, -1, actions::selectKnob);
        wheelValue = state.showWheel ? ui.row(volumePanel, UiText.get(R.string.hifi_volume_wheel_light_29cb04), state.wheel,
                LibraryIconView.WHEEL_LIGHT, actions::openWheelLight) : null;

        LinearLayout processing = ui.group(UiText.get(R.string.hifi_processing_fd0ecd));
        ui.row(processing, UiText.get(R.string.hifi_mqa_decoder_956863), state.mqa, -1, actions::selectMqa);
        ui.row(processing, UiText.get(R.string.hifi_equalizer_352978), state.peq, -1, actions::openPeq);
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
