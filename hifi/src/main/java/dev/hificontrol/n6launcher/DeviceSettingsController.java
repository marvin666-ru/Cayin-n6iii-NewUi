package dev.hificontrol.n6launcher;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Handler;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Owns serialized hardware operations and their UI delivery lifetime. */
final class DeviceSettingsController implements AutoCloseable {
    private final Context context;
    private final Handler ui;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    DeviceSettingsController(Context context, Handler ui) {
        this.context = context.getApplicationContext(); this.ui = new Handler(ui.getLooper());
    }
    synchronized void execute(Runnable action) {
        if (closed) return;
        worker.execute(() -> { if (!closed) action.run(); });
    }
    void deliver(Runnable action) { if (!closed) ui.post(() -> { if (!closed) action.run(); }); }
    private <T> void request(Callable<T> read, Consumer<T> done) {
        execute(() -> {
            try { T value = read.call(); deliver(() -> done.accept(value)); }
            catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                android.util.Log.w("HiFiSettings", "Device operation failed", e);
            }
        });
    }
    void loadWifi(boolean refresh, Consumer<WifiBridge.Snapshot> done) {
        request(() -> WifiBridge.load(context, refresh), done);
    }
    void connectWifi(WifiBridge.Network network, String password, Consumer<WifiBridge.Snapshot> done) {
        request(() -> {
            if (!WifiBridge.connect(context, network, password)) return null;
            WifiBridge.Snapshot snapshot = null;
            for (int attempt = 0; attempt < 10; attempt++) {
                Thread.sleep(1000);
                snapshot = WifiBridge.load(context, false);
                if (network.ssid.equals(snapshot.connected)) break;
            }
            return snapshot;
        }, done);
    }
    void wifiEnabled(boolean enabled, Consumer<Boolean> done) {
        request(() -> WifiBridge.setEnabled(context, enabled), done);
    }
    void bluetoothMode(Consumer<Boolean> done) { request(BluetoothBridge::sinkMode, done); }
    void bluetoothMode(boolean sink, boolean enabled, Consumer<Boolean> done) {
        request(() -> BluetoothBridge.sinkMode(sink, enabled), done);
    }
    void bluetoothEnabled(boolean enabled, Consumer<Boolean> done) {
        request(() -> BluetoothBridge.enabled(enabled), done);
    }
    void usb(String action, boolean legacy, Consumer<UsbMassStorageBridge.Result> done) {
        request(() -> legacy ? UsbMassStorageBridge.executeLegacy(context, action)
                : UsbMassStorageBridge.execute(context, action), done);
    }
    void audio(String setting, String value, boolean preout, Consumer<String> done) {
        request(() -> RootBridge.audio(setting, value, preout), done);
    }
    void wheelMode(Consumer<Integer> done) { request(WheelIndicator::readMode, done); }
    @Override public synchronized void close() {
        closed = true; ui.removeCallbacksAndMessages(null); worker.shutdownNow();
    }
}
