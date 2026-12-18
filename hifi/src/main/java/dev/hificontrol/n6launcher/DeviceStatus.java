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
        String shortLabel() { return gib(used) + " / " + gib(total) + " ГиБ"; }
    }

    static Space internal(Context context) {
        return space("Внутренняя память", context.getFilesDir());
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
        NumberFormat format = NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("ru"));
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
            if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) return "Сетевой адаптер";
            if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) return "Беспроводная зарядка";
            return plugged == 0 ? "От батареи" : "Внешнее питание";
        }

        String status() {
            return switch (state) {
                case BatteryManager.BATTERY_STATUS_CHARGING -> "Заряжается";
                case BatteryManager.BATTERY_STATUS_FULL -> "Заряжена";
                case BatteryManager.BATTERY_STATUS_DISCHARGING -> "Разряжается";
                case BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Пауза зарядки";
                default -> "Нет данных";
            };
        }

        String summary() { return level() + (percent >= 0 && plugged != 0 ? " · " + source() : ""); }
    }
}
