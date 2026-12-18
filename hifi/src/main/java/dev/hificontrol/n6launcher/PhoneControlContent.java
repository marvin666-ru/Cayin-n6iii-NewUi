package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

import java.util.function.Consumer;

/** Settings page for the phone remote connection. */
final class PhoneControlContent extends LinearLayout {
    PhoneControlContent(Context context, Palette palette, boolean enabled,
                        String bluetoothStatus, Consumer<Boolean> setEnabled,
                        Runnable openBluetooth) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout group = ui.group("Подключение");
        ui.toggle(group, "Управление с телефона", LibraryIconView.PHONE, enabled, setEnabled);
        ui.row(group, "Bluetooth", bluetoothStatus, LibraryIconView.BLUETOOTH, openBluetooth);
        ui.addText(this, "Подключитесь к Cayin из Hi-Fi Control на сопряжённом телефоне.",
                14, palette.muted, false, 12, 0);
    }
}
