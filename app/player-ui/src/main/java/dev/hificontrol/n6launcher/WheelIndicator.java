package dev.hificontrol.n6launcher;

import java.util.Locale;

final class WheelIndicator {
    static final String MODE_KEY = "wheel_indicator_mode";
    static final String COLOR_KEY = "wheel_indicator_color";
    static final String RGB_KEY = "wheel_indicator_rgb";
    static final int UNKNOWN = -1, OFF = 0, AUTO = 1, FIXED = 2;
    static final int CUSTOM = -1, DEFAULT_COLOR = 4;
    static final int DEFAULT_RGB = 0x8050ff;

    static final int[] PRESETS = {2, 3, 4, 5, 8, 9};
    static String[] names() { return new String[] {UiText.get(R.string.hifi_yellow_faf8c4), UiText.get(R.string.hifi_green_a4bb19), UiText.get(R.string.hifi_blue_66d12f), UiText.get(R.string.hifi_white_a024a9), UiText.get(R.string.hifi_purple_4aed2c), UiText.get(R.string.hifi_turquoise_1174a3)}; }
    static final int[] SWATCHES = {0xffffcd4f, 0xff67d76c, 0xff638dff, 0xfff5f5f5, 0xffac78f2, 0xff59dada};

    private static final String PROPERTY = "vendor.audio.hiby.hw.led";
    private static final String DIRECTORY = "/sys/class/leds/sgm31324-leds/";
    private static final String PATTERN = DIRECTORY + "led_pattern";
    private static final String RAW = DIRECTORY + "write_pattern";

    private WheelIndicator() {}

    static int readMode() {
        String result = RootBridge.run("test -r " + PATTERN
                + " && case \"$(getprop " + PROPERTY + ")\" in on) exit 0;; off) exit 3;; *) exit 1;; esac");
        return "ok".equals(result) ? AUTO : "error=module_unavailable".equals(result) ? OFF : UNKNOWN;
    }

    static String apply(int mode, int preset, int color) {
        if (mode == AUTO) return RootBridge.run("test -w " + PATTERN + " && setprop " + PROPERTY
                + " on && test \"$(getprop " + PROPERTY + ")\" = on");
        if (mode == OFF) return RootBridge.run("test -w " + PATTERN + " && setprop " + PROPERTY
                + " off && printf '%s' 0 > " + PATTERN + " && test \"$(cat " + PATTERN + ")\" = 0");
        if (mode != FIXED || (preset != CUSTOM && presetIndex(preset) < 0))
            return "error=invalid_value";
        if (preset == CUSTOM && (color <= 0 || color > 0xffffff)) return "error=invalid_value";
        String output = preset == CUSTOM ? RAW : PATTERN;
        String bytes = preset == CUSTOM ? rgbPattern(color) : Integer.toString(preset);
        // Wait for the stock init rule to turn the light off before the manual write.
        String disableAuto = "if [ \"$(getprop " + PROPERTY + ")\" != off ]; then "
                + "setprop " + PROPERTY + " off || exit 1; "
                + "for attempt in 1 2 3 4 5; do sleep .10; "
                + "[ \"$(cat " + PATTERN + ")\" = 0 ] && break; done; "
                + "[ \"$(cat " + PATTERN + ")\" = 0 ] || exit 1; fi";
        String reset = preset == CUSTOM ? " && printf '%s' 0 > " + PATTERN : "";
        String confirm = preset == CUSTOM ? "" : " && test \"$(cat " + PATTERN + ")\" = " + preset;
        return RootBridge.run("test -w " + output + " && { " + disableAuto
                + "; }" + reset + " && printf '%s' " + bytes + " > " + output + confirm);
    }

    static int presetIndex(int preset) {
        for (int i = 0; i < PRESETS.length; i++) if (preset == PRESETS[i]) return i;
        return -1;
    }

    static String colorLabel(int preset, int rgb) {
        int index = presetIndex(preset);
        return index >= 0 ? names()[index] : hex(rgb);
    }

    static String hex(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff); }

    private static String rgbPattern(int color) {
        // Match the channels from the stock red, green and blue patterns. Keep total LED current
        // within the brightest stock pattern (17 steps of 0.125 mA).
        int red = Math.round(((color >> 16) & 255) * 17f / 255);
        int green = Math.round(((color >> 8) & 255) * 10f / 255);
        int blue = Math.round((color & 255) * 11f / 255);
        if (red + green + blue == 0) {
            if (((color >> 16) & 255) > 0) red = 1;
            if (((color >> 8) & 255) > 0) green = 1;
            if ((color & 255) > 0) blue = 1;
        }
        int total = red + green + blue;
        if (total > 17) {
            red = Math.max(red == 0 ? 0 : 1, red * 17 / total);
            green = Math.max(green == 0 ? 0 : 1, green * 17 / total);
            blue = Math.max(blue == 0 ? 0 : 1, blue * 17 / total);
        }
        int enabled = 0x40 | (red > 0 ? 0x01 : 0) | (green > 0 ? 0x04 : 0) | (blue > 0 ? 0x10 : 0);
        return String.format(Locale.ROOT, "00000000%02x00%02x%02x%02x06", enabled,
                Math.max(0, red - 1), Math.max(0, green - 1), Math.max(0, blue - 1));
    }
}
