package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

import java.util.List;
import java.util.function.Consumer;

/** Wi-Fi state and scanned networks. Connection work stays in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class WifiSettingsContent extends LinearLayout {
    WifiSettingsContent(Context context, Palette palette, boolean enabled, String connected,
                        boolean loading, List<WifiBridge.Network> networks, String error,
                        Consumer<Boolean> toggle, Runnable refresh,
                        Consumer<WifiBridge.Network> choose) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout connection = ui.group(UiText.get(R.string.hifi_connection_ab71af));
        ui.toggle(connection, "Wi-Fi", LibraryIconView.WIFI, enabled, toggle);
        if (!enabled) return;
        if (!connected.isEmpty()) ui.row(connection, UiText.get(R.string.hifi_current_network_249f47), connected, -1, null);
        LinearLayout available = ui.group(UiText.get(R.string.hifi_available_networks_28b73a));
        ui.row(available, loading ? UiText.get(R.string.hifi_searching_for_networks_7fa81c) : UiText.get(R.string.hifi_refresh_network_list_384dca), "",
                LibraryIconView.SEARCH, loading ? null : refresh);
        for (WifiBridge.Network network : networks) {
            if (network.ssid.equals(connected)) continue;
            ui.row(available, network.ssid, network.detail(false), LibraryIconView.WIFI,
                    () -> choose.accept(network));
        }
        if (!error.isEmpty()) ui.addText(this, error, 12, palette.muted, false, 5, 5);
    }
}
