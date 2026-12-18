package dev.hificontrol.n6launcher;

import android.content.Context;
import android.widget.LinearLayout;

/** Cayin USB modes, debugging, and removable-card access in the launcher style. */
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
        LinearLayout connection = ui.group("Подключение");
        ui.row(connection, "Режим USB", usbBusy ? "Переключение…" : modeLabel(usbMode),
                LibraryIconView.USB, cardActive || usbBusy ? null : actions::chooseMode);
        ui.row(connection, "Работа USB-порта", portLabel(usbPort),
                LibraryIconView.USB, cardActive || usbBusy ? null : actions::choosePort);
        if (cardActive || usbBusy) {
            ui.row(connection, "Отладка по USB", debugEnabled ? "Включена" : "Выключена",
                    LibraryIconView.SETTINGS, null);
        } else {
            ui.toggle(connection, "Отладка по USB", LibraryIconView.SETTINGS,
                    debugEnabled, actions::setDebug);
        }
        if (!usbError.isEmpty()) ui.addText(connection, usbError, 14, 0xffe38f85, false, 4, 10);
        ui.addText(connection, "При выключении отладки соединение ADB с компьютером прервётся. Включить её снова можно здесь, на плеере.",
                13, palette.muted, false, 7, 10);

        LinearLayout card = ui.group("Карта памяти через USB");
        String status = switch (cardState) {
            case "active" -> "Подключена к Mac";
            case "idle" -> "Доступна плееру";
            case "recovery" -> "Требуется восстановление";
            case "no_card" -> "Карта не вставлена";
            case "unmounted" -> "Карта не подключена";
            default -> "Проверка…";
        };
        ui.row(card, "Состояние", cardBusy ? "Переключение…" : status,
                LibraryIconView.STORAGE, null);
        ui.row(card, "Доступ с Mac", "Чтение и запись", LibraryIconView.USB, null);
        ui.addText(card,
                "В этом режиме карта недоступна плееру и музыкальным приложениям. Перед возвратом нажмите «Извлечь» на Mac. При обрыве USB потребуется вручную вернуть карту.",
                14, palette.muted, false, 9, 12);
        if (!cardError.isEmpty()) ui.addText(card, cardError, 14, 0xffe38f85, false, 4, 10);

        LinearLayout control = ui.group("Карта памяти");
        if (cardBusy) {
            ui.row(control, "Подождите, меняем режим USB", "", LibraryIconView.USB, null);
        } else if ("active".equals(cardState)) {
            ui.row(control, "Вернуть карту плееру", "",
                    LibraryIconView.STORAGE, actions::disable);
        } else if ("recovery".equals(cardState) || "unmounted".equals(cardState)) {
            ui.row(control, "Проверить и вернуть карту", "После обрыва USB",
                    LibraryIconView.STORAGE, actions::recover);
        } else if ("idle".equals(cardState)) {
            ui.row(control, "Подключить карту к Mac", "",
                    LibraryIconView.USB, actions::enable);
            ui.row(control, "Сканировать медиатеку", "После копирования файлов",
                    LibraryIconView.LIBRARY, actions::scanLibrary);
        }
    }

    private static String modeLabel(String mode) {
        return switch (mode) {
            case "mtp" -> "Передача файлов";
            case "audio" -> "USB-ЦАП с зарядкой";
            case "audio_nopower" -> "USB-ЦАП без зарядки";
            case "charging" -> "Без передачи данных";
            case "card" -> "Карта памяти";
            case "other" -> "Другой режим";
            default -> "Проверка…";
        };
    }

    private static String portLabel(String port) {
        return switch (port) {
            case "dual" -> "Автоматически";
            case "source" -> "OTG";
            case "sink" -> "Устройство";
            default -> "Проверка…";
        };
    }
}
