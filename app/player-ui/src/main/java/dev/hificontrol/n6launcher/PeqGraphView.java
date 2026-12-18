package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PeqGraphView extends View {
    interface OnBandChanged { void onBandChanged(int index, JSONObject data, boolean changed); }

    private static final double LOW = 30, HIGH = 20000, SAMPLE_RATE = 48000;
    private static final double[] TICKS = {30, 100, 1000, 10000, 20000};
    private static final String[] TICK_LABELS = {"30", "100", "1k", "10k", "20k"};
    private static final String[] DB_LABELS = {"-12", "-6", "0", "+6", "+12"};
    private final Path curve = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final JSONObject data;
    private final Palette palette;
    private final OnBandChanged listener;
    private int selected;
    private int dragging = -1;
    private boolean changedDuringDrag;
    private float downY;
    private double startGain, startFreq;

    PeqGraphView(Context context, JSONObject data, Palette palette, int selected, OnBandChanged listener) {
        super(context);
        this.data = data;
        this.palette = palette;
        this.selected = selected;
        this.listener = listener;
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
    private float left() { return dp(32); }
    private float right() { return getWidth() - dp(12); }
    private float top() { return dp(14); }
    private float bottom() { return getHeight() - dp(30); }
    private float x(double freq) {
        return left() + (float) (Math.log(freq / LOW) / Math.log(HIGH / LOW)) * (right() - left());
    }
    private float y(double db) {
        return bottom() - (float) ((Math.max(-12, Math.min(12, db)) + 12) / 24) * (bottom() - top());
    }
    private double freq(float x) {
        double proportion = Math.max(0, Math.min(1, (x - left()) / (right() - left())));
        return LOW * Math.pow(HIGH / LOW, proportion);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(0.7f));
        paint.setColor(palette.line);
        for (double tick : TICKS) canvas.drawLine(x(tick), top(), x(tick), bottom(), paint);
        for (int db = -12; db <= 12; db += 6) canvas.drawLine(left(), y(db), right(), y(db), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(palette.muted);
        paint.setTextSize(dp(9));
        for (int i = 0; i < TICKS.length; i++) {
            float labelX = x(TICKS[i]);
            canvas.drawText(TICK_LABELS[i], labelX - paint.measureText(TICK_LABELS[i]) / 2, getHeight() - dp(7), paint);
        }
        for (int db = -12; db <= 12; db += 6) {
            String label = DB_LABELS[(db + 12) / 6];
            canvas.drawText(label, dp(1), y(db) + dp(3), paint);
        }

        curve.rewind();
        for (int i = 0; i <= 192; i++) {
            double f = LOW * Math.pow(HIGH / LOW, i / 192.0);
            float cx = x(f), cy = y(response(f));
            if (i == 0) curve.moveTo(cx, cy); else curve.lineTo(cx, cy);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.2f));
        paint.setColor(palette.accent);
        canvas.drawPath(curve, paint);

        JSONArray bands = data.optJSONArray("bands");
        if (bands == null) return;
        for (int i = 0; i < Math.min(10, bands.length()); i++) {
            JSONObject band = bands.optJSONObject(i);
            if (band == null) continue;
            boolean active = band.optInt("enable", 0) == 1;
            float cx = x(band.optDouble("freq", 1000));
            float cy = y(active ? response(band.optDouble("freq", 1000)) :
                    data.optDouble("preamp", 0) + band.optDouble("gain", 0));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active ? palette.accent : palette.muted);
            canvas.drawCircle(cx, cy, dp(i == selected ? 8 : 6), paint);
            if (i == selected) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(palette.text);
                canvas.drawCircle(cx, cy, dp(11), paint);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        JSONArray bands = data.optJSONArray("bands");
        if (bands == null) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float distance = dp(32);
            int nearest = -1;
            for (int i = 0; i < Math.min(10, bands.length()); i++) {
                JSONObject band = bands.optJSONObject(i);
                if (band == null) continue;
                double f = band.optDouble("freq", 1000);
                float cx = x(f);
                float cy = y(band.optInt("enable", 0) == 1 ? response(f) :
                        data.optDouble("preamp", 0) + band.optDouble("gain", 0));
                float current = (float) Math.hypot(event.getX() - cx, event.getY() - cy);
                if (current < distance) { distance = current; nearest = i; }
            }
            if (nearest < 0) return false;
            dragging = selected = nearest;
            changedDuringDrag = false;
            JSONObject band = bands.optJSONObject(nearest);
            startFreq = band.optDouble("freq", 1000);
            startGain = band.optDouble("gain", 0);
            downY = event.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            return true;
        }
        if (dragging < 0) return false;
        JSONObject band = bands.optJSONObject(dragging);
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            try {
                long nextFreq = Math.round(freq(event.getX()));
                double gain = startGain + (downY - event.getY()) * 24 / (bottom() - top());
                double nextGain = Math.round(Math.max(-9, Math.min(9, gain)) * 10) / 10.0;
                changedDuringDrag |= nextFreq != band.optLong("freq", 1000)
                        || nextGain != band.optDouble("gain", 0);
                band.put("freq", nextFreq);
                band.put("gain", nextGain);
            } catch (Exception ignored) { }
            invalidate();
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            int index = dragging;
            dragging = -1;
            if (!changedDuringDrag) performClick();
            listener.onBandChanged(index, data, changedDuringDrag);
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            try { band.put("freq", startFreq); band.put("gain", startGain); }
            catch (Exception ignored) { }
            dragging = -1;
            invalidate();
            return true;
        }
        return false;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private double response(double frequency) {
        double db = data.optDouble("preamp", 0);
        JSONArray bands = data.optJSONArray("bands");
        if (bands == null) return db;
        for (int i = 0; i < Math.min(10, bands.length()); i++) {
            JSONObject band = bands.optJSONObject(i);
            if (band != null && band.optInt("enable", 0) == 1)
                db += bandResponse(frequency, band);
        }
        return db;
    }

    private double bandResponse(double frequency, JSONObject band) {
        double gain = band.optDouble("gain", 0);
        if (Math.abs(gain) < 0.001) return 0;
        double center = Math.max(LOW, Math.min(HIGH, band.optDouble("freq", 1000)));
        double q = Math.max(0.2, Math.min(20, band.optDouble("q", 0.2)));
        double a = Math.pow(10, gain / 40);
        double w = 2 * Math.PI * center / SAMPLE_RATE;
        double cosine = Math.cos(w), sine = Math.sin(w);
        double b0, b1, b2, a0, a1, a2;
        int filter = band.optInt("filter", 1);
        if (filter == 1) {
            double alpha = sine / (2 * q);
            b0 = 1 + alpha * a; b1 = -2 * cosine; b2 = 1 - alpha * a;
            a0 = 1 + alpha / a; a1 = -2 * cosine; a2 = 1 - alpha / a;
        } else {
            double slope = Math.max(0.2, Math.min(2, q));
            double alpha = sine / 2 * Math.sqrt((a + 1 / a) * (1 / slope - 1) + 2);
            double beta = 2 * Math.sqrt(a) * alpha;
            if (filter == 0) {
                b0 = a * ((a + 1) - (a - 1) * cosine + beta);
                b1 = 2 * a * ((a - 1) - (a + 1) * cosine);
                b2 = a * ((a + 1) - (a - 1) * cosine - beta);
                a0 = (a + 1) + (a - 1) * cosine + beta;
                a1 = -2 * ((a - 1) + (a + 1) * cosine);
                a2 = (a + 1) + (a - 1) * cosine - beta;
            } else {
                b0 = a * ((a + 1) + (a - 1) * cosine + beta);
                b1 = -2 * a * ((a - 1) + (a + 1) * cosine);
                b2 = a * ((a + 1) + (a - 1) * cosine - beta);
                a0 = (a + 1) - (a - 1) * cosine + beta;
                a1 = 2 * ((a - 1) - (a + 1) * cosine);
                a2 = (a + 1) - (a - 1) * cosine - beta;
            }
        }
        double omega = 2 * Math.PI * frequency / SAMPLE_RATE;
        double nr = b0 + b1 * Math.cos(omega) + b2 * Math.cos(2 * omega);
        double ni = -b1 * Math.sin(omega) - b2 * Math.sin(2 * omega);
        double dr = a0 + a1 * Math.cos(omega) + a2 * Math.cos(2 * omega);
        double di = -a1 * Math.sin(omega) - a2 * Math.sin(2 * omega);
        return 10 * Math.log10(Math.max(1e-12, (nr * nr + ni * ni) / (dr * dr + di * di)));
    }
}
