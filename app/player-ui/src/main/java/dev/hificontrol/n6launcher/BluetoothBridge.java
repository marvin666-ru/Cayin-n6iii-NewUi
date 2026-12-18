package dev.hificontrol.n6launcher;

import android.bluetooth.BluetoothAdapter;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

final class BluetoothBridge {
    static boolean sinkMode() {
        return "true".equals(run("getprop persist.vendor.service.bt.a2dp.sink"));
    }

    static boolean enabled(boolean enabled) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return false;
        try {
            return adapter.isEnabled() == enabled || (enabled ? adapter.enable() : adapter.disable());
        } catch (SecurityException error) {
            return false;
        }
    }

    static boolean sinkMode(boolean sink, boolean wasEnabled) {
        if (run("svc bluetooth disable") == null) return false;
        for (int i = 0; i < 15 && !"0".equals(run("settings get global bluetooth_on")); i++) {
            try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        if (run("setprop persist.vendor.service.bt.a2dp.sink " + (sink ? "true" : "false")) == null) {
            if (wasEnabled) run("svc bluetooth enable");
            return false;
        }
        return (!wasEnabled && !sink) || run("svc bluetooth enable") != null;
    }

    private static String run(String command) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            if (!process.waitFor(12, TimeUnit.SECONDS)) { process.destroyForcibly(); return null; }
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) output.append(line).append('\n');
            }
            return process.exitValue() == 0 ? output.toString().trim() : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) process.destroy();
        }
    }
}
