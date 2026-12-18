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
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Per-Activity settings UI and interactions; hardware work stays in DeviceSettingsController. */
final class SettingsScreenController {
    private final MainActivity host;
    SettingsScreenController(MainActivity host) {
        this.host = host;
        volumeRefresh = new Runnable() {
            @Override public void run() {
                if (!shouldRefreshVolume()) return;
                updateVolumeControls();
                host.uiHandler.postDelayed(this, 250);
            }
        };
        wheelWakeReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (host.prefs.getInt(WheelIndicator.MODE_KEY, WheelIndicator.UNKNOWN) == WheelIndicator.FIXED)
                    restoreWheelIndicator();
            }
        };
        quickWifiReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                refreshQuickControls();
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
                    else refreshQuickControls();
                }
            }
        };
    }

    private static final String DAC_KEY = "vendor.audio.hiby.hw.R2R_mode";

    private static final String GAIN_KEY = "vendor.audio.hiby.hw.gain";

    private static final String[] DAC_VALUES = {"pcm", "dsd", "auto"};

    private static String[] dacLabels() { return new String[] {"R-2R", "1 Bit", UiText.get(R.string.hifi_auto_8dca2f)}; }

    private static final String[] GAIN_VALUES = {"low", "middle", "high"}, GAIN_LABELS = {"LdB", "MdB", "HdB"};

    final Runnable volumeRefresh;

    TextView quickWifi, quickBluetooth, quickPeq, drawerPeq, drawerDac, quickAudio;

    TextView wheelSummary, wheelModeView;

    private int wheelSystemMode = WheelIndicator.UNKNOWN;

    private boolean wheelBusy, wheelReading;

    final BroadcastReceiver wheelWakeReceiver;

    TextView storageSummary, usbStorageSummary, batterySummary;

    private String usbStorageState = "unknown", usbStorageError = "";

    private boolean usbStorageBusy, usbStorageChecking;

    private String usbMode = "unknown", usbPort = "unknown", usbControlError = "";

    private boolean usbDebugEnabled, usbControlBusy, usbControlChecking;

    BatterySettingsContent batteryContent;

    DeviceStatus.Battery batteryStatus = new DeviceStatus.Battery(null);

    final BroadcastReceiver deviceBatteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            batteryStatus = new DeviceStatus.Battery(intent);
            refreshBatteryViews();
        }
    };

    final android.database.ContentObserver quickPeqObserver = new android.database.ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { refreshQuickControls(); }
    };

    final BroadcastReceiver quickWifiReceiver;

    TextView volumeValueView;

    SeekBar volumeView;

    PopupWindow compactVolumePopup;

    CompactVolumePanel compactVolumePanel;

    final Runnable hideCompactVolume = () -> {
        if (compactVolumePopup != null) compactVolumePopup.dismiss();
    };

    private int selectedPeqBand;

    private ArrayList<WifiBridge.Network> wifiNetworks = new ArrayList<>();

    private String wifiConnected = "", wifiError = "";

    private boolean wifiLoading;

    private final LinkedHashMap<String, BluetoothDevice> bluetoothDevices = new LinkedHashMap<>();

    private boolean bluetoothScanning, bluetoothSinkMode;

    final BroadcastReceiver bluetoothReceiver;

    private String dlnaDefaultVolumeLabel() {
        int level = host.prefs.getInt("dlna_default_volume", -1);
        return level < 0 ? UiText.get(R.string.hifi_do_not_set_6058dd) : level + " / 100";
    }

    private void showDlnaDefaultVolume() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_initial_dlna_volume_001490));
        TextView hint = host.addText(body,
                UiText.get(R.string.hifi_applied_before_the_first_playback_on_a_new_output_if_the_device_s_a552dc),
                14, host.palette.muted, false, 4, 12);
        hint.setPadding(host.dp(10), 0, host.dp(10), 0);
        int saved = host.prefs.getInt("dlna_default_volume", -1);
        SeekBar slider = new SeekBar(host);
        slider.setMax(100);
        slider.setProgress(saved < 0 ? 30 : saved);
        host.tintSlider(slider);
        TextView value = host.addText(body, UiText.format(R.string.hifi_volume_fraction, slider.getProgress(), 100), 16, host.palette.text, true, 6, 2);
        value.setPadding(host.dp(10), 0, host.dp(10), 0);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int level, boolean fromUser) {
                value.setText(UiText.format(R.string.hifi_volume_fraction, level, 100));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        body.addView(slider, new LinearLayout.LayoutParams(-1, host.dp(45)));
        host.menuUi.menuOption(body, UiText.get(R.string.hifi_save_b4d30c), LibraryIconView.CHECK, false, () -> {
            host.prefs.edit().putInt("dlna_default_volume", slider.getProgress()).apply();
            dialog.dismiss();
            if (host.navigation.page() == AUDIO) host.renderPreservingScroll();
        });
        host.menuUi.menuOption(body, UiText.get(R.string.hifi_do_not_set_6058dd), -1, saved < 0, () -> {
            host.prefs.edit().remove("dlna_default_volume").apply();
            dialog.dismiss();
            if (host.navigation.page() == AUDIO) host.renderPreservingScroll();
        });
        host.menuUi.showMenuSheet(dialog, body);
    }

    boolean isWifiEnabled() {
        WifiManager wifi = (WifiManager) host.getApplicationContext().getSystemService(WIFI_SERVICE);
        return wifi != null && wifi.isWifiEnabled();
    }

    private boolean isBluetoothEnabled() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try { return adapter != null && adapter.isEnabled(); }
        catch (SecurityException e) { return false; }
    }

    void refreshQuickControls() {
        if (quickWifi != null) host.setTextIfChanged(quickWifi, wifiStatus());
        if (quickBluetooth != null) host.setTextIfChanged(quickBluetooth, bluetoothStatus());
        if (quickPeq != null) host.setTextIfChanged(quickPeq, peqStatus());
        if (quickAudio != null) host.setTextIfChanged(quickAudio, audioStatus());
        if (drawerPeq != null) host.setTextIfChanged(drawerPeq, peqStatus());
        if (drawerDac != null) host.setTextIfChanged(drawerDac, dacLabel());
    }

    private String wifiStatus() {
        if (!isWifiEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return wifiConnected.isEmpty() ? UiText.get(R.string.hifi_on_e27b7a) : wifiConnected;
    }

    private String bluetoothStatus() {
        if (!hasBluetoothPermission()) return UiText.get(R.string.hifi_no_access_28e033);
        if (!isBluetoothEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return bluetoothSinkMode ? UiText.get(R.string.hifi_audio_receiver_214cf9) : UiText.get(R.string.hifi_audio_transmitter_0992b8);
    }

    String peqStatus() { return CayinPeq.enabled(host) ? UiText.get(R.string.hifi_on_e27b7a) : UiText.get(R.string.hifi_off_3c151f); }

    String phoneStatus() {
        if (!RemoteBluetooth.enabled(host)) return UiText.get(R.string.hifi_off_3c151f);
        return isBluetoothEnabled() ? UiText.get(R.string.hifi_on_e27b7a) : UiText.get(R.string.hifi_waiting_for_bluetooth_99cf3f);
    }

    String dacLabel() { return audioChoice(audioGlobal(DAC_KEY, "auto"), DAC_VALUES, dacLabels()); }

    private String audioStatus() {
        return dacLabel() + " · " + audioChoice(audioGlobal(GAIN_KEY, "middle"), GAIN_VALUES, GAIN_LABELS);
    }

    void chooseDacMode() {
        selectAudio(UiText.get(R.string.hifi_dac_mode_4c955c), "dac", audioGlobal(DAC_KEY, "auto"), DAC_VALUES, dacLabels());
    }

    void refreshNetworkSummary() {
        host.deviceSettings.execute(() -> {
            String network = isWifiEnabled() ? WifiBridge.connectedNetwork(host) : "";
            boolean sink = BluetoothBridge.sinkMode();
            host.deviceSettings.deliver(() -> {
                if (host.isDestroyed()) return;
                if (host.navigation.page() != WIFI && network != null) wifiConnected = network;
                bluetoothSinkMode = sink;
                refreshQuickControls();
            });
        });
    }

    void showQuick() {
        host.backHeader(UiText.get(R.string.hifi_settings_985b5e));
        SettingsHomeContent.State state = new SettingsHomeContent.State();
        state.audio = audioStatus();
        state.peq = peqStatus();
        state.source = host.shellScreen.preferredMiniPlayer.isEmpty() ? UiText.get(R.string.hifi_automatic_353cf5)
                : host.getPackageName().equals(host.shellScreen.preferredMiniPlayer) ? UiText.get(R.string.hifi_built_in_a6a384) : host.shellScreen.preferredMiniPlayerLabel;
        state.usbStorage = usbStorageLabel();
        state.wifi = wifiStatus();
        state.bluetooth = bluetoothStatus();
        state.phone = phoneStatus();
        int brightness = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        state.display = Math.round(brightness * 100f / 255) + "%";
        DeviceStatus.Space internal = DeviceStatus.internal(host);
        state.storage = internal == null ? "—" : internal.shortLabel();
        state.battery = batteryStatus.summary();
        SettingsHomeContent home = new SettingsHomeContent(host, host.palette, state,
                new SettingsHomeContent.Actions() {
                    @Override public void open(int target) {
                        if (target == SettingsHomeContent.AUDIO) {
                            host.playbackScreen.audioOpenedFromPlayer = false;
                            host.shellScreen.openSettingsPage(AUDIO);
                        } else if (target == SettingsHomeContent.PEQ) host.shellScreen.openSettingsPage(PEQ);
                        else if (target == SettingsHomeContent.SOURCE) host.shellScreen.openSettingsPage(EXTERNAL_PLAYERS);
                        else if (target == SettingsHomeContent.WIFI) host.shellScreen.openSettingsPage(WIFI);
                        else if (target == SettingsHomeContent.BLUETOOTH) host.shellScreen.openSettingsPage(BLUETOOTH);
                        else if (target == SettingsHomeContent.PHONE) host.shellScreen.openSettingsPage(PHONE_CONTROL);
                        else if (target == SettingsHomeContent.DISPLAY) host.shellScreen.openSettingsPage(DISPLAY);
                        else if (target == SettingsHomeContent.STORAGE) host.shellScreen.openSettingsPage(STORAGE);
                        else if (target == SettingsHomeContent.BATTERY) host.shellScreen.openSettingsPage(BATTERY);
                        else if (target == SettingsHomeContent.USB_STORAGE) host.shellScreen.openSettingsPage(USB_STORAGE);
                    }
                    @Override public void openSystem(String action) { host.openDeviceSettings(action); }
                });
        host.content.addView(home, new LinearLayout.LayoutParams(-1, -2));
        quickAudio = home.audioValue;
        quickPeq = home.peqValue;
        quickWifi = home.wifiValue;
        quickBluetooth = home.bluetoothValue;
        storageSummary = home.storageValue;
        usbStorageSummary = home.usbStorageValue;
        batterySummary = home.batteryValue;
    }

    void showDisplaySettings() {
        host.backHeader(UiText.get(R.string.hifi_screen_c06234));
        int brightness = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        DisplaySettingsContent display = new DisplaySettingsContent(host, host.palette, brightness,
                hasWheelIndicator(), MusicLockActivity.enabled(host), value -> {
                    if (!requireSystemWrite()) return;
                    Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, value);
                }, () -> host.openDeviceSettings(Settings.ACTION_DISPLAY_SETTINGS),
                enabled -> MusicLockActivity.setEnabled(host, enabled));
        host.content.addView(display, new LinearLayout.LayoutParams(-1, -2));
    }

    boolean hasWheelIndicator() { return "N6iii".equalsIgnoreCase(Build.DEVICE); }

    private int wheelMode() { return host.prefs.getInt(WheelIndicator.MODE_KEY, wheelSystemMode); }

    private int wheelColor() { return host.prefs.getInt(WheelIndicator.COLOR_KEY, WheelIndicator.DEFAULT_COLOR); }

    private int wheelRgb() { return host.prefs.getInt(WheelIndicator.RGB_KEY, WheelIndicator.DEFAULT_RGB); }

    private String wheelModeLabel() {
        return switch (wheelMode()) {
            case WheelIndicator.AUTO -> UiText.get(R.string.hifi_auto_by_sample_rate_c56294);
            case WheelIndicator.FIXED -> UiText.get(R.string.hifi_fixed_color_64f880);
            case WheelIndicator.OFF -> UiText.get(R.string.hifi_off_3c151f);
            default -> UiText.get(R.string.hifi_no_data_768485);
        };
    }

    String wheelSummary() {
        return wheelMode() == WheelIndicator.FIXED
                ? WheelIndicator.colorLabel(wheelColor(), wheelRgb()) : wheelModeLabel();
    }

    private void readWheelMode() {
        if (host.prefs.contains(WheelIndicator.MODE_KEY) || wheelReading) return;
        wheelReading = true;
        host.deviceSettings.wheelMode(mode -> {
                wheelReading = false;
                if (host.isDestroyed()) return;
                wheelSystemMode = mode;
                if (wheelSummary != null) host.setTextIfChanged(wheelSummary, wheelSummary());
                if (wheelModeView != null) host.setTextIfChanged(wheelModeView, wheelModeLabel());
                    });
    }

    void restoreWheelIndicator() {
        if (!host.prefs.contains(WheelIndicator.MODE_KEY)) return;
        host.deviceSettings.execute(() -> {
            String result = WheelIndicator.apply(host.prefs.getInt(WheelIndicator.MODE_KEY, WheelIndicator.UNKNOWN),
                    wheelColor(), wheelRgb());
            if (!"ok".equals(result)) android.util.Log.w("HiFiWheelLight", "Restore failed: " + result);
        });
    }

    void showWheelLight() {
        host.backHeader(UiText.get(R.string.hifi_volume_wheel_light_29cb04));
        WheelLightContent wheel = new WheelLightContent(host, host.palette, wheelModeLabel(),
                wheelMode() == WheelIndicator.FIXED,
                WheelIndicator.colorLabel(wheelColor(), wheelRgb()),
                wheelMode() == WheelIndicator.AUTO,
                this::chooseWheelMode, this::chooseWheelColor);
        wheelModeView = wheel.modeView;
        host.content.addView(wheel, new LinearLayout.LayoutParams(-1, -2));
        readWheelMode();
    }

    private void chooseWheelMode() {
        int[] modes = {WheelIndicator.AUTO, WheelIndicator.FIXED, WheelIndicator.OFF};
        int selected = -1;
        for (int i = 0; i < modes.length; i++) if (modes[i] == wheelMode()) selected = i;
        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_light_mode_0bf899), new String[]{UiText.get(R.string.hifi_auto_by_sample_rate_c56294), UiText.get(R.string.hifi_fixed_color_64f880), UiText.get(R.string.hifi_off_3c151f)},
                selected, which -> {
                    int mode = modes[which];
                    if (mode == WheelIndicator.FIXED) chooseWheelColor();
                    else applyWheelMode(mode, wheelColor(), wheelRgb());
                });
    }

    private void chooseWheelColor() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_light_color_06984c));
        for (int i = 0; i < WheelIndicator.PRESETS.length; i++) {
            int preset = WheelIndicator.PRESETS[i];
            LinearLayout option = host.menuUi.menuOption(body, WheelIndicator.names()[i], -1,
                    wheelMode() == WheelIndicator.FIXED && wheelColor() == preset, () -> {
                        dialog.dismiss();
                        applyWheelMode(WheelIndicator.FIXED, preset, wheelRgb());
                    });
            View swatch = new View(host);
            swatch.setBackground(host.rounded(WheelIndicator.SWATCHES[i], 11));
            swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(host.dp(22), host.dp(22));
            size.rightMargin = host.dp(12);
            option.addView(swatch, 0, size);
        }
        String custom = wheelColor() == WheelIndicator.CUSTOM ? UiText.get(R.string.hifi_custom_rgb_da0249) + WheelIndicator.hex(wheelRgb()) : UiText.get(R.string.hifi_custom_rgb_683a71);
        host.menuUi.menuOption(body, custom, LibraryIconView.SETTINGS,
                wheelMode() == WheelIndicator.FIXED && wheelColor() == WheelIndicator.CUSTOM, () -> {
                    dialog.dismiss();
                    chooseCustomWheelColor();
                });
        host.menuUi.showMenuSheet(dialog, body);
    }

    private void chooseCustomWheelColor() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_custom_rgb_color_c95671));
        EditText hex = new EditText(host);
        hex.setSingleLine(true);
        hex.setHint("#RRGGBB");
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(7)});
        hex.setText(WheelIndicator.hex(wheelRgb()));
        host.menuUi.addMenuInput(body, hex);
        View swatch = new View(host);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, host.dp(36));
        size.setMargins(host.dp(10), 0, host.dp(10), host.dp(5));
        body.addView(swatch, size);
        swatch.setBackground(host.rounded(0xff000000 | wheelRgb(), 8));
        hex.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                int rgb = parseWheelRgb(value.toString());
                if (rgb >= 0) swatch.setBackground(host.rounded(0xff000000 | rgb, 8));
            }
            @Override public void afterTextChanged(android.text.Editable editable) {}
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_apply_e15f96), () -> {
            int rgb = parseWheelRgb(hex.getText().toString());
            if (rgb <= 0) {
                hex.setError(rgb == 0 ? UiText.get(R.string.hifi_for_black_select_off_e000ab) : UiText.get(R.string.hifi_enter_six_hex_digits_775853));
                return;
            }
            dialog.dismiss();
            applyWheelMode(WheelIndicator.FIXED, WheelIndicator.CUSTOM, rgb);
        });
        host.menuUi.showMenuSheet(dialog, body);
    }

    private static int parseWheelRgb(String input) {
        String value = input.startsWith("#") ? input.substring(1) : input;
        if (!value.matches("[0-9a-fA-F]{6}")) return -1;
        return Integer.parseInt(value, 16);
    }

    private void applyWheelMode(int mode, int preset, int color) {
        if (wheelBusy) return;
        wheelBusy = true;
        int previousMode = wheelMode(), previousPreset = wheelColor(), previousRgb = wheelRgb();
        host.deviceSettings.execute(() -> {
            int restoreMode = previousMode == WheelIndicator.UNKNOWN ? WheelIndicator.readMode() : previousMode;
            String result = WheelIndicator.apply(mode, preset, color);
            if ("ok".equals(result)) {
                host.prefs.edit().putInt(WheelIndicator.MODE_KEY, mode).putInt(WheelIndicator.COLOR_KEY, preset)
                        .putInt(WheelIndicator.RGB_KEY, color).apply();
            } else if (restoreMode != WheelIndicator.UNKNOWN) {
                WheelIndicator.apply(restoreMode, previousPreset, previousRgb);
            }
            host.deviceSettings.deliver(() -> {
                wheelBusy = false;
                if (host.isDestroyed()) return;
                if (!"ok".equals(result)) {
                    host.message(UiText.get(R.string.hifi_could_not_change_wheel_light_check_root_access_in_magisk_d1bb06));
                } else if (host.navigation.page() == WHEEL_LIGHT || host.navigation.page() == DISPLAY) host.renderPreservingScroll();
            });
        });
    }

    void showPhoneControl() {
        host.backHeader(UiText.get(R.string.hifi_phone_control_d29960));
        PhoneControlContent phone = new PhoneControlContent(host, host.palette,
                RemoteBluetooth.enabled(host), bluetoothStatus(), enabled -> {
                    host.prefs.edit().putBoolean(RemoteBluetooth.ENABLED, enabled).apply();
                    if (host.playbackScreen.playerBinder != null) host.playbackScreen.playerBinder.refreshBluetoothRemote();
                    host.renderPreservingScroll();
                }, () -> host.shellScreen.openSettingsPage(BLUETOOTH));
        host.content.addView(phone, new LinearLayout.LayoutParams(-1, -2));
    }

    void refreshStorageSummary() {
        if (storageSummary == null) return;
        DeviceStatus.Space internal = DeviceStatus.internal(host);
        host.setTextIfChanged(storageSummary, internal == null ? "—" : internal.shortLabel());
    }

    void showStorageSettings() {
        host.backHeader(UiText.get(R.string.hifi_storage_f8f371));
        StorageSettingsContent storage = new StorageSettingsContent(host, host.palette,
                DeviceStatus.internal(host), DeviceStatus.removable(host),
                () -> host.openDeviceSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                () -> host.shellScreen.openSettingsPage(USB_STORAGE));
        host.content.addView(storage, new LinearLayout.LayoutParams(-1, -2));
    }

    private String usbStorageLabel() {
        if (usbStorageBusy) return UiText.get(R.string.hifi_switching_1cdccb);
        return switch (usbStorageState) {
            case "active" -> UiText.get(R.string.hifi_connected_to_mac_d74f5d);
            case "idle" -> UiText.get(R.string.hifi_available_to_player_ef28f5);
            case "recovery" -> UiText.get(R.string.hifi_recovery_needed_3051c8);
            case "no_card" -> UiText.get(R.string.hifi_no_card_3f6285);
            case "unmounted" -> UiText.get(R.string.hifi_not_mounted_8a83e7);
            default -> UiText.get(R.string.hifi_checking_638f80);
        };
    }

    private String usbStorageError(String code) {
        return switch (code) {
            case "root_required", "root_unavailable" -> UiText.get(R.string.hifi_allow_root_for_hi_fi_control_in_magisk_to_use_this_mode_30c53f);
            case "usb_disconnected" -> UiText.get(R.string.hifi_connect_the_player_to_your_mac_over_usb_dc61d9);
            case "card_busy" -> UiText.get(R.string.hifi_could_not_unmount_the_card_close_apps_using_microsd_a00ba9);
            case "card_unavailable", "no_card" -> UiText.get(R.string.hifi_microsd_unavailable_3ff87c);
            case "needs_recovery" -> UiText.get(R.string.hifi_check_and_return_the_card_to_the_player_first_37b109);
            case "unsupported" -> UiText.get(R.string.hifi_usb_mass_storage_is_unavailable_on_this_device_or_firmware_d8bcfc);
            case "usb_mode" -> UiText.get(R.string.hifi_could_not_select_usb_mode_fb5495);
            case "card_usb_mode" -> UiText.get(R.string.hifi_exit_usb_dac_mode_first_d71dd5);
            case "card_active" -> UiText.get(R.string.hifi_return_the_memory_card_to_the_player_first_a3b57c);
            case "usb_port" -> UiText.get(R.string.hifi_could_not_select_usb_port_mode_0ce4d3);
            case "usb_debug" -> UiText.get(R.string.hifi_could_not_switch_usb_debugging_c29a09);
            case "usb_switch" -> UiText.get(R.string.hifi_the_player_could_not_apply_usb_mode_d13945);
            case "card_mount" -> UiText.get(R.string.hifi_android_could_not_mount_the_card_check_its_state_481636);
            case "timeout" -> UiText.get(R.string.hifi_switching_is_taking_too_long_check_usb_status_a3d9c1);
            default -> UiText.get(R.string.hifi_could_not_switch_usb_mode_2a70d4) + code + ")";
        };
    }

    void refreshUsbStorageStatus() {
        if (usbStorageChecking || usbStorageBusy) return;
        usbStorageChecking = true;
        host.deviceSettings.usb("status", false, result -> {
                if (host.isDestroyed()) return;
                usbStorageChecking = false;
                if (result.success) {
                    usbStorageState = result.code;
                    usbStorageError = "";
                    if (host.navigation.page() == USB_STORAGE) host.renderPreservingScroll();
                    else if (usbStorageSummary != null) host.setTextIfChanged(usbStorageSummary, usbStorageLabel());
                } else if (host.navigation.page() == USB_STORAGE) {
                    usbStorageError = usbStorageError(result.code);
                    host.renderPreservingScroll();
                }
                    });
    }

    private void startUsbStorageAction(String action) {
        if (usbStorageBusy) return;
        usbStorageBusy = true;
        usbStorageError = "";
        if ("enable".equals(action) && host.playbackScreen.playerBinder != null) host.playbackScreen.playerBinder.prepareForUsbStorage();
        host.renderPreservingScroll();
        host.deviceSettings.usb(action, false, result -> {
                if (host.isDestroyed()) return;
                usbStorageBusy = false;
                if (result.success) {
                    usbStorageState = result.code;
                    usbStorageError = "";
                    if ("idle".equals(result.code)) host.libraryScreen.loadLibrary();
                } else {
                    usbStorageError = usbStorageError(result.code);
                }
                if (host.navigation.page() == USB_STORAGE || host.navigation.page() == QUICK) host.renderPreservingScroll();
                else if (usbStorageSummary != null) host.setTextIfChanged(usbStorageSummary, usbStorageLabel());
                    });
    }

    private void applyUsbControlState(String code) {
        String[] values = code.split("\\|", -1);
        if (values.length != 3) {
            usbControlError = UiText.get(R.string.hifi_could_not_read_usb_state_5fd2e8);
            return;
        }
        usbMode = values[0];
        usbPort = values[1];
        usbDebugEnabled = "1".equals(values[2]);
        usbControlError = "";
    }

    void refreshUsbControlStatus() {
        if (usbControlBusy || usbControlChecking) return;
        usbControlChecking = true;
        host.deviceSettings.usb("usb_status", false, result -> {
                if (host.isDestroyed()) return;
                usbControlChecking = false;
                if (result.success) applyUsbControlState(result.code);
                else usbControlError = usbStorageError(result.code);
                if (host.navigation.page() == USB_STORAGE) host.renderPreservingScroll();
                    });
    }

    private void startUsbControlAction(String action) {
        if (usbControlBusy || usbStorageBusy) return;
        boolean vendorAudioMode = "audio".equals(usbMode) || "audio_nopower".equals(usbMode);
        usbControlBusy = true;
        usbControlError = "";
        host.renderPreservingScroll();
        host.deviceSettings.usb(action, vendorAudioMode, result -> {
                if (host.isDestroyed()) return;
                usbControlBusy = false;
                if (result.success) applyUsbControlState(result.code);
                else usbControlError = usbStorageError(result.code);
                if (host.navigation.page() == USB_STORAGE) host.renderPreservingScroll();
                    });
    }

    private void chooseUsbMode() {
        String[] labels = {UiText.get(R.string.hifi_file_transfer_11a848), UiText.get(R.string.hifi_usb_dac_with_charging_ed0e96), UiText.get(R.string.hifi_usb_dac_without_charging_55b0f8), UiText.get(R.string.hifi_no_data_transfer_91bc79)};
        String[] actions = {"usb_mode_mtp", "usb_mode_audio", "usb_mode_audio_nopower", "usb_mode_charging"};
        String[] modes = {"mtp", "audio", "audio_nopower", "charging"};
        int selected = java.util.Arrays.asList(modes).indexOf(usbMode);
        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_usb_mode_68ff4b), labels, selected,
                choice -> startUsbControlAction(actions[choice]));
    }

    private void chooseUsbPort() {
        String[] labels = {UiText.get(R.string.hifi_automatic_353cf5), "OTG", UiText.get(R.string.hifi_device_dba20a)};
        String[] actions = {"usb_port_dual", "usb_port_source", "usb_port_sink"};
        String[] ports = {"dual", "source", "sink"};
        int selected = java.util.Arrays.asList(ports).indexOf(usbPort);
        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_usb_port_mode_d5e9a8), labels, selected,
                choice -> startUsbControlAction(actions[choice]));
    }

    void showUsbStorageSettings() {
        host.backHeader("USB");
        UsbStorageSettingsContent pageContent = new UsbStorageSettingsContent(host, host.palette,
                usbStorageState, usbStorageBusy, usbStorageError, usbMode, usbPort,
                usbDebugEnabled, usbControlBusy, usbControlError,
                new UsbStorageSettingsContent.Actions() {
                    @Override public void chooseMode() { chooseUsbMode(); }
                    @Override public void choosePort() { chooseUsbPort(); }
                    @Override public void setDebug(boolean enabled) {
                        startUsbControlAction(enabled ? "usb_debug_on" : "usb_debug_off");
                    }
                    @Override public void enable() { startUsbStorageAction("enable"); }
                    @Override public void disable() {
                        host.menuUi.confirmMenuAction(UiText.get(R.string.hifi_return_card_to_player_666e5b),
                                UiText.get(R.string.hifi_eject_musiccard_in_finder_on_your_mac_first_to_finish_writing_fil_1cb814),
                                UiText.get(R.string.hifi_card_ejected_return_c2c151), () -> startUsbStorageAction("disable"));
                    }
                    @Override public void recover() { startUsbStorageAction("recover"); }
                    @Override public void scanLibrary() { host.libraryScreen.openLibraryScanDialog(); }
                });
        host.content.addView(pageContent, new LinearLayout.LayoutParams(-1, -2));
    }

    void showBatterySettings() {
        host.backHeader(UiText.get(R.string.hifi_battery_4ce398));
        batteryContent = new BatterySettingsContent(host, host.palette, batteryStatus);
        host.content.addView(batteryContent, new LinearLayout.LayoutParams(-1, -2));
    }

    private void refreshBatteryViews() {
        if (batterySummary != null) host.setTextIfChanged(batterySummary, batteryStatus.summary());
        if (batteryContent != null) batteryContent.update(batteryStatus);
    }

    private boolean shouldRefreshVolume() {
        return host.activityVisible && volumeView != null;
    }

    void scheduleVolumeRefresh() {
        if (shouldRefreshVolume() && !host.uiHandler.hasCallbacks(volumeRefresh)) host.uiHandler.post(volumeRefresh);
    }

    void updateVolumeControls() {
        if (volumeView == null || volumeValueView == null) return;
        AudioManager audio = (AudioManager) host.getSystemService(AUDIO_SERVICE);
        int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (volumeView.getMax() != maximum) volumeView.setMax(maximum);
        if (!volumeView.isPressed() && volumeView.getProgress() != current)
            volumeView.setProgress(current);
        host.setTextIfChanged(volumeValueView, current + " / " + maximum);
    }

    private boolean remoteVolumeSelected() {
        return host.playbackScreen.selectedOutputRemote && host.playbackScreen.playerBinder != null;
    }

    void updateCompactVolume() {
        if (compactVolumePanel == null) return;
        AudioManager audio = (AudioManager) host.getSystemService(AUDIO_SERVICE);
        boolean remote = remoteVolumeSelected();
        int maximum = remote ? 100 : audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = remote ? Math.max(0, host.playbackScreen.remoteOutputVolume)
                : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        compactVolumePanel.update(UiText.get(remote ? R.string.hifi_output_volume_e3cb3d
                : R.string.hifi_volume_77e13b), current, maximum);
    }

    private void adjustCompactVolume(int direction) {
        if (remoteVolumeSelected()) {
            int value = Math.max(0, Math.min(100, host.playbackScreen.remoteOutputVolume + direction * 2));
            host.playbackScreen.remoteOutputVolume = value;
            host.playbackScreen.playerBinder.setOutputVolume(value);
        } else {
            AudioManager audio = (AudioManager) host.getSystemService(AUDIO_SERVICE);
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    direction > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
            updateVolumeControls();
        }
        updateCompactVolume();
        scheduleCompactVolumeHide();
    }

    private void scheduleCompactVolumeHide() {
        host.uiHandler.removeCallbacks(hideCompactVolume);
        host.uiHandler.postDelayed(hideCompactVolume, 1800);
    }

    void showCompactVolume() {
        if (remoteVolumeSelected()) host.playbackScreen.playerBinder.refreshOutputVolume();
        if (compactVolumePopup == null) {
            compactVolumePanel = new CompactVolumePanel(host, host.palette,
                    () -> adjustCompactVolume(-1), () -> adjustCompactVolume(1));
            compactVolumePanel.slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    if (!fromUser) return;
                    if (!remoteVolumeSelected()) {
                        AudioManager audio = (AudioManager) host.getSystemService(AUDIO_SERVICE);
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                        updateVolumeControls();
                    }
                    compactVolumePanel.preview(value);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {
                    host.uiHandler.removeCallbacks(hideCompactVolume);
                }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    if (remoteVolumeSelected()) {
                        host.playbackScreen.remoteOutputVolume = bar.getProgress();
                        host.playbackScreen.playerBinder.setOutputVolume(bar.getProgress());
                    }
                    scheduleCompactVolumeHide();
                }
            });
            compactVolumePopup = new PopupWindow(compactVolumePanel,
                    host.getResources().getDisplayMetrics().widthPixels - host.dp(32), -2, false);
            compactVolumePopup.setBackgroundDrawable(new ColorDrawable(0x00000000));
            compactVolumePopup.setElevation(host.dp(12));
            compactVolumePopup.setOutsideTouchable(true);
            compactVolumePopup.setOnDismissListener(() -> {
                host.uiHandler.removeCallbacks(hideCompactVolume);
                compactVolumePopup = null;
                compactVolumePanel = null;
            });
        }
        updateCompactVolume();
        if (!compactVolumePopup.isShowing())
            compactVolumePopup.showAtLocation(host.root, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, host.dp(48));
        scheduleCompactVolumeHide();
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
                bluetoothSinkMode, phoneStatus(), bluetoothScanning, paired, available,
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
                else refreshQuickControls();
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
        if (host.isFinishing() || host.isDestroyed()) return;
        if (host.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
                || host.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.DISCOVERABLE_PERMISSION);
            return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled()) {
            Intent request = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            request.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 0);
            try { host.startActivity(request); }
            catch (RuntimeException e) {
                host.message(UiText.get(R.string.hifi_could_not_enable_bluetooth_visibility_376656));
            }
        } else if (attemptsLeft > 0) {
            host.uiHandler.postDelayed(() -> requestBluetoothDiscoverable(attemptsLeft - 1), 250);
        }
    }

    private void toggleBluetooth(boolean enabled) {
        host.deviceSettings.bluetoothEnabled(enabled, success -> {
                if (!success) host.message(UiText.get(R.string.hifi_could_not_switch_bluetooth_c3060b));
                else awaitBluetoothState(enabled, 20);
                    });
    }

    private void awaitBluetoothState(boolean enabled, int attemptsLeft) {
        if (host.isFinishing() || host.isDestroyed()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled() == enabled) {
            if (enabled) refreshBluetoothDevices();
            if (host.navigation.page() == BLUETOOTH) host.render();
        } else if (attemptsLeft > 0) {
            host.uiHandler.postDelayed(() -> awaitBluetoothState(enabled, attemptsLeft - 1), 250);
        } else {
            host.message(UiText.get(R.string.hifi_bluetooth_did_not_reach_the_requested_state_e72a90));
            if (host.navigation.page() == BLUETOOTH) host.render();
        }
    }

    void showAudioSettings() {
        host.backHeader(UiText.get(R.string.hifi_audio_path_f6fa2a));
        String gain = audioGlobal(GAIN_KEY, "middle");
        String dsd = audioGlobal("vendor.audio.hiby.hw.dsd_filter", "dsd_high");
        String[] filters = {"dsd_low", "dsd_middle", "dsd_high"};
        String[] filterLabels = {"DSD LOW", "DSD MIDDLE", "DSD HIGH"};
        String knob = audioGlobal("is_Knnob_reserve_on", "off");
        String mqa = audioGlobal("mqa_function", "on");
        String maxKey = "yes".equals(Settings.Global.getString(host.getContentResolver(), "current_out_put_is_preout")) ?
                "max_volume_value_preout" : "max_volume_value";
        AudioSettingsContent.State state = new AudioSettingsContent.State();
        state.dac = dacLabel();
        state.gain = audioChoice(gain, GAIN_VALUES, GAIN_LABELS);
        state.dsd = audioChoice(dsd, filters, filterLabels);
        state.balance = Math.max(-20, Math.min(20,
                Settings.Global.getInt(host.getContentResolver(), "vendor.audio.hiby.hw.lrbalance", 0)));
        state.maximum = Math.max(0, Math.min(100, Settings.System.getInt(host.getContentResolver(), maxKey, 100)));
        state.dlnaVolume = dlnaDefaultVolumeLabel();
        state.showWheel = hasWheelIndicator();
        state.wheel = wheelSummary();
        state.knob = "on".equals(knob) ? UiText.get(R.string.hifi_counterclockwise_f827dc) : UiText.get(R.string.hifi_clockwise_aea6e5);
        state.mqa = "on".equals(mqa) ? UiText.get(R.string.hifi_enabled_0b8162) : UiText.get(R.string.hifi_disabled_5a577d);
        state.peq = peqStatus();
        AudioSettingsContent audio = new AudioSettingsContent(host, host.palette, state,
                new AudioSettingsContent.Actions() {
                    @Override public void selectDac() { chooseDacMode(); }
                    @Override public void selectGain() {
                        selectAudio("Gain", "gain", gain, GAIN_VALUES, GAIN_LABELS);
                    }
                    @Override public void selectDsd() {
                        selectAudio(UiText.get(R.string.hifi_dsd_filter_022fb5), "dsd_filter", dsd, filters, filterLabels);
                    }
                    @Override public void setBalance(int value) {
                        applyAudio("balance", String.valueOf(value));
                    }
                    @Override public void setMaximum(int value) {
                        if (!requireSystemWrite()) return;
                        Settings.System.putInt(host.getContentResolver(), maxKey, value);
                        AudioManager manager = (AudioManager) host.getSystemService(AUDIO_SERVICE);
                        if (manager.getStreamVolume(AudioManager.STREAM_MUSIC) > value)
                            manager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                    }
                    @Override public void selectDlnaVolume() { showDlnaDefaultVolume(); }
                    @Override public void selectKnob() {
                        selectAudio(UiText.get(R.string.hifi_wheel_direction_ea05e9), "knob", knob,
                                new String[]{"off", "on"},
                                new String[]{UiText.get(R.string.hifi_clockwise_5f5705), UiText.get(R.string.hifi_counterclockwise_f7d4e0)});
                    }
                    @Override public void selectMqa() {
                        selectAudio(UiText.get(R.string.hifi_mqa_decoder_956863), "mqa", mqa,
                                new String[]{"off", "on"}, new String[]{UiText.get(R.string.hifi_disabled_5a577d), UiText.get(R.string.hifi_enabled_0b8162)});
                    }
                    @Override public void openWheelLight() { host.shellScreen.openSettingsPage(WHEEL_LIGHT); }
                    @Override public void openPeq() { host.shellScreen.openSettingsPage(PEQ); }
                });
        host.content.addView(audio, new LinearLayout.LayoutParams(-1, -2));
        wheelSummary = audio.wheelValue;
        if (state.showWheel) readWheelMode();
        volumeValueView = audio.volumeValue;
        volumeView = audio.volume;
        updateVolumeControls();
    }

    private String audioGlobal(String key, String fallback) {
        String value = Settings.Global.getString(host.getContentResolver(), key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private String audioChoice(String value, String[] values, String[] labels) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return labels[i];
        return value;
    }

    private void selectAudio(String title, String setting, String current, String[] values, String[] labels) {
        int selected = java.util.Arrays.asList(values).indexOf(current);
        host.menuUi.showMenuChoices(title, labels, selected, which -> {
            if (!values[which].equals(current)) applyAudio(setting, values[which]);
        });
    }

    private void applyAudio(String setting, String value) {
        boolean preout = "yes".equals(Settings.Global.getString(host.getContentResolver(), "current_out_put_is_preout"));
        host.deviceSettings.audio(setting, value, preout, result -> {
                if (host.isFinishing()) return;
                if ("ok".equals(result)) {
                    if (host.navigation.page() == AUDIO) host.renderPreservingScroll();
                    else refreshQuickControls();
                } else if ("error=magisk_permission_required".equals(result)) {
                    host.message(UiText.get(R.string.hifi_allow_root_for_hi_fi_control_in_magisk_to_change_hardware_setting_d583c3));
                } else host.message(UiText.get(R.string.hifi_could_not_apply_parameter_58ee5b) + result);
                    });
    }

    private boolean requireSystemWrite() {
        if (Settings.System.canWrite(host)) return true;
        host.startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName())));
        host.message(UiText.get(R.string.hifi_allow_changes_to_system_settings_c5ba4e));
        return false;
    }

    void showPeqSettings() {
        host.backHeader(UiText.get(R.string.hifi_equalizer_352978));
        JSONObject data = CayinPeq.load(host);
        if (!CayinPeq.canEdit(host)) {
            host.action(host.content, UiText.get(R.string.hifi_allow_modifying_system_settings_c84fd5), this::requireSystemWrite, true, -1, 8);
            return;
        }
        PeqSettingsContent peq = new PeqSettingsContent(host, host.palette, data, selectedPeqBand,
                new PeqSettingsContent.Actions() {
                    @Override public void graphChanged(int index, JSONObject changed, boolean moved) {
                        selectedPeqBand = index;
                        if (moved) {
                            try { CayinPeq.saveBand(host, changed, index); }
                            catch (Exception e) { host.message(UiText.get(R.string.hifi_could_not_save_peq_band_79559c)); }
                        }
                        host.render();
                    }
                    @Override public void selectBand(int index) {
                        selectedPeqBand = index;
                        int scrollY = host.scrollView.getScrollY();
                        host.render();
                        ScrollView restored = host.scrollView;
                        restored.post(() -> restored.scrollTo(0, scrollY));
                    }
                    @Override public void chooseFilter(JSONObject current, JSONObject band, PeqGraphView graph) {
                        String[] filters = {"Low Shelf", "Peaking", "High Shelf"};
                        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_filter_type_5f6151), filters, band.optInt("filter", 1), which -> {
                            try {
                                band.put("filter", which);
                                CayinPeq.saveBand(host, current, selectedPeqBand);
                                graph.invalidate();
                            } catch (Exception e) { host.message(UiText.get(R.string.hifi_could_not_save_peq_parameter_bb97d9)); }
                            host.render();
                        });
                    }
                    @Override public void error(String text) { host.message(text); }
                });
        selectedPeqBand = peq.selectedBand;
        host.content.addView(peq, new LinearLayout.LayoutParams(-1, -2));
        JSONArray bands = data.optJSONArray("bands");
        if (bands != null && bands.length() > 0 && bands.optJSONObject(selectedPeqBand) != null)
            host.action(host.content, UiText.get(R.string.hifi_exact_band_values_89483e), () -> editPeqBand(data, selectedPeqBand), false, -1, 7);
    }

    private void editPeqBand(JSONObject data, int index) {
        JSONObject band = data.optJSONArray("bands").optJSONObject(index);
        if (band == null) return;
        Dialog dialog = new Dialog(host);
        LinearLayout form = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_band_78ed8a) + (index + 1));
        EditText freq = peqInput(form, UiText.get(R.string.hifi_frequency_hz_30_20000_4aac10), String.valueOf(band.optInt("freq", 1000)));
        EditText q = peqInput(form, "Q · 0,2–20", String.valueOf(band.optDouble("q", 0.2)));
        EditText gain = peqInput(form, UiText.get(R.string.hifi_gain_db_9_9_d156b4), String.valueOf(band.optDouble("gain", 0)));
        String[] filters = {"Low Shelf", "Peaking", "High Shelf"};
        int[] filter = {Math.max(0, Math.min(2, band.optInt("filter", 1)))};
        TextView filterLabel = host.text(UiText.format(R.string.hifi_filter_type_abf410, filters[filter[0]]), 15, host.palette.text, false);
        filterLabel.setPadding(host.dp(10), 0, host.dp(10), 0);
        filterLabel.setGravity(Gravity.CENTER_VERTICAL);
        filterLabel.setBackground(PlaybackDeck.flatKey(host.palette, host.dp(10)));
        form.addView(filterLabel, new LinearLayout.LayoutParams(-1, host.dp(48)));
        filterLabel.setOnClickListener(view -> host.menuUi.showMenuChoices(UiText.get(R.string.hifi_filter_type_5f6151), filters, filter[0], choice -> {
            filter[0] = choice;
            filterLabel.setText(UiText.format(R.string.hifi_filter_type_abf410, filters[choice]));
        }));
        CheckBox active = new CheckBox(host);
        active.setText(UiText.get(R.string.hifi_band_enabled_f6a993));
        active.setTextColor(host.palette.text);
        active.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{host.palette.accent, host.palette.muted}));
        active.setChecked(band.optInt("enable", 0) == 1);
        form.addView(active);
        host.menuUi.menuAction(form, UiText.get(R.string.hifi_save_b4d30c), () -> {
            try {
                double f = Double.parseDouble(freq.getText().toString().replace(',', '.'));
                double quality = Double.parseDouble(q.getText().toString().replace(',', '.'));
                double db = Double.parseDouble(gain.getText().toString().replace(',', '.'));
                if (f < 30 || f > 20000 || quality < 0.2 || quality > 20 || db < -9 || db > 9)
                    throw new IllegalArgumentException();
                band.put("freq", f);
                band.put("q", quality);
                band.put("gain", db);
                band.put("filter", filter[0]);
                band.put("enable", active.isChecked() ? 1 : 0);
                CayinPeq.saveBand(host, data, index);
                dialog.dismiss();
                host.render();
            } catch (Exception e) { host.message(UiText.get(R.string.hifi_check_the_frequency_q_and_gain_ranges_ef18ae)); }
        });
        host.menuUi.showMenuSheet(dialog, form);
    }

    private EditText peqInput(LinearLayout form, String hint, String value) {
        EditText input = new EditText(host);
        input.setHint(hint);
        input.setText(value);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        host.menuUi.addMenuInput(form, input);
        return input;
    }

    private void toggleWifi(boolean enable) {
        host.deviceSettings.wifiEnabled(enable, success -> {
                if (host.isFinishing()) return;
                if (success) awaitWifiState(enable, 20);
                else host.message(UiText.get(R.string.hifi_could_not_switch_wi_fi_4e2cc5));
                    });
    }

    private void awaitWifiState(boolean enabled, int attemptsLeft) {
        if (host.isFinishing() || host.isDestroyed()) return;
        WifiManager wifi = (WifiManager) host.getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wifi != null && wifi.isWifiEnabled() == enabled) {
            if (host.navigation.page() == WIFI && enabled) loadWifiNetworks(true);
            else if (host.navigation.page() == QUICK || host.navigation.page() == WIFI) host.render();
        } else if (attemptsLeft > 0) {
            host.uiHandler.postDelayed(() -> awaitWifiState(enabled, attemptsLeft - 1), 250);
        } else {
            host.message(UiText.get(R.string.hifi_wi_fi_did_not_reach_the_requested_state_219592));
            if (host.navigation.page() == QUICK || host.navigation.page() == WIFI) host.render();
        }
    }
}
