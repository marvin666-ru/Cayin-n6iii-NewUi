package dev.hificontrol.n6launcher;

import android.content.Context;
import android.media.AudioManager;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

final class CayinPeq {
    private static final String DATA_KEY = "peq_data_in_setting_save";
    private static final String ENABLE_KEY = "peq_is_open";
    private static final int[] DEFAULT_FREQ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};

    static JSONObject load(Context context) {
        try {
            String saved = Settings.System.getString(context.getContentResolver(), DATA_KEY);
            if (saved != null && !saved.isEmpty()) {
                JSONObject data = new JSONObject(saved);
                if (data.getJSONArray("bands").length() == 10) return data;
            }
        } catch (Exception ignored) { }
        JSONObject data = new JSONObject();
        JSONArray bands = new JSONArray();
        try {
            data.put("preamp", 0);
            data.put("name", "Hi-Fi Control");
            data.put("description", "");
            data.put("device", "");
            for (int freq : DEFAULT_FREQ) {
                JSONObject band = new JSONObject();
                band.put("freq", freq);
                band.put("q", 0.2);
                band.put("gain", 0);
                band.put("filter", 1);
                band.put("enable", 0);
                bands.put(band);
            }
            data.put("bands", bands);
        } catch (Exception ignored) { }
        return data;
    }

    static android.net.Uri enabledUri() { return Settings.System.getUriFor(ENABLE_KEY); }

    static boolean enabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(), ENABLE_KEY, 0) == 1;
    }

    static boolean canEdit(Context context) {
        return Settings.System.canWrite(context);
    }

    static void setEnabled(Context context, JSONObject data, boolean enabled) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        audio.setParameters("HIBY_DSP_SET=enable_peq|I" + (enabled ? 1 : 0));
        if (enabled) applyAll(context, data);
        Settings.System.putInt(context.getContentResolver(), ENABLE_KEY, enabled ? 1 : 0);
    }

    static void saveBand(Context context, JSONObject data, int index) {
        Settings.System.putString(context.getContentResolver(), DATA_KEY, data.toString());
        if (enabled(context)) {
            JSONArray bands = data.optJSONArray("bands");
            if (bands != null && index >= 0 && index < bands.length())
                applyBand((AudioManager) context.getSystemService(Context.AUDIO_SERVICE), index, bands.optJSONObject(index));
        }
    }

    static void savePreamp(Context context, JSONObject data) {
        Settings.System.putString(context.getContentResolver(), DATA_KEY, data.toString());
        if (enabled(context)) {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            audio.setParameters("HIBY_DSP_SET=peq_preamp|Apreamp|F" + data.optDouble("preamp", 0));
        }
    }

    private static void applyAll(Context context, JSONObject data) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        audio.setParameters("HIBY_DSP_SET=peq_preamp|Apreamp|F" + data.optDouble("preamp", 0));
        JSONArray bands = data.optJSONArray("bands");
        if (bands == null) return;
        for (int i = 0; i < Math.min(10, bands.length()); i++) {
            applyBand(audio, i, bands.optJSONObject(i));
        }
    }

    private static void applyBand(AudioManager audio, int index, JSONObject band) {
        if (band == null) return;
        String prefix = "HIBY_DSP_SET=peq_item" + index + "|A";
        audio.setParameters(prefix + "freq|F" + band.optDouble("freq", DEFAULT_FREQ[index]));
        audio.setParameters(prefix + "q|F" + band.optDouble("q", 0.2));
        audio.setParameters(prefix + "gain|F" + band.optDouble("gain", 0));
        audio.setParameters(prefix + "filter|I" + band.optInt("filter", 1));
        audio.setParameters(prefix + "enable|I" + band.optInt("enable", 0));
    }
}
