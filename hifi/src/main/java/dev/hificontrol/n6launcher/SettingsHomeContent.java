package dev.hificontrol.n6launcher;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Main settings index. Values and actions are supplied by the activity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class SettingsHomeContent extends LinearLayout {
    static final int AUDIO = 1, PEQ = 2, SOURCE = 3, WIFI = 4, BLUETOOTH = 5;
    static final int PHONE = 6, DISPLAY = 7, STORAGE = 8, BATTERY = 9, USB_STORAGE = 12;

    static final class State {
        String audio, peq, source, wifi, bluetooth, phone, display, storage, usbStorage, battery;
    }

    interface Actions {
        void open(int page);
        void openSystem(String action);
    }

    final TextView audioValue, peqValue, wifiValue, bluetoothValue;
    final TextView storageValue, usbStorageValue, batteryValue;

    SettingsHomeContent(Context context, Palette palette, State state, Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout audio = ui.group(UiText.get(R.string.hifi_audio_1718e9));
        audioValue = ui.row(audio, UiText.get(R.string.hifi_audio_path_f6fa2a), state.audio, LibraryIconView.DAC,
                () -> actions.open(AUDIO));
        peqValue = ui.row(audio, UiText.get(R.string.hifi_equalizer_352978), state.peq, LibraryIconView.EQUALIZER,
                () -> actions.open(PEQ));

        LinearLayout playback = ui.group(UiText.get(R.string.hifi_playback_5c7cfc));
        ui.row(playback, UiText.get(R.string.hifi_mini_player_source_c16871), state.source, LibraryIconView.TRACK,
                () -> actions.open(SOURCE));

        LinearLayout radio = ui.group(UiText.get(R.string.hifi_connections_b17160));
        wifiValue = ui.row(radio, "Wi-Fi", state.wifi, LibraryIconView.WIFI,
                () -> actions.open(WIFI));
        bluetoothValue = ui.row(radio, "Bluetooth", state.bluetooth, LibraryIconView.BLUETOOTH,
                () -> actions.open(BLUETOOTH));
        ui.row(radio, UiText.get(R.string.hifi_phone_control_d29960), state.phone, LibraryIconView.PHONE,
                () -> actions.open(PHONE));

        LinearLayout system = ui.group(UiText.get(R.string.hifi_system_and_storage_eab948));
        ui.row(system, UiText.get(R.string.hifi_screen_c06234), state.display, LibraryIconView.BRIGHTNESS,
                () -> actions.open(DISPLAY));
        storageValue = ui.row(system, UiText.get(R.string.hifi_storage_f8f371), state.storage, LibraryIconView.STORAGE,
                () -> actions.open(STORAGE));
        usbStorageValue = ui.row(system, "USB", state.usbStorage, LibraryIconView.USB,
                () -> actions.open(USB_STORAGE));
        batteryValue = ui.row(system, UiText.get(R.string.hifi_battery_4ce398), state.battery, LibraryIconView.BATTERY,
                () -> actions.open(BATTERY));
        ui.row(system, UiText.get(R.string.hifi_about_player_8be333), Build.MODEL, LibraryIconView.INFO,
                () -> actions.openSystem("android.settings.CAYIN_SETTINGS_ABOUT"));
        ui.row(system, UiText.get(R.string.hifi_apps_39c4b4), UiText.get(R.string.hifi_permissions_fb3794), LibraryIconView.APPS,
                () -> actions.openSystem(Settings.ACTION_APPLICATION_SETTINGS));
        ui.row(system, UiText.get(R.string.hifi_all_android_settings_87b426), "", LibraryIconView.SETTINGS,
                () -> actions.openSystem(Settings.ACTION_SETTINGS));
    }
}
