package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbManager;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

/** Executes the device-specific, root-owned microSD USB Mass Storage controller. */
final class UsbMassStorageBridge {
    private static final String ROOT_DIR = "/data/local/tmp/n6iii-usb-storage";
    private static final String ROOT_SCRIPT = ROOT_DIR + "/control.sh";
    private static final String MANAGE_USB = "android.permission.MANAGE_USB";
    private static final long FUNCTION_ADB = 1L;
    private static final long FUNCTION_MTP = 4L;

    static final class Result {
        final boolean success;
        final String code;
        Result(boolean success, String code) {
            this.success = success;
            this.code = code;
        }
    }

    static Result execute(Context context, String action) {
        if ("usb_debug_on".equals(action) || "usb_debug_off".equals(action)) {
            boolean enabled = "usb_debug_on".equals(action);
            if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED) {
                try {
                    Result state = standardUsb(context, "usb_status");
                    if (state == null) return executeLegacy(context, action);
                    int separator = state.code.lastIndexOf('|');
                    if (separator < 0) return new Result(false, "usb_debug");
                    if (!Settings.Global.putInt(context.getContentResolver(), Settings.Global.ADB_ENABLED,
                            enabled ? 1 : 0)) return new Result(false, "usb_debug");
                    return new Result(true, state.code.substring(0, separator + 1) + (enabled ? "1" : "0"));
                } catch (SecurityException error) {
                    return new Result(false, "usb_debug");
                }
            }
        }
        if ("status".equals(action)) {
            StorageManager storage = context.getSystemService(StorageManager.class);
            if (storage != null) {
                for (StorageVolume volume : storage.getStorageVolumes()) {
                    if (volume.isRemovable() && !volume.isEmulated()
                            && Environment.MEDIA_MOUNTED.equals(volume.getState())) return new Result(true, "idle");
                }
            }
        }
        if ("usb_status".equals(action) || "usb_mode_mtp".equals(action) || "usb_mode_charging".equals(action)) {
            Result framework = standardUsb(context, action);
            if (framework != null) return framework;
        }
        return executeLegacy(context, action);
    }

    private static Result standardUsb(Context context, String action) {
        if (context.checkSelfPermission(MANAGE_USB) != PackageManager.PERMISSION_GRANTED) return null;
        UsbManager manager = context.getSystemService(UsbManager.class);
        if (manager == null) return null;
        try {
            Method read = UsbManager.class.getMethod("getCurrentFunctions");
            long functions = ((Number) read.invoke(manager)).longValue() & ~FUNCTION_ADB;
            if (functions != 0 && functions != FUNCTION_MTP) return null;
            if (!"usb_status".equals(action)) {
                long target = "usb_mode_mtp".equals(action) ? FUNCTION_MTP : 0;
                if (functions != target) {
                    UsbManager.class.getMethod("setCurrentFunctions", long.class).invoke(manager, target);
                    for (int attempt = 0; attempt < 20; attempt++) {
                        Thread.sleep(250);
                        functions = ((Number) read.invoke(manager)).longValue() & ~FUNCTION_ADB;
                        if (functions == target) break;
                    }
                    if (functions != target) return new Result(false, "usb_switch");
                }
            }
            String mode = functions == FUNCTION_MTP ? "mtp" : "charging";
            String port = Settings.Global.getString(context.getContentResolver(), "vendor.usb.port_type");
            if (!"source".equals(port) && !"sink".equals(port)) port = "dual";
            int debug = Settings.Global.getInt(context.getContentResolver(), Settings.Global.ADB_ENABLED, 0);
            return new Result(true, mode + "|" + port + "|" + (debug != 0 ? "1" : "0"));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return new Result(false, "timeout");
        } catch (ReflectiveOperationException | SecurityException error) {
            Log.w("HiFiUsb", "Android USB API unavailable", error);
            return null;
        }
    }

    static Result executeLegacy(Context context, String action) {
        if (!"status".equals(action) && !"enable".equals(action)
                && !"disable".equals(action) && !"recover".equals(action)
                && !"usb_status".equals(action)
                && !"usb_mode_mtp".equals(action) && !"usb_mode_audio".equals(action)
                && !"usb_mode_audio_nopower".equals(action) && !"usb_mode_charging".equals(action)
                && !"usb_port_dual".equals(action) && !"usb_port_source".equals(action)
                && !"usb_port_sink".equals(action)
                && !"usb_debug_on".equals(action) && !"usb_debug_off".equals(action))
            return new Result(false, "invalid_action");
        Process process = null;
        try {
            File localScript = new File(context.getFilesDir(), "n6iii_usb_storage.sh");
            try (InputStream input = context.getAssets().open("n6iii_usb_storage.sh");
                 FileOutputStream output = new FileOutputStream(localScript)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            String command = "mkdir -p " + ROOT_DIR + " && chmod 700 " + ROOT_DIR
                    + " && cp " + quote(localScript.getAbsolutePath()) + " " + ROOT_DIR + "/control.next"
                    + " && chmod 700 " + ROOT_DIR + "/control.next"
                    + " && mv " + ROOT_DIR + "/control.next " + ROOT_SCRIPT
                    + " && /system/bin/sh " + ROOT_SCRIPT + " " + action;
            process = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new Result(false, "timeout");
            }
            String code = "command_failed";
            boolean success = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("ok:")) {
                        success = true;
                        code = line.substring(3);
                    } else if (line.startsWith("error:")) {
                        success = false;
                        code = line.substring(6);
                    } else if (line.contains("Permission denied")) {
                        success = false;
                        code = "root_required";
                    }
                }
            }
            if (process.exitValue() != 0) success = false;
            return new Result(success, code);
        } catch (Exception ignored) {
            return new Result(false, "root_unavailable");
        } finally {
            if (process != null) process.destroy();
        }
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
