package dev.hificontrol.n6launcher;

import android.app.Application;

/** Resource access for UI labels shared by activities, services and static helpers.
 * Initialized by Application.attachBaseContext before providers/components start.
 * Only the process-wide Application is retained; labels are never cached by locale.
 */
public final class UiText {
    private static volatile Application application;

    private UiText() {}

    public static void initialize(Application value) {
        application = value;
    }

    public static String get(int resourceId) {
        Application current = application;
        if (current == null) throw new IllegalStateException("UiText not initialized");
        return current.getString(resourceId);
    }

    static String format(int resourceId, Object... arguments) {
        Application current = application;
        if (current == null) throw new IllegalStateException("UiText not initialized");
        return current.getString(resourceId, arguments);
    }

    static String number(int value) {
        return String.format(java.util.Locale.getDefault(), "%d", value);
    }

    static String tracks(int count) {
        return application.getResources().getQuantityString(R.plurals.hifi_track_count, count, count);
    }

    static String files(int count) {
        return application.getResources().getQuantityString(R.plurals.hifi_file_count, count, count);
    }

    static String metadataLabel(String value) {
        if (value == null) return null;
        if (value.equals("Неизвестный исполнитель")) return get(R.string.hifi_unknown_artist_a7d8ad);
        if (value.equals("Неизвестный альбом")) return get(R.string.hifi_unknown_album_469af4);
        if (value.equals("Аудиофайл")) return get(R.string.hifi_audio_file_e5f035);
        return value;
    }

    /** Converts display units only; persisted metadata and library keys stay unchanged. */
    static String qualityLabel(String value) {
        if (value == null) return null;
        if (value.equals("Формат файла не определён") || value.equals("File format unknown"))
            return get(R.string.hifi_file_format_unknown_229fa6);
        if (value.equals("Файл не выбран") || value.equals("No file selected"))
            return get(R.string.hifi_no_file_selected_698489);
        return value.replace(" кбит/с", " kbps")
                .replace(" бит", " bit")
                .replace(" кГц", " kHz")
                .replace(" kbps", get(R.string.hifi_kbps_a662c5))
                .replace(" bit", get(R.string.hifi_bit_6c111c))
                .replace(" kHz", get(R.string.hifi_khz_9f79aa));
    }
}
