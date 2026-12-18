package dev.hificontrol.n6iii.shadeprobe;

import android.content.res.ColorStateList;
import android.graphics.Color;

/** Shared visual values; no Views or Contexts are retained here. */
final class ThemePalette {
    static final int BACKGROUND = 0xff101012;
    static final int FOREGROUND = 0xfff5f5f5;
    static final int ACCENT = 0xffffc79f;
    static final int ACTIVE_SURFACE = 0xff3d3634;
    static final int LINE = 0xff303034;
    static final int SURFACE = 0xff202024;
    static final int SECONDARY = 0xffbdbdc2;
    static final int ICON_SURFACE = 0xff303034;
    static final int PROGRESS_TRACK = 0xff49494f;
    static final int PROGRESS_FILL = ACCENT;
    static final int CORNER_RADIUS_DP = 12;
    static final ColorStateList ACTIVE = ColorStateList.valueOf(ACCENT);
    static final ColorStateList CHECKABLE = new ColorStateList(
            new int[][] {{android.R.attr.state_checked}, {}}, new int[] {ACCENT, SECONDARY});
    static final ColorStateList INPUT_LINE = new ColorStateList(
            new int[][] {{android.R.attr.state_focused}, {}}, new int[] {ACCENT, LINE});
    static final ColorStateList WHITE = ColorStateList.valueOf(FOREGROUND);
    static final ColorStateList TEXT = new ColorStateList(
            new int[][] { {-android.R.attr.state_enabled}, {} },
            new int[] {0xff77797f, FOREGROUND});
    static final ColorStateList TRACK = new ColorStateList(
            new int[][] { {android.R.attr.state_checked}, {} },
            new int[] {ACTIVE_SURFACE, 0xff49494f});
    static final ColorStateList THUMB = new ColorStateList(
            new int[][] { {android.R.attr.state_checked}, {} },
            new int[] {ACCENT, 0xffc5c6ca});
    static final ColorStateList RIPPLE = ColorStateList.valueOf(0x22ffc79f);
    static final ColorStateList CONTROL_TRACK = ColorStateList.valueOf(0xff303034);
    static int iconColor(int state) {
        return state == 2 ? ACCENT : state == 0 ? 0xff77797f : FOREGROUND;
    }
    private ThemePalette() { }
}
