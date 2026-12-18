package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

import java.util.function.Consumer;

/** Settings page for the phone remote connection. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PhoneControlContent extends LinearLayout {
    PhoneControlContent(Context context, Palette palette, boolean enabled,
                        String bluetoothStatus, Consumer<Boolean> setEnabled,
                        Runnable openBluetooth) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout group = ui.group(UiText.get(R.string.hifi_connection_ab71af));
        ui.toggle(group, UiText.get(R.string.hifi_phone_control_d29960), LibraryIconView.PHONE, enabled, setEnabled);
        ui.row(group, "Bluetooth", bluetoothStatus, LibraryIconView.BLUETOOTH, openBluetooth);
        ui.addText(this, UiText.get(R.string.hifi_connect_to_cayin_from_hi_fi_control_on_a_paired_phone_51807c),
                14, palette.muted, false, 12, 0);
    }
}
