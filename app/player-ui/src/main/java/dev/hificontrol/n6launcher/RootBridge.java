package dev.hificontrol.n6launcher;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

final class RootBridge {
    static String audio(String setting, String value, boolean preout) {
        String command;
        switch (setting) {
            case "dac" -> {
                if (!value.equals("pcm") && !value.equals("dsd") && !value.equals("auto")) return "error=invalid_value";
                command = "setprop vendor.audio.hiby.hw.R2R_mode " + value +
                        " && settings put global vendor.audio.hiby.hw.R2R_mode " + value +
                        " && am broadcast -a dacmode_value_change_from_Settings";
            }
            case "gain" -> {
                if (!value.equals("low") && !value.equals("middle") && !value.equals("high")) return "error=invalid_value";
                command = "setprop vendor.audio.hiby.hw.gain " + value +
                        " && settings put global " + (preout ? "gain_lo_preout_value" : "vendor.audio.hiby.hw.gain") + " " + value +
                        " && am broadcast -a gain_value_change_from_Settings";
            }
            case "dsd_filter" -> {
                if (!value.equals("dsd_low") && !value.equals("dsd_middle") && !value.equals("dsd_high")) return "error=invalid_value";
                command = "setprop vendor.audio.hiby.hw.dsd_filter " + value +
                        " && settings put global vendor.audio.hiby.hw.dsd_filter " + value;
            }
            case "balance" -> {
                int balance;
                try { balance = Integer.parseInt(value); }
                catch (NumberFormatException e) { return "error=invalid_value"; }
                if (balance < -20 || balance > 20) return "error=invalid_value";
                command = "setprop vendor.audio.hiby.hw.lrbalance " + balance +
                        " && settings put global vendor.audio.hiby.hw.lrbalance " + balance;
            }
            case "knob" -> {
                if (!value.equals("on") && !value.equals("off")) return "error=invalid_value";
                command = "settings put global is_Knnob_reserve_on " + value +
                        " && setprop vendor.audio.hw.ring_vol_reverse " + value;
            }
            case "mqa" -> {
                if (!value.equals("on") && !value.equals("off")) return "error=invalid_value";
                command = "settings put global mqa_function " + value +
                        " && setprop vendor.audio.hw.mqa_enable " + value;
            }
            default -> { return "error=invalid_setting"; }
        }
        return run(command);
    }

    static String run(String command) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            if (!process.waitFor(12, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "error=timeout";
            }
            if (process.exitValue() == 0) return "ok";
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("Permission denied")) return "error=magisk_permission_required";
                }
            }
            return switch (process.exitValue()) {
                case 3 -> "error=module_unavailable";
                case 13 -> "error=magisk_permission_required";
                default -> "error=root_command_failed";
            };
        } catch (Exception e) {
            return "error=root_unavailable";
        } finally {
            if (process != null) process.destroy();
        }
    }
}
