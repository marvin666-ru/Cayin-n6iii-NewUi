package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Local storage and removable-media summary for the settings screen. */
final class StorageSettingsContent extends LinearLayout {
    StorageSettingsContent(Context context, Palette palette, DeviceStatus.Space internal,
                           List<DeviceStatus.Space> removable, Runnable openSystemStorage,
                           Runnable openUsbStorage) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        if (internal != null) addCard(ui, palette, internal);
        else ui.row(ui.group("Внутренняя память"), "Объём", "Нет данных", LibraryIconView.STORAGE, null);
        for (DeviceStatus.Space volume : removable) addCard(ui, palette, volume);
        if (removable.isEmpty())
            ui.row(ui.group("microSD"), "Карта памяти", "Недоступна", LibraryIconView.STORAGE, null);
        LinearLayout management = ui.group("Управление");
        ui.row(management, "USB", "Карта памяти и режимы подключения", LibraryIconView.USB,
                openUsbStorage);
        ui.row(management, "Системное хранилище", "", LibraryIconView.SETTINGS,
                openSystemStorage);
    }

    private void addCard(SettingsUi ui, Palette palette, DeviceStatus.Space space) {
        LinearLayout panel = ui.group(space.name);
        ui.row(panel, "Занято", space.usedPercent() + "%", LibraryIconView.STORAGE, null);
        TextView amount = ui.addText(panel, space.shortLabel(), 24, palette.text, true, 6, 8);
        amount.setPadding(dp(8), 0, dp(8), 0);
        ui.meter(panel).setProgress(space.usedPercent());
        ui.row(panel, "Свободно", DeviceStatus.gib(space.available) + " ГиБ", -1, null);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
