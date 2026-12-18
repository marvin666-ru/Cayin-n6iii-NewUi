package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.Manifest;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Wi-Fi and Bluetooth screens, discovery state and bounded transition waits. */
final class NetworkSettingsController implements AutoCloseable {
    private final MainActivity host;
    private final Handler waits = new Handler(Looper.getMainLooper());
    private final Object wifiWait = new Object(), bluetoothWait = new Object(), discoverWait = new Object();
    private int wifiRequest, bluetoothRequest, discoverRequest;
    private boolean closed;
    private final Runnable refreshQuickControls;
    private final java.util.function.Supplier<String> phoneStatus;
    final BroadcastReceiver quickWifiReceiver;
    private ArrayList<WifiBridge.Network> wifiNetworks = new ArrayList<>();

    private String wifiConnected = "", wifiError = "";

    private boolean wifiLoading;

    private final LinkedHashMap<String, BluetoothDevice> bluetoothDevices = new LinkedHashMap<>();

    private boolean bluetoothScanning, bluetoothSinkMode;

    final BroadcastReceiver bluetoothReceiver;


    NetworkSettingsController(MainActivity host, Runnable refreshQuickControls, java.util.function.Supplier<String> phoneStatus) {
        this.host = host;
        this.refreshQuickControls = refreshQuickControls;
        this.phoneStatus = phoneStatus;
        quickWifiReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                refreshQuickControls.run();
                if (host.navigation.page() == QUICK && WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(intent.getAction()))
                    refreshNetworkSummary();
            }
        };
        bluetoothReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (!hasBluetoothPermission()) return;
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    if (device != null) bluetoothDevices.put(device.getAddress(), device);
                } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                    refreshBluetoothDevices();
                    if (host.navigation.page() == BLUETOOTH) host.render();
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    bluetoothScanning = false;
                    if (host.navigation.page() == BLUETOOTH) host.render();
                } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                    if (host.navigation.page() == BLUETOOTH) host.render();
                    else refreshQuickControls.run();
                }
            }
        };
    }

    void showWifi() {
        host.backHeader("Wi-Fi");
        WifiSettingsContent wifi = new WifiSettingsContent(host, host.palette, isWifiEnabled(),
                wifiConnected, wifiLoading, wifiNetworks, wifiError, this::toggleWifi,
                this::requestWifiScan, this::chooseWifi);
        host.content.addView(wifi, new LinearLayout.LayoutParams(-1, -2));
    }

    private void requestWifiScan() {
        if (host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, MainActivity.WIFI_SCAN_PERMISSION);
        } else {
            loadWifiNetworks(true);
        }
    }

    void loadWifiNetworks(boolean refresh) {
        wifiLoading = true;
        if (host.navigation.page() == WIFI) host.render();
        host.deviceSettings.loadWifi(refresh, snapshot -> {
                wifiNetworks = snapshot.networks;
                wifiConnected = snapshot.connected;
                wifiError = snapshot.error;
                wifiLoading = false;
                if (host.navigation.page() == WIFI) host.render();
                    });
    }

    private void chooseWifi(WifiBridge.Network network) {
        if (network.security.equals("unsupported")) {
            host.message(UiText.get(R.string.hifi_this_wi_fi_security_type_is_not_supported_yet_cac689));
            return;
        }
        if (network.security.equals("open") || network.security.equals("owe")) {
            host.menuUi.confirmMenuAction(network.ssid, UiText.get(R.string.hifi_connect_to_this_network_06c237), UiText.get(R.string.hifi_connect_3af435),
                    () -> connectWifi(network, ""));
            return;
        }
        EditText password = new EditText(host);
        password.setSingleLine(true);
        password.setHint(UiText.get(R.string.hifi_wi_fi_password_f0eada));
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(network.ssid);
        host.menuUi.addMenuInput(body, password);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_connect_3af435), () -> {
            dialog.dismiss();
            connectWifi(network, password.getText().toString());
        });
        host.menuUi.showMenuSheet(dialog, body);
    }

    private void connectWifi(WifiBridge.Network network, String password) {
        if ((network.security.equals("wpa2") || network.security.equals("wpa3")) && password.length() < 8) {
            host.message(UiText.get(R.string.hifi_password_must_contain_at_least_8_characters_1ecabc));
            return;
        }
        host.deviceSettings.connectWifi(network, password, finalSnapshot -> {
                if (finalSnapshot != null) {
                    wifiConnected = finalSnapshot.connected;
                    wifiNetworks = finalSnapshot.networks;
                    wifiError = finalSnapshot.error;
                    if (host.navigation.page() == WIFI) host.render();
                }
                if (!network.ssid.equals(wifiConnected)) host.message(UiText.get(R.string.hifi_could_not_connect_to_network_e01b58));
                    });
    }

    boolean hasBluetoothPermission() {
        return host.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && host.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }

    void refreshBluetoothDevices() {
        bluetoothDevices.clear();
        if (!hasBluetoothPermission()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        try {
            for (BluetoothDevice device : adapter.getBondedDevices())
                bluetoothDevices.put(device.getAddress(), device);
        } catch (SecurityException ignored) { }
    }

    void showBluetooth() {
        host.backHeader("Bluetooth");
        if (BluetoothAdapter.getDefaultAdapter() == null) {
            host.addText(host.content, UiText.get(R.string.hifi_bluetooth_is_unavailable_on_this_device_6b5a76), 13, host.palette.muted, false, 8, 0);
            return;
        }
        if (!hasBluetoothPermission()) {
            host.action(host.content, UiText.get(R.string.hifi_allow_bluetooth_access_8e811d), () -> host.requestPermissions(
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN},
                    MainActivity.BLUETOOTH_PERMISSION), true, -1, 8);
            return;
        }
        boolean enabledNow = isBluetoothEnabled();
        ArrayList<BluetoothDevice> paired = new ArrayList<>();
        ArrayList<BluetoothDevice> available = new ArrayList<>();
        if (enabledNow) for (BluetoothDevice device : bluetoothDevices.values()) {
            try {
                if (device.getBondState() == BluetoothDevice.BOND_BONDED) paired.add(device);
                else if (device.getName() != null && !device.getName().isBlank()) available.add(device);
            } catch (SecurityException ignored) { }
        }
        BluetoothSettingsContent bluetooth = new BluetoothSettingsContent(host, host.palette, enabledNow,
                bluetoothSinkMode, phoneStatus.get(), bluetoothScanning, paired, available,
                this::toggleBluetooth, this::chooseBluetoothMode,
                () -> host.shellScreen.openSettingsPage(PHONE_CONTROL), this::scanBluetoothDevices,
                this::chooseBluetoothDevice);
        host.content.addView(bluetooth, new LinearLayout.LayoutParams(-1, -2));
    }

    private void scanBluetoothDevices() {
        if (!hasBluetoothPermission()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        refreshBluetoothDevices();
        try {
            bluetoothScanning = adapter.startDiscovery();
            if (!bluetoothScanning) host.message(UiText.get(R.string.hifi_could_not_start_bluetooth_discovery_9a75ec));
        } catch (SecurityException e) { host.message(UiText.get(R.string.hifi_bluetooth_discovery_is_not_permitted_81f92e)); }
        if (host.navigation.page() == BLUETOOTH) host.render();
    }

    private void chooseBluetoothDevice(BluetoothDevice device) {
        if (!hasBluetoothPermission()) return;
        try {
            String name = device.getName() == null ? device.getAddress() : device.getName();
            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
                host.menuUi.confirmMenuAction(name,
                        UiText.get(R.string.hifi_device_paired_connecting_its_audio_profile_from_the_launcher_is_n_a6e18e), null, null);
            } else {
                host.menuUi.confirmMenuAction(name, UiText.get(R.string.hifi_start_pairing_accac4), UiText.get(R.string.hifi_pair_a16229), () -> {
                    try {
                        if (!device.createBond()) host.message(UiText.get(R.string.hifi_could_not_start_pairing_7c1b2f));
                    } catch (SecurityException e) { host.message(UiText.get(R.string.hifi_no_pairing_permission_2cfd42)); }
                });
            }
        } catch (SecurityException e) { host.message(UiText.get(R.string.hifi_cannot_access_bluetooth_device_ff417d)); }
    }

    void loadBluetoothMode() {
        host.deviceSettings.bluetoothMode(mode -> {
                bluetoothSinkMode = mode;
                if (host.navigation.page() == BLUETOOTH) host.renderPreservingScroll();
                else refreshQuickControls.run();
                    });
    }

    private void chooseBluetoothMode() {
        String[] modes = {UiText.get(R.string.hifi_audio_transmitter_0992b8), UiText.get(R.string.hifi_audio_receiver_214cf9)};
        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_bluetooth_mode_305e05), modes, bluetoothSinkMode ? 1 : 0, choice -> {
            boolean sink = choice == 1;
            if (sink == bluetoothSinkMode) return;
            host.menuUi.confirmMenuAction(UiText.get(R.string.hifi_restart_bluetooth_c91222),
                    UiText.get(R.string.hifi_current_connections_will_be_interrupted_while_switching_modes_0b32c7), UiText.get(R.string.hifi_switch_6c5a2b),
                    () -> switchBluetoothMode(sink));
        });
    }

    private void switchBluetoothMode(boolean sink) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        boolean wasEnabled = adapter != null && adapter.isEnabled();
        host.deviceSettings.bluetoothMode(sink, wasEnabled, success -> {
                if (success) bluetoothSinkMode = sink;
                if (!success) host.message(UiText.get(R.string.hifi_could_not_change_bluetooth_mode_08e0d0));
                if (host.navigation.page() == BLUETOOTH) host.render();
                if (success && sink) requestBluetoothDiscoverable(20);
                    });
    }

    void requestBluetoothDiscoverable(int attemptsLeft) {
        waits.removeCallbacksAndMessages(discoverWait);
        awaitBluetoothDiscoverable(attemptsLeft, ++discoverRequest);
    }

    private void awaitBluetoothDiscoverable(int attemptsLeft, int request) {
        if (closed || request != discoverRequest || host.isFinishing() || host.isDestroyed()) return;
        if (host.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
                || host.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.DISCOVERABLE_PERMISSION);
            return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled()) {
            Intent discoverable = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            discoverable.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 0);
            try { host.startActivity(discoverable); }
            catch (RuntimeException e) {
                host.message(UiText.get(R.string.hifi_could_not_enable_bluetooth_visibility_376656));
            }
        } else if (attemptsLeft > 0) {
            waits.postDelayed(() -> awaitBluetoothDiscoverable(attemptsLeft - 1, request), discoverWait, 250);
        }
    }

    private void toggleBluetooth(boolean enabled) {
        int request = ++bluetoothRequest;
        waits.removeCallbacksAndMessages(bluetoothWait);
        host.deviceSettings.bluetoothEnabled(enabled, success -> {
                if (closed || request != bluetoothRequest) return;
                if (!success) host.message(UiText.get(R.string.hifi_could_not_switch_bluetooth_c3060b));
                else awaitBluetoothState(enabled, 20, request);
                    });
    }

    private void awaitBluetoothState(boolean enabled, int attemptsLeft, int request) {
        if (closed || request != bluetoothRequest || host.isFinishing() || host.isDestroyed()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled() == enabled) {
            if (enabled) refreshBluetoothDevices();
            if (host.navigation.page() == BLUETOOTH) host.render();
        } else if (attemptsLeft > 0) {
            waits.postDelayed(() -> awaitBluetoothState(enabled, attemptsLeft - 1, request), bluetoothWait, 250);
        } else {
            host.message(UiText.get(R.string.hifi_bluetooth_did_not_reach_the_requested_state_e72a90));
            if (host.navigation.page() == BLUETOOTH) host.render();
        }
    }

    private void toggleWifi(boolean enable) {
        int request = ++wifiRequest;
        waits.removeCallbacksAndMessages(wifiWait);
        host.deviceSettings.wifiEnabled(enable, success -> {
                if (closed || request != wifiRequest || host.isFinishing()) return;
                if (success) awaitWifiState(enable, 20, request);
                else host.message(UiText.get(R.string.hifi_could_not_switch_wi_fi_4e2cc5));
                    });
    }

    private void awaitWifiState(boolean enabled, int attemptsLeft, int request) {
        if (closed || request != wifiRequest || host.isFinishing() || host.isDestroyed()) return;
        WifiManager wifi = (WifiManager) host.getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wifi != null && wifi.isWifiEnabled() == enabled) {
            if (host.navigation.page() == WIFI && enabled) loadWifiNetworks(true);
            else if (host.navigation.page() == QUICK || host.navigation.page() == WIFI) host.render();
        } else if (attemptsLeft > 0) {
            waits.postDelayed(() -> awaitWifiState(enabled, attemptsLeft - 1, request), wifiWait, 250);
        } else {
            host.message(UiText.get(R.string.hifi_wi_fi_did_not_reach_the_requested_state_219592));
            if (host.navigation.page() == QUICK || host.navigation.page() == WIFI) host.render();
        }
    }    boolean isWifiEnabled() {
        WifiManager wifi = (WifiManager) host.getApplicationContext().getSystemService(WIFI_SERVICE);
        return wifi != null && wifi.isWifiEnabled();
    }

    boolean isBluetoothEnabled() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try { return adapter != null && adapter.isEnabled(); }
        catch (SecurityException e) { return false; }
    }

    String wifiStatus() {
        if (!isWifiEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return wifiConnected.isEmpty() ? UiText.get(R.string.hifi_on_e27b7a) : wifiConnected;
    }

    String bluetoothStatus() {
        if (!hasBluetoothPermission()) return UiText.get(R.string.hifi_no_access_28e033);
        if (!isBluetoothEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return bluetoothSinkMode ? UiText.get(R.string.hifi_audio_receiver_214cf9) : UiText.get(R.string.hifi_audio_transmitter_0992b8);
    }

    void refreshNetworkSummary() {
        host.deviceSettings.execute(() -> {
            String network = isWifiEnabled() ? WifiBridge.connectedNetwork(host) : "";
            boolean sink = BluetoothBridge.sinkMode();
            host.deviceSettings.deliver(() -> {
                if (host.isDestroyed()) return;
                if (host.navigation.page() != WIFI && network != null) wifiConnected = network;
                bluetoothSinkMode = sink;
                refreshQuickControls.run();
            });
        });
    }


    @Override public void close() {
        closed = true;
        waits.removeCallbacksAndMessages(null);
    }
}
