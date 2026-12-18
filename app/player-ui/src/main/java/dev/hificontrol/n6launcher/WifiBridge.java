package dev.hificontrol.n6launcher;

import android.content.Context;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class WifiBridge {
    static final class Network {
        final String ssid, security;
        final int rssi, frequency;
        Network(String ssid, String security, int rssi, int frequency) {
            this.ssid = ssid;
            this.security = security;
            this.rssi = rssi;
            this.frequency = frequency;
        }
        String detail(boolean connected) {
            String protection = switch (security) {
                case "open" -> UiText.get(R.string.hifi_open_1df09d);
                case "owe" -> UiText.get(R.string.hifi_secured_without_a_password_68886d);
                case "wpa3" -> "WPA3";
                case "wpa2" -> UiText.get(R.string.hifi_secured_22fffa);
                default -> UiText.get(R.string.hifi_unsupported_security_476982);
            };
            String band = frequency >= 4900 ? UiText.get(R.string.hifi_5_ghz_b3073d) : UiText.get(R.string.hifi_2_4_ghz_e58254);
            int quality = Math.max(0, Math.min(100, 2 * (rssi + 100)));
            return (connected ? UiText.get(R.string.hifi_connected_2aa307) : "") + protection + " · " + band + " · " + quality + "%";
        }
    }

    static final class Snapshot {
        final String connected, error;
        final ArrayList<Network> networks;
        Snapshot(String connected, String error, ArrayList<Network> networks) {
            this.connected = connected;
            this.error = error;
            this.networks = networks;
        }
    }

    static boolean setEnabled(Context context, boolean enabled) {
        WifiManager wifi = context.getSystemService(WifiManager.class);
        if (wifi == null) return false;
        try { return wifi.isWifiEnabled() == enabled || wifi.setWifiEnabled(enabled); }
        catch (SecurityException error) { return false; }
    }

    static String connectedNetwork(Context context) {
        WifiManager wifi = context.getSystemService(WifiManager.class);
        if (wifi == null) return "";
        try {
            WifiInfo info = wifi.getConnectionInfo();
            if (info == null || info.getNetworkId() < 0) return "";
            String ssid = info.getSSID();
            if (ssid == null || "<unknown ssid>".equals(ssid)) return "";
            return ssid.length() > 1 && ssid.startsWith("\"") && ssid.endsWith("\"")
                    ? ssid.substring(1, ssid.length() - 1) : ssid;
        } catch (SecurityException error) { return ""; }
    }

    static Snapshot load(Context context, boolean refresh) {
        WifiManager wifi = context.getSystemService(WifiManager.class);
        if (wifi == null) return new Snapshot("", UiText.get(R.string.hifi_wi_fi_unavailable_709a6d), new ArrayList<>());
        String connected = connectedNetwork(context);
        HashMap<String, Network> strongest = new HashMap<>();
        try {
            if (refresh && wifi.isWifiEnabled()) {
                CountDownLatch scanned = new CountDownLatch(1);
                WifiManager.ScanResultsCallback callback = new WifiManager.ScanResultsCallback() {
                    @Override public void onScanResultsAvailable() { scanned.countDown(); }
                };
                wifi.registerScanResultsCallback(Runnable::run, callback);
                try {
                    if (wifi.startScan()) scanned.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                } finally {
                    wifi.unregisterScanResultsCallback(callback);
                }
            }
            for (ScanResult result : wifi.getScanResults()) {
                if (result.SSID == null || result.SSID.isEmpty()) continue;
                String flags = result.capabilities.toUpperCase(Locale.ROOT);
                String security = flags.contains("OWE") ? "owe"
                        : flags.contains("PSK") ? "wpa2" : flags.contains("SAE") ? "wpa3"
                        : flags.contains("WEP") || flags.contains("EAP") ? "unsupported" : "open";
                Network previous = strongest.get(result.SSID);
                if (previous == null || previous.rssi < result.level) {
                    strongest.put(result.SSID, new Network(result.SSID, security, result.level, result.frequency));
                }
            }
        } catch (SecurityException error) {
            return new Snapshot(connected, UiText.get(R.string.hifi_cannot_access_wi_fi_networks_check_location_permission_f6e358), new ArrayList<>());
        }
        ArrayList<Network> networks = new ArrayList<>(strongest.values());
        networks.sort((a, b) -> Integer.compare(b.rssi, a.rssi));
        return new Snapshot(connected, "", networks);
    }

    static boolean connect(Context context, Network network, String password) {
        WifiManager wifi = context.getSystemService(WifiManager.class);
        if (wifi == null) return false;
        int security = switch (network.security) {
            case "open" -> WifiConfiguration.SECURITY_TYPE_OPEN;
            case "owe" -> WifiConfiguration.SECURITY_TYPE_OWE;
            case "wpa2" -> WifiConfiguration.SECURITY_TYPE_PSK;
            case "wpa3" -> WifiConfiguration.SECURITY_TYPE_SAE;
            default -> -1;
        };
        if (security < 0) return false;

        WifiConfiguration config = new WifiConfiguration();
        config.SSID = quoted(network.ssid);
        config.setSecurityParams(security);
        if (security == WifiConfiguration.SECURITY_TYPE_PSK) {
            config.preSharedKey = password.matches("[0-9a-fA-F]{64}") ? password : quoted(password);
        } else if (security == WifiConfiguration.SECURITY_TYPE_SAE) {
            config.preSharedKey = quoted(password);
        }
        try {
            List<WifiConfiguration> saved = wifi.getConfiguredNetworks();
            if (saved != null) {
                for (WifiConfiguration entry : saved) {
                    if (config.SSID.equals(entry.SSID)
                            && config.allowedKeyManagement.equals(entry.allowedKeyManagement)) {
                        config.networkId = entry.networkId;
                        break;
                    }
                }
            }
            int id = config.networkId >= 0 ? wifi.updateNetwork(config) : wifi.addNetwork(config);
            return id >= 0 && wifi.enableNetwork(id, true);
        } catch (SecurityException | IllegalArgumentException error) {
            return false;
        }
    }

    private static String quoted(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
