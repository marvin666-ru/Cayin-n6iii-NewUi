package dev.hificontrol.n6launcher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.util.WeakHashMap;

final class ArtworkColors {
    private static final ArtworkColors GRAPHITE = new ArtworkColors(220, .14f, Color.rgb(27, 30, 37));
    static final int BACKGROUND = Color.rgb(9, 9, 11);

    private final float hue;
    private final float saturation;
    private final int top;
    final int accent;

    private ArtworkColors(float hue, float saturation, int top) {
        this.hue = hue;
        this.saturation = saturation;
        this.top = top;
        accent = hsv(hue, .11f + .14f * saturation, .98f);
    }

    SmoothGradient background() {
        return gradient(top, middle());
    }

    SmoothGradient playerBackground() {
        int shade = SmoothGradient.colorBetween(BACKGROUND, top, .75f);
        int glow = hsv(hue, saturation * .77f, .17f + .15f * saturation);
        return new SmoothGradient(new int[]{shade, glow, BACKGROUND},
                new float[]{0f, .32f, 1f});
    }

    SmoothGradient collectionBackground() {
        int glow = hsv(hue, saturation * .60f, .35f + .13f * saturation);
        int subdued = SmoothGradient.colorBetween(BACKGROUND, glow, .31f);
        return new SmoothGradient(new int[]{BACKGROUND, subdued, glow, BACKGROUND},
                new float[]{0f, .24f, .88f, 1f});
    }

    private int middle() {
        return hsv(hue, saturation, .22f + .23f * saturation);
    }

    private static SmoothGradient gradient(int top, int middle) {
        return new SmoothGradient(new int[]{top, middle, BACKGROUND, BACKGROUND}, new float[]{0, .43f, .94f, 1});
    }

    private static int hsv(float hue, float saturation, float value) {
        return Color.HSVToColor(new float[]{hue, saturation, value});
    }

    static final class Cache {
        private final WeakHashMap<Bitmap, ArtworkColors> tones = new WeakHashMap<>();

        ArtworkColors get(Bitmap bitmap) {
            if (bitmap == null || bitmap.isRecycled() || bitmap.getConfig() == Bitmap.Config.HARDWARE) {
                return GRAPHITE;
            }
            ArtworkColors known = tones.get(bitmap);
            if (known != null) return known;
            ArtworkColors colors = sample(bitmap);
            tones.put(bitmap, colors);
            return colors;
        }

        private static ArtworkColors sample(Bitmap bitmap) {
            float[] scores = new float[12];
            float[] saturation = new float[scores.length];
            float[] hsv = new float[3];
            for (int y = 1; y < 16; y++) {
                for (int x = 1; x < 16; x++) {
                    int pixel = bitmap.getPixel(x * bitmap.getWidth() / 16, y * bitmap.getHeight() / 16);
                    if (Color.alpha(pixel) < 128) continue;
                    Color.colorToHSV(pixel, hsv);
                    if (hsv[1] < .22f || hsv[2] < .14f) continue;
                    int bin = Math.round(hsv[0] / 30f) % scores.length;
                    float weight = hsv[1] * hsv[1] * hsv[2];
                    scores[bin] += weight;
                    saturation[bin] += hsv[1] * weight;
                }
            }
            int winner = 0;
            for (int i = 1; i < scores.length; i++) {
                if (scores[i] > scores[winner]) winner = i;
            }
            if (scores[winner] < 2.5f) return GRAPHITE;
            float hue = winner * 30f;
            float chroma = Math.min(.78f, .28f + saturation[winner] / scores[winner] * .57f);
            return new ArtworkColors(hue, chroma, hsv(hue, chroma * .66f, .23f));
        }
    }
}
