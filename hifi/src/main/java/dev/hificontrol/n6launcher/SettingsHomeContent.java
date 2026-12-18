package dev.hificontrol.n6launcher;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Main settings index. Values and actions are supplied by the activity. */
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
        LinearLayout audio = ui.group("Аудио");
        audioValue = ui.row(audio, "Аудиотракт", state.audio, LibraryIconView.DAC,
                () -> actions.open(AUDIO));
        peqValue = ui.row(audio, "Эквалайзер", state.peq, LibraryIconView.EQUALIZER,
                () -> actions.open(PEQ));

        LinearLayout playback = ui.group("Воспроизведение");
        ui.row(playback, "Источник мини-плеера", state.source, LibraryIconView.TRACK,
                () -> actions.open(SOURCE));

        LinearLayout radio = ui.group("Связь");
        wifiValue = ui.row(radio, "Wi-Fi", state.wifi, LibraryIconView.WIFI,
                () -> actions.open(WIFI));
        bluetoothValue = ui.row(radio, "Bluetooth", state.bluetooth, LibraryIconView.BLUETOOTH,
                () -> actions.open(BLUETOOTH));
        ui.row(radio, "Управление с телефона", state.phone, LibraryIconView.PHONE,
                () -> actions.open(PHONE));

        LinearLayout system = ui.group("Система и память");
        ui.row(system, "Экран", state.display, LibraryIconView.BRIGHTNESS,
                () -> actions.open(DISPLAY));
        storageValue = ui.row(system, "Хранилище", state.storage, LibraryIconView.STORAGE,
                () -> actions.open(STORAGE));
        usbStorageValue = ui.row(system, "USB", state.usbStorage, LibraryIconView.USB,
                () -> actions.open(USB_STORAGE));
        batteryValue = ui.row(system, "Батарея", state.battery, LibraryIconView.BATTERY,
                () -> actions.open(BATTERY));
        ui.row(system, "О плеере", Build.MODEL, LibraryIconView.INFO,
                () -> actions.openSystem("android.settings.CAYIN_SETTINGS_ABOUT"));
        ui.row(system, "Приложения", "Разрешения", LibraryIconView.APPS,
                () -> actions.openSystem(Settings.ACTION_APPLICATION_SETTINGS));
        ui.row(system, "Все настройки Android", "", LibraryIconView.SETTINGS,
                () -> actions.openSystem(Settings.ACTION_SETTINGS));
    }
}
