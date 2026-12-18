package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class RoundBackButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    RoundBackButton(Context context, int color) {
        super(context);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(getResources().getDisplayMetrics().density * 2.4f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription("Назад");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float unit = Math.min(getWidth(), getHeight()) * .25f;
        canvas.drawLine(cx + unit * .55f, cy, cx - unit * .55f, cy, paint);
        canvas.drawLine(cx - unit * .55f, cy, cx - unit * .05f, cy - unit * .55f, paint);
        canvas.drawLine(cx - unit * .55f, cy, cx - unit * .05f, cy + unit * .55f, paint);
    }
}
