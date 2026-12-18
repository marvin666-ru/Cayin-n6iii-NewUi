package dev.hificontrol.n6launcher;

public final class Palette {
    static final int ICON = 0xfff5f5f5;
    static final int HI_RES = 0xffff9a3d;
    static final Palette GRAPHITE = new Palette(0xff101012, 0xff202024, 0xffffc79f,
            ICON, 0xffbdbdc2, 0xff303034, 0xff29292d);
    final int background, panel, accent, text, muted, line, art;

    private Palette(int background, int panel, int accent, int text, int muted, int line, int art) {
        this.background = background;
        this.panel = panel;
        this.accent = accent;
        this.text = text;
        this.muted = muted;
        this.line = line;
        this.art = art;
    }

    Palette withAccent(int value) {
        return value == accent ? this : new Palette(background, panel, value, text, muted, line, art);
    }

    public static int launcherBackground() {
        return GRAPHITE.background;
    }
}
