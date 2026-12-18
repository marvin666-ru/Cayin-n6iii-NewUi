package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.Intent;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;

final class DeviceStatus {
    private DeviceStatus() {}

    static final class Space {
        final String name;
        final long total, used, available;

        Space(String name, long total, long used, long available) {
            this.name = name;
            this.total = total;
            this.used = used;
            this.available = available;
        }

        int usedPercent() { return (int) Math.round(100.0 * used / total); }
        String shortLabel() { return gib(used) + " / " + gib(total) + UiText.get(R.string.hifi_gib_fd6e58); }
    }

    static Space internal(Context context) {
        return space(UiText.get(R.string.hifi_internal_storage_529616), context.getFilesDir());
    }

    static List<Space> removable(Context context) {
        ArrayList<Space> volumes = new ArrayList<>();
        StorageManager manager = context.getSystemService(StorageManager.class);
        if (manager == null) return volumes;
        for (StorageVolume volume : manager.getStorageVolumes()) {
            if (volume.isPrimary() || !volume.isRemovable()) continue;
            String state = volume.getState();
            if (!Environment.MEDIA_MOUNTED.equals(state) && !Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)) continue;
            String description = volume.getDescription(context);
            String name = description.toLowerCase(java.util.Locale.ROOT).contains("usb") ? description : "microSD";
            Space space = space(name, volume.getDirectory());
            if (space != null) volumes.add(space);
        }
        return volumes;
    }

    private static Space space(String name, File path) {
        if (path == null) return null;
        try {
            StatFs stats = new StatFs(path.getAbsolutePath());
            long total = stats.getTotalBytes();
            if (total <= 0) return null;
            return new Space(name, total, Math.max(0, total - stats.getFreeBytes()), stats.getAvailableBytes());
        } catch (IllegalArgumentException | SecurityException ignored) {
            return null;
        }
    }

    static String gib(long bytes) {
        NumberFormat format = NumberFormat.getNumberInstance(java.util.Locale.getDefault());
        format.setMinimumFractionDigits(1);
        format.setMaximumFractionDigits(1);
        return format.format(bytes / 1073741824d);
    }

    static final class Battery {
        final int percent, state, plugged;

        Battery(Intent intent) {
            int level = intent == null ? -1 : intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent == null ? 0 : intent.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
            percent = level >= 0 && scale > 0 ? Math.min(100, Math.round(100f * level / scale)) : -1;
            state = intent == null ? BatteryManager.BATTERY_STATUS_UNKNOWN
                    : intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
            plugged = intent == null ? 0 : intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        }

        String level() { return percent < 0 ? "—" : percent + "%"; }

        String source() {
            if ((plugged & BatteryManager.BATTERY_PLUGGED_USB) != 0) return "USB";
            if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) return UiText.get(R.string.hifi_ac_adapter_11d3e8);
            if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) return UiText.get(R.string.hifi_wireless_charging_e0f54c);
            return plugged == 0 ? UiText.get(R.string.hifi_on_battery_1b1b67) : UiText.get(R.string.hifi_external_power_e9af00);
        }

        String status() {
            return switch (state) {
                case BatteryManager.BATTERY_STATUS_CHARGING -> UiText.get(R.string.hifi_charging_f14ddc);
                case BatteryManager.BATTERY_STATUS_FULL -> UiText.get(R.string.hifi_charged_51224f);
                case BatteryManager.BATTERY_STATUS_DISCHARGING -> UiText.get(R.string.hifi_discharging_a36c90);
                case BatteryManager.BATTERY_STATUS_NOT_CHARGING -> UiText.get(R.string.hifi_charging_paused_16c346);
                default -> UiText.get(R.string.hifi_no_data_768485);
            };
        }

        String summary() { return level() + (percent >= 0 && plugged != 0 ? " · " + source() : ""); }
    }
}
