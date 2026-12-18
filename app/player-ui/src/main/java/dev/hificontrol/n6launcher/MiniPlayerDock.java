package dev.hificontrol.n6launcher;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class MiniPlayerDock extends LinearLayout {
    private final Runnable openPlayer;
    private final int touchSlop;
    private final float openDistance;
    private float startX;
    private float startY;
    private boolean canOpen;

    MiniPlayerDock(Context context, Runnable openPlayer) {
        super(context);
        this.openPlayer = openPlayer;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        openDistance = Math.max(touchSlop * 2, 32 * getResources().getDisplayMetrics().density);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                canOpen = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!canOpen) break;
                float rise = startY - event.getY();
                float sideways = Math.abs(event.getX() - startX);
                if (Math.max(Math.abs(rise), sideways) > touchSlop) {
                    canOpen = rise > sideways;
                    return canOpen;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                canOpen = false;
                break;
            default:
                break;
        }
        return false;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                canOpen = false;
                break;
            case MotionEvent.ACTION_UP:
                float rise = startY - event.getY();
                boolean open = canOpen && rise >= openDistance && rise > Math.abs(event.getX() - startX);
                boolean tap = canOpen && Math.abs(rise) < touchSlop && Math.abs(event.getX() - startX) < touchSlop;
                canOpen = false;
                if (open) openPlayer.run();
                else if (tap) performClick();
                break;
            default:
                break;
        }
        return true;
    }
}
