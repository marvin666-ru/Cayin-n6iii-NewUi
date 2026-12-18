package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;

// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class CollectionRecord extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private SweepGradient shading;
    private int label;

    CollectionRecord(Context context, int label) {
        super(context);
        this.label = label;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setLabelColor(int color) {
        if (label == color) return;
        label = color;
        invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        shading = new SweepGradient(width * .5f, height * .5f,
                new int[]{0xff22242c, 0xff0c0d12, 0xff252630, 0xff15161a, 0xff22242c}, null);
    }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth() * .5f;
        float cy = getHeight() * .5f;
        float radius = Math.min(cx, cy) - 1;
        if (radius <= 0) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(shading);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(0x15ffffff);
        for (int i = 9; i <= 30; i++) canvas.drawCircle(cx, cy, radius * i / 30f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(label);
        canvas.drawCircle(cx, cy, radius * .25f, paint);
        paint.setColor(0xff17181e);
        canvas.drawCircle(cx, cy, Math.max(2, radius * .041f), paint);
    }
}
