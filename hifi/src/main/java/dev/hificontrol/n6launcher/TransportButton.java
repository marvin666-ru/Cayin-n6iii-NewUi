package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Consistent vector transport symbols, independent of the device font. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
public final class TransportButton extends View {
    public static final int PLAY = 0, PAUSE = 1, PREVIOUS = 2, NEXT = 3;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path triangle = new Path();
    private final float glyphUnit;
    private int symbol;

    public TransportButton(Context context, int symbol, int color) {
        this(context, symbol, color, 0);
    }

    TransportButton(Context context, int symbol, int color, float glyphUnit) {
        super(context);
        this.symbol = symbol;
        this.glyphUnit = glyphUnit;
        paint.setColor(color);
        setContentDescription(description(symbol));
    }

    public void setSymbol(int value) {
        if (symbol == value) return;
        symbol = value;
        setContentDescription(description(value));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float unit = glyphUnit == 0 ? Math.min(getWidth(), getHeight()) * .25f : glyphUnit;
        if (symbol == PAUSE) {
            canvas.drawRoundRect(cx - unit * .52f, cy - unit * .7f,
                    cx - unit * .17f, cy + unit * .7f, unit * .09f, unit * .09f, paint);
            canvas.drawRoundRect(cx + unit * .17f, cy - unit * .7f,
                    cx + unit * .52f, cy + unit * .7f, unit * .09f, unit * .09f, paint);
            return;
        }
        canvas.save();
        canvas.translate(cx, cy);
        triangle.reset();
        if (symbol == PREVIOUS) canvas.scale(-1f, 1f);
        if (symbol == PREVIOUS || symbol == NEXT) {
            canvas.translate(-unit * .13f, 0);
            triangle.moveTo(-unit * .50f, -unit * .66f);
            triangle.lineTo(unit * .37f, 0);
            triangle.lineTo(-unit * .50f, unit * .66f);
            triangle.close();
            canvas.drawPath(triangle, paint);
            canvas.drawRoundRect(unit * .46f, -unit * .66f,
                    unit * .68f, unit * .66f, unit * .08f, unit * .08f, paint);
        } else {
            canvas.translate(unit * .16f, 0);
            triangle.moveTo(-unit * .48f, -unit * .72f);
            triangle.lineTo(unit * .58f, 0);
            triangle.lineTo(-unit * .48f, unit * .72f);
            triangle.close();
            canvas.drawPath(triangle, paint);
        }
        canvas.restore();
    }

    private static String description(int symbol) {
        return switch (symbol) {
            case PAUSE -> UiText.get(R.string.hifi_pause_65530f);
            case PREVIOUS -> UiText.get(R.string.hifi_previous_track_3fbf9e);
            case NEXT -> UiText.get(R.string.hifi_next_track_46da72);
            default -> UiText.get(R.string.hifi_play_bdd37e);
        };
    }
}
