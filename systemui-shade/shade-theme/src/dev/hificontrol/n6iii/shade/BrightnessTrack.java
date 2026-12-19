package dev.hificontrol.n6iii.shade;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

final class BrightnessTrack extends Drawable {
    private final int height;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private int alpha = 255;

    BrightnessTrack(int height) {
        this.height = height;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        Rect area = getBounds();
        if (area.isEmpty()) return;
        float radius = area.height() / 2f;
        float fill = area.width() * getLevel() / 10000f;
        track.set(area);
        color(ShadeTheme.TRACK);
        canvas.drawRoundRect(track, radius, radius, paint);
        if (fill > 0f) {
            track.right = Math.min(area.right, area.left + Math.max(area.height(), fill));
            color(ShadeTheme.ACCENT);
            canvas.drawRoundRect(track, radius, radius, paint);
        }

        float unit = area.height() / 26f;
        float x = area.left + 14f * unit;
        float y = area.exactCenterY();
        color(fill > 0 ? ShadeTheme.BACKGROUND : ShadeTheme.TEXT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.35f * unit);
        canvas.drawCircle(x, y, 3.2f * unit, paint);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4;
            float dx = (float) Math.cos(angle) * unit;
            float dy = (float) Math.sin(angle) * unit;
            canvas.drawLine(x + 5f * dx, y + 5f * dy, x + 6.6f * dx, y + 6.6f * dy, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void color(int color) {
        paint.setColor(color);
        paint.setAlpha(alpha);
    }

    @Override protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override public int getIntrinsicHeight() { return height; }
    @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
