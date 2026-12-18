package dev.hificontrol.n6launcher;

import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public abstract class CayinQuickTile extends TileService {
    private static final ExecutorService COMMANDS = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean listening;
    private boolean pending;
    private final ContentObserver peqObserver = new ContentObserver(ui) {
        @Override public void onChange(boolean selfChange) { refresh(); }
    };

    abstract boolean enabled();
    abstract boolean change(boolean enable);
    boolean available() { return true; }

    @Override public void onStartListening() {
        super.onStartListening();
        if (!listening) {
            getContentResolver().registerContentObserver(CayinPeq.enabledUri(), false, peqObserver);
            listening = true;
        }
        refresh();
    }

    @Override public void onStopListening() {
        if (listening) {
            getContentResolver().unregisterContentObserver(peqObserver);
            listening = false;
        }
        super.onStopListening();
    }

    @Override public void onClick() {
        super.onClick();
        if (pending) return;
        if (!available()) {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                android.app.PendingIntent launch = android.app.PendingIntent.getActivity(this, 0,
                        CayinTileSettings.launch(this), android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(launch);
            } else {
                openLegacySettings();
            }
            return;
        }
        boolean target = !enabled();
        pending = true;
        COMMANDS.execute(() -> {
            boolean success;
            try { success = change(target); }
            catch (RuntimeException e) { success = false; }
            boolean result = success;
            ui.post(() -> {
                if (result) waitForState(target, 20);
                else finishChange(false);
            });
        });
    }

    // PendingIntent overload starts at API 34. Android 12 requires this legacy tile contract.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void openLegacySettings() {
        startActivityAndCollapse(CayinTileSettings.launch(this));
    }

    private void waitForState(boolean target, int remaining) {
        if (enabled() == target) finishChange(true);
        else if (remaining == 0) finishChange(false);
        else ui.postDelayed(() -> waitForState(target, remaining - 1), 250);
    }

    private void finishChange(boolean success) {
        pending = false;
        refresh();
        if (!success && listening) Toast.makeText(this, UiText.get(R.string.hifi_could_not_change_setting_b3a75d), Toast.LENGTH_SHORT).show();
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null || !listening) return;
        boolean enabled = enabled();
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setSubtitle(enabled ? UiText.get(R.string.hifi_on_4d1d43) : UiText.get(R.string.hifi_off_20494f));
        tile.updateTile();
    }

    public static final class Peq extends CayinQuickTile {
        @Override boolean enabled() { return CayinPeq.enabled(this); }
        @Override boolean available() { return CayinPeq.canEdit(this); }
        @Override boolean change(boolean enable) {
            CayinPeq.setEnabled(this, CayinPeq.load(this), enable);
            return true;
        }
    }
}
