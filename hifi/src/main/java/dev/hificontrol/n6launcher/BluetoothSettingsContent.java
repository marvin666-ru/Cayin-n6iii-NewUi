package dev.hificontrol.n6launcher;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.widget.LinearLayout;

import java.util.List;
import java.util.function.Consumer;

/** Bluetooth mode and device list; scanning and pairing stay in MainActivity. */
final class BluetoothSettingsContent extends LinearLayout {
    BluetoothSettingsContent(Context context, Palette palette, boolean enabled, boolean sinkMode,
                             String phoneStatus, boolean scanning,
                             List<BluetoothDevice> paired, List<BluetoothDevice> available,
                             Consumer<Boolean> toggle, Runnable chooseMode, Runnable openPhone,
                             Runnable scan, Consumer<BluetoothDevice> chooseDevice) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout connection = ui.group("Подключение");
        ui.toggle(connection, "Bluetooth", LibraryIconView.BLUETOOTH, enabled, toggle);
        ui.row(connection, "Режим аудио", sinkMode ? "Приём звука" : "Передача звука",
                LibraryIconView.TRACK, chooseMode);
        ui.row(connection, "Управление с телефона", phoneStatus, LibraryIconView.PHONE, openPhone);
        if (!enabled) return;
        if (!paired.isEmpty()) {
            LinearLayout group = ui.group("Сопряжённые устройства");
            for (BluetoothDevice device : paired) deviceRow(ui, group, device, "Сопряжено", chooseDevice);
        }
        LinearLayout nearby = ui.group("Доступные устройства");
        ui.row(nearby, scanning ? "Поиск устройств…" : "Найти устройства", "",
                LibraryIconView.SEARCH, scanning ? null : scan);
        for (BluetoothDevice device : available)
            deviceRow(ui, nearby, device, "Доступно", chooseDevice);
    }

    private void deviceRow(SettingsUi ui, LinearLayout group, BluetoothDevice device,
                           String state, Consumer<BluetoothDevice> choose) {
        try {
            String name = device.getName();
            if (name == null || name.isBlank()) name = device.getAddress();
            ui.row(group, name, state, LibraryIconView.BLUETOOTH,
                    () -> choose.accept(device));
        } catch (SecurityException ignored) { }
    }
}
