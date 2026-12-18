package dev.hificontrol.n6iii.shadeprobe;

import android.view.View;
import android.view.ViewParent;

/** Layout spacing must not feed a child's animated screen position back into layout. */
final class ShadeGeometry {
    private ShadeGeometry() { }

    static int compactPadding(View root, View media, int gap, int inset) {
        int top = 0;
        View current = media;
        while (current != root) {
            top += current.getTop();
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) return Integer.MIN_VALUE;
            current = (View) parent;
            top -= current.getScrollY();
        }
        return top + media.getHeight() + gap - inset;
    }

    static float revealAlpha(float fraction) {
        float t = Math.max(0f, Math.min(1f, fraction));
        return t * t * (3f - 2f * t);
    }

    static float blendPadding(float compact, float expanded, float expansion) {
        // Keep the native expanded spacing after the first part of the gesture;
        // at zero both value and slope meet the compact layout without a step.
        float t = Math.max(0f, Math.min(1f, expansion / 0.12f));
        t = t * t * (3f - 2f * t);
        return compact + (expanded - compact) * t;
    }
}
