package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Local storage and removable-media summary for the settings screen. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class StorageSettingsContent extends LinearLayout {
    StorageSettingsContent(Context context, Palette palette, DeviceStatus.Space internal,
                           List<DeviceStatus.Space> removable, Runnable openSystemStorage,
                           Runnable openUsbStorage) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        if (internal != null) addCard(ui, palette, internal);
        else ui.row(ui.group(UiText.get(R.string.hifi_internal_storage_529616)), UiText.get(R.string.hifi_capacity_808c04), UiText.get(R.string.hifi_no_data_768485), LibraryIconView.STORAGE, null);
        for (DeviceStatus.Space volume : removable) addCard(ui, palette, volume);
        if (removable.isEmpty())
            ui.row(ui.group("microSD"), UiText.get(R.string.hifi_memory_card_97e490), UiText.get(R.string.hifi_unavailable_11a359), LibraryIconView.STORAGE, null);
        LinearLayout management = ui.group(UiText.get(R.string.hifi_manage_a4bba0));
        ui.row(management, "USB", UiText.get(R.string.hifi_memory_card_and_connection_modes_ec5548), LibraryIconView.USB,
                openUsbStorage);
        ui.row(management, UiText.get(R.string.hifi_system_storage_06231d), "", LibraryIconView.SETTINGS,
                openSystemStorage);
    }

    private void addCard(SettingsUi ui, Palette palette, DeviceStatus.Space space) {
        LinearLayout panel = ui.group(space.name);
        ui.row(panel, UiText.get(R.string.hifi_used_7475b1), space.usedPercent() + "%", LibraryIconView.STORAGE, null);
        TextView amount = ui.addText(panel, space.shortLabel(), 24, palette.text, true, 6, 8);
        amount.setPadding(dp(8), 0, dp(8), 0);
        ui.meter(panel).setProgress(space.usedPercent());
        ui.row(panel, UiText.get(R.string.hifi_free_e12e9d), DeviceStatus.gib(space.available) + UiText.get(R.string.hifi_gib_fd6e58), -1, null);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
