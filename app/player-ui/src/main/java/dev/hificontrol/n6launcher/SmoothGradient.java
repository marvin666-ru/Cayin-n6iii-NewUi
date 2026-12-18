package dev.hificontrol.n6launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.util.Arrays;

final class SmoothGradient extends Drawable {
    private static final int TILE_WIDTH = 16;
    private static final LruCache<String, Bitmap> TILES = new LruCache<String, Bitmap>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap tile) {
            return tile.getByteCount();
        }
    };

    private final int[] colors;
    private final float[] stops;
    private final float[] corners;
    private final float edge;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF rect = new RectF();

    SmoothGradient(int[] colors, float[] stops) {
        this(colors, stops, 0, 0, 0);
    }

    SmoothGradient(int[] colors, float[] stops, float radius, int strokeColor, float edge) {
        this(colors, stops, new float[]{radius, radius, radius, radius, radius, radius, radius, radius},
                strokeColor, edge);
    }

    SmoothGradient(int[] colors, float[] stops, float[] corners, int strokeColor, float edge) {
        this.colors = colors.clone();
        this.stops = stops.clone();
        this.corners = corners == null ? null : corners.clone();
        this.edge = edge;
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(edge);
        border.setColor(strokeColor);
    }

    @Override protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        shape.reset();
        if (bounds.isEmpty()) return;
        rect.set(bounds);
        rect.inset(edge * .5f, edge * .5f);
        if (corners == null) shape.addOval(rect, Path.Direction.CW);
        else shape.addRoundRect(rect, corners, Path.Direction.CW);
        int height = bounds.height();
        String key = height + ":" + Arrays.toString(colors) + Arrays.toString(stops);
        Bitmap tile = TILES.get(key);
        if (tile == null) {
            tile = createTile(height);
            TILES.put(key, tile);
        }
        BitmapShader shader = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
        Matrix transform = new Matrix();
        transform.setTranslate(bounds.left, bounds.top);
        shader.setLocalMatrix(transform);
        fill.setShader(shader);
    }

    private Bitmap createTile(int height) {
        int[] pixels = new int[TILE_WIDTH * height];
        int stop = 0;
        for (int y = 0; y < height; y++) {
            float position = (y + .5f) / height;
            while (stop < stops.length - 2 && position >= stops[stop + 1]) stop++;
            float mix = ease((position - stops[stop]) / (stops[stop + 1] - stops[stop]));
            int from = colors[stop];
            int to = colors[stop + 1];
            float alpha = interpolate(Color.alpha(from), Color.alpha(to), mix);
            float red = interpolate(Color.red(from), Color.red(to), mix);
            float green = interpolate(Color.green(from), Color.green(to), mix);
            float blue = interpolate(Color.blue(from), Color.blue(to), mix);
            for (int x = 0; x < TILE_WIDTH; x++) {
                int hash = ((x + 1) * 0x1f123bb5) ^ ((y + 1) * 0x5f356495);
                hash = (hash ^ (hash >>> 16)) * 0x45d9f3b;
                // Round nearby pixels to opposite sides of the 8-bit level instead of forming a solid band.
                float offset = ((hash >>> 23) & 255) / 256f - .5f;
                pixels[y * TILE_WIDTH + x] = Color.argb(channel(alpha + offset),
                        channel(red + offset), channel(green + offset), channel(blue + offset));
            }
        }
        return Bitmap.createBitmap(pixels, TILE_WIDTH, height, Bitmap.Config.ARGB_8888);
    }

    static int colorBetween(int from, int to, float position) {
        float mix = ease(position);
        return Color.rgb(channel(interpolate(Color.red(from), Color.red(to), mix)),
                channel(interpolate(Color.green(from), Color.green(to), mix)),
                channel(interpolate(Color.blue(from), Color.blue(to), mix)));
    }

    private static float ease(float fraction) {
        float t = Math.max(0, Math.min(1, fraction));
        return t * t * (3 - 2 * t);
    }

    private static float interpolate(int start, int end, float fraction) {
        return start + (end - start) * fraction;
    }

    private static int channel(float value) {
        return Math.max(0, Math.min(255, Math.round(value)));
    }

    @Override public void draw(Canvas canvas) {
        if (shape.isEmpty()) return;
        canvas.drawPath(shape, fill);
        if (edge > 0) canvas.drawPath(shape, border);
    }

    @Override public void getOutline(Outline outline) {
        if (!shape.isEmpty()) outline.setPath(shape);
    }

    @Override public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        border.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        fill.setColorFilter(filter);
        border.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
