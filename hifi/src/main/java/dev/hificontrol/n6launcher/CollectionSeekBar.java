package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.SeekBar;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Capsule browsing control; native SeekBar owns input, accessibility and RTL. */
final class CollectionSeekBar extends SeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final RectF marker = new RectF();
    private final float density, markerWidth, stroke;
    private float markerTouchOffset, grabX, grabY;
    private long grabTime;
    private boolean pendingMarkerGrab;
    private final int touchSlop;

    CollectionSeekBar(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        markerWidth = 36 * density;
        stroke = density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackground(null);
        setThumb(null);
        setProgressDrawable(null);
        // Native progress positions are marker centers. Reserve half its width
        // so touching the capsule marker does not jump to another collection item.
        int side = Math.round(3 * density + stroke + markerWidth / 2);
        setPadding(side, 0, side, 0);
    }

    private float markerCenter() {
        float fraction = getMax() > 0 ? (float) getProgress() / getMax() : 0f;
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) fraction = 1f - fraction;
        return getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) * fraction;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (!isEnabled()) return super.onTouchEvent(event);
        if (action == MotionEvent.ACTION_DOWN) {
            float distance = event.getX() - markerCenter();
            pendingMarkerGrab = Math.abs(distance) <= markerWidth / 2;
            markerTouchOffset = pendingMarkerGrab ? distance : 0;
            if (pendingMarkerGrab) {
                grabX = event.getX();
                grabY = event.getY();
                grabTime = event.getDownTime();
                return true;
            }
        }
        if (pendingMarkerGrab) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                pendingMarkerGrab = false;
                markerTouchOffset = 0;
                if (action == MotionEvent.ACTION_UP) performClick();
                return true;
            }
            if (action != MotionEvent.ACTION_MOVE || Math.abs(event.getX() - grabX) < touchSlop) return true;
            pendingMarkerGrab = false;
            MotionEvent down = MotionEvent.obtain(grabTime, event.getEventTime(),
                    MotionEvent.ACTION_DOWN, grabX - markerTouchOffset, grabY, 0);
            try { super.onTouchEvent(down); } finally { down.recycle(); }
        }
        MotionEvent adjusted = null;
        try {
            if (markerTouchOffset == 0) return super.onTouchEvent(event);
            // Preserve the grabbed point within the marker, including fractional
            // pixel positions when the collection contains thousands of items.
            adjusted = MotionEvent.obtain(event);
            adjusted.offsetLocation(-markerTouchOffset, 0);
            return super.onTouchEvent(adjusted);
        } finally {
            if (adjusted != null) adjusted.recycle();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) markerTouchOffset = 0;
        }
    }

    @Override protected synchronized void onDraw(Canvas canvas) {
        float left = getPaddingLeft(), right = getWidth() - getPaddingRight();
        if (right <= left) return;
        float cy = getHeight() / 2f;
        float x = markerCenter();
        float half = markerWidth / 2;
        track.set(left - half - stroke, cy - 3 * density,
                right + half + stroke, cy + 3 * density);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(0xff424247);
        canvas.drawRoundRect(track, 3 * density, 3 * density, paint);
        marker.set(x - half, cy - 2 * density, x + half, cy + 2 * density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isEnabled() ? Palette.GRAPHITE.accent : Palette.GRAPHITE.muted);
        canvas.drawRoundRect(marker, 2 * density, 2 * density, paint);
    }
}
