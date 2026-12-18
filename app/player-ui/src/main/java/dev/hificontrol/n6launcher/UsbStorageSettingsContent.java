package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

/** Cayin USB modes, debugging, and removable-card access in the launcher style. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class UsbStorageSettingsContent extends LinearLayout {
    interface Actions {
        void chooseMode();
        void choosePort();
        void setDebug(boolean enabled);
        void enable();
        void disable();
        void recover();
        void scanLibrary();
    }

    UsbStorageSettingsContent(Context context, Palette palette, String cardState,
                              boolean cardBusy, String cardError, String usbMode,
                              String usbPort, boolean debugEnabled, boolean usbBusy,
                              String usbError, Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        boolean cardActive = cardBusy || "active".equals(cardState)
                || "recovery".equals(cardState) || "unmounted".equals(cardState);
        LinearLayout connection = ui.group(UiText.get(R.string.hifi_connection_ab71af));
        ui.row(connection, UiText.get(R.string.hifi_usb_mode_68ff4b), usbBusy ? UiText.get(R.string.hifi_switching_1cdccb) : modeLabel(usbMode),
                LibraryIconView.USB, cardActive || usbBusy ? null : actions::chooseMode);
        ui.row(connection, UiText.get(R.string.hifi_usb_port_mode_d5e9a8), portLabel(usbPort),
                LibraryIconView.USB, cardActive || usbBusy ? null : actions::choosePort);
        if (cardActive || usbBusy) {
            ui.row(connection, UiText.get(R.string.hifi_usb_debugging_0abb3a), debugEnabled ? UiText.get(R.string.hifi_enabled_4b043d) : UiText.get(R.string.hifi_disabled_1e4b68),
                    LibraryIconView.SETTINGS, null);
        } else {
            ui.toggle(connection, UiText.get(R.string.hifi_usb_debugging_0abb3a), LibraryIconView.SETTINGS,
                    debugEnabled, actions::setDebug);
        }
        if (!usbError.isEmpty()) ui.addText(connection, usbError, 14, 0xffe38f85, false, 4, 10);
        ui.addText(connection, UiText.get(R.string.hifi_turning_off_debugging_will_disconnect_adb_from_the_computer_you_c_0ff64f),
                13, palette.muted, false, 7, 10);

        LinearLayout card = ui.group(UiText.get(R.string.hifi_memory_card_over_usb_7f5b50));
        String status = switch (cardState) {
            case "active" -> UiText.get(R.string.hifi_connected_to_mac_d74f5d);
            case "idle" -> UiText.get(R.string.hifi_available_to_player_ef28f5);
            case "recovery" -> UiText.get(R.string.hifi_recovery_required_4fa014);
            case "no_card" -> UiText.get(R.string.hifi_no_card_inserted_dcf6a4);
            case "unmounted" -> UiText.get(R.string.hifi_card_not_mounted_aea771);
            default -> UiText.get(R.string.hifi_checking_638f80);
        };
        ui.row(card, UiText.get(R.string.hifi_status_ca285d), cardBusy ? UiText.get(R.string.hifi_switching_1cdccb) : status,
                LibraryIconView.STORAGE, null);
        ui.row(card, UiText.get(R.string.hifi_mac_access_51eeb0), UiText.get(R.string.hifi_read_and_write_e8cffe), LibraryIconView.USB, null);
        ui.addText(card,
                UiText.get(R.string.hifi_the_card_is_unavailable_to_the_player_and_music_apps_in_this_mode_25ca28),
                14, palette.muted, false, 9, 12);
        if (!cardError.isEmpty()) ui.addText(card, cardError, 14, 0xffe38f85, false, 4, 10);

        LinearLayout control = ui.group(UiText.get(R.string.hifi_memory_card_97e490));
        if (cardBusy) {
            ui.row(control, UiText.get(R.string.hifi_please_wait_switching_usb_mode_0751d1), "", LibraryIconView.USB, null);
        } else if ("active".equals(cardState)) {
            ui.row(control, UiText.get(R.string.hifi_return_card_to_player_666e5b), "",
                    LibraryIconView.STORAGE, actions::disable);
        } else if ("recovery".equals(cardState) || "unmounted".equals(cardState)) {
            ui.row(control, UiText.get(R.string.hifi_check_and_return_card_95ccf8), UiText.get(R.string.hifi_after_usb_disconnect_668b90),
                    LibraryIconView.STORAGE, actions::recover);
        } else if ("idle".equals(cardState)) {
            ui.row(control, UiText.get(R.string.hifi_connect_card_to_mac_4a7001), "",
                    LibraryIconView.USB, actions::enable);
            ui.row(control, UiText.get(R.string.hifi_scan_library_e78e7a), UiText.get(R.string.hifi_after_copying_files_168e78),
                    LibraryIconView.LIBRARY, actions::scanLibrary);
        }
    }

    private static String modeLabel(String mode) {
        return switch (mode) {
            case "mtp" -> UiText.get(R.string.hifi_file_transfer_11a848);
            case "audio" -> UiText.get(R.string.hifi_usb_dac_with_charging_ed0e96);
            case "audio_nopower" -> UiText.get(R.string.hifi_usb_dac_without_charging_55b0f8);
            case "charging" -> UiText.get(R.string.hifi_no_data_transfer_91bc79);
            case "card" -> UiText.get(R.string.hifi_memory_card_97e490);
            case "other" -> UiText.get(R.string.hifi_other_mode_4645c3);
            default -> UiText.get(R.string.hifi_checking_638f80);
        };
    }

    private static String portLabel(String port) {
        return switch (port) {
            case "dual" -> UiText.get(R.string.hifi_automatic_353cf5);
            case "source" -> "OTG";
            case "sink" -> UiText.get(R.string.hifi_device_dba20a);
            default -> UiText.get(R.string.hifi_checking_638f80);
        };
    }
}
