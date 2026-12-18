package dev.hificontrol.n6launcher;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.widget.LinearLayout;

import java.util.List;
import java.util.function.Consumer;

/** Bluetooth mode and device list; scanning and pairing stay in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class BluetoothSettingsContent extends LinearLayout {
    BluetoothSettingsContent(Context context, Palette palette, boolean enabled, boolean sinkMode,
                             String phoneStatus, boolean scanning,
                             List<BluetoothDevice> paired, List<BluetoothDevice> available,
                             Consumer<Boolean> toggle, Runnable chooseMode, Runnable openPhone,
                             Runnable scan, Consumer<BluetoothDevice> chooseDevice) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout connection = ui.group(UiText.get(R.string.hifi_connection_ab71af));
        ui.toggle(connection, "Bluetooth", LibraryIconView.BLUETOOTH, enabled, toggle);
        ui.row(connection, UiText.get(R.string.hifi_audio_mode_b5f673), sinkMode ? UiText.get(R.string.hifi_audio_receiver_214cf9) : UiText.get(R.string.hifi_audio_transmitter_0992b8),
                LibraryIconView.TRACK, chooseMode);
        ui.row(connection, UiText.get(R.string.hifi_phone_control_d29960), phoneStatus, LibraryIconView.PHONE, openPhone);
        if (!enabled) return;
        if (!paired.isEmpty()) {
            LinearLayout group = ui.group(UiText.get(R.string.hifi_paired_devices_4955f4));
            for (BluetoothDevice device : paired) deviceRow(ui, group, device, UiText.get(R.string.hifi_paired_948d8b), chooseDevice);
        }
        LinearLayout nearby = ui.group(UiText.get(R.string.hifi_available_devices_b336b9));
        ui.row(nearby, scanning ? UiText.get(R.string.hifi_searching_for_devices_0e6462) : UiText.get(R.string.hifi_find_devices_cd9a40), "",
                LibraryIconView.SEARCH, scanning ? null : scan);
        for (BluetoothDevice device : available)
            deviceRow(ui, nearby, device, UiText.get(R.string.hifi_available_460806), chooseDevice);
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
