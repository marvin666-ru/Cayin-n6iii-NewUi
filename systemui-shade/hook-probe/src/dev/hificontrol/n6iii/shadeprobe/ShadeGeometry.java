package dev.hificontrol.n6iii.shadeprobe;

/** Shared continuous reveal curve for the compact and expanded shade surfaces. */
final class ShadeGeometry {
    private ShadeGeometry() { }

    static float revealAlpha(float fraction) {
        float t = Math.max(0f, Math.min(1f, fraction));
        return t * t * (3f - 2f * t);
    }
    static float notificationPadding(float nativePadding, float expansion,
            int nativeMax, int measuredTarget, int compactCorrection) {
        float p = Math.max(0f, Math.min(1f, expansion));
        float fullCorrection = Math.max(0, nativeMax - measuredTarget);
        return Math.max(0f, nativePadding - compactCorrection
                - (fullCorrection - compactCorrection) * p);
    }
    static boolean hideNotifications(float expansion) {
        return expansion >= 0.999f;
    }
}
