package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

import java.util.List;
import java.util.function.Consumer;

/** Wi-Fi state and scanned networks. Connection work stays in MainActivity. */
final class WifiSettingsContent extends LinearLayout {
    WifiSettingsContent(Context context, Palette palette, boolean enabled, String connected,
                        boolean loading, List<WifiBridge.Network> networks, String error,
                        Consumer<Boolean> toggle, Runnable refresh,
                        Consumer<WifiBridge.Network> choose) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout connection = ui.group("Подключение");
        ui.toggle(connection, "Wi-Fi", LibraryIconView.WIFI, enabled, toggle);
        if (!enabled) return;
        if (!connected.isEmpty()) ui.row(connection, "Текущая сеть", connected, -1, null);
        LinearLayout available = ui.group("Доступные сети");
        ui.row(available, loading ? "Поиск сетей…" : "Обновить список сетей", "",
                LibraryIconView.SEARCH, loading ? null : refresh);
        for (WifiBridge.Network network : networks) {
            if (network.ssid.equals(connected)) continue;
            ui.row(available, network.ssid, network.detail(false), LibraryIconView.WIFI,
                    () -> choose.accept(network));
        }
        if (!error.isEmpty()) ui.addText(this, error, 12, palette.muted, false, 5, 5);
    }
}
