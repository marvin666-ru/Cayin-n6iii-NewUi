package dev.hificontrol.n6iii.shadeprobe;

public final class ShadeGeometryContracts {
    private static void eq(int expected, int actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }
    public static void main(String[] args) {
        // Same measured endpoints produce a monotonic path in both directions,
        // independent of the rendered/animated position of the player card.
        float previous = -1f;
        for (int i = 0; i <= 100; i++) {
            float p = i / 100f;
            float nativePadding = 826f + (1920f - 826f) * p;
            float corrected = ShadeGeometry.notificationPadding(nativePadding, p, 1920, 1480, 92);
            if (corrected < previous) throw new AssertionError("Padding reverses during expansion");
            previous = corrected;
            if (i == 0) eq(734, Math.round(corrected));
            if (i == 100) eq(1480, Math.round(corrected));
            if (corrected != ShadeGeometry.notificationPadding(nativePadding, p, 1920, 1480, 92))
                throw new AssertionError("Padding depends on previous frames");
        }
        if (!ShadeGeometry.hideNotifications(1f) || !ShadeGeometry.hideNotifications(0.999f)
                || ShadeGeometry.hideNotifications(0f) || ShadeGeometry.hideNotifications(0.5f))
            throw new AssertionError("Notifications must be hidden only at full QS expansion");
        float alpha = 1f;
        for (int i = 100; i >= 0; i--) {
            float next = ShadeGeometry.revealAlpha(i / 100f);
            if (next > alpha || next < 0f || next > 1f)
                throw new AssertionError("Closing alpha does not follow the panel");
            alpha = next;
        }
        if (alpha != 0f || ShadeGeometry.revealAlpha(1f) != 1f)
            throw new AssertionError("Surface stays visible at closure");
        System.out.println("PASS measured padding endpoints, monotonic interpolation, full/partial notification visibility, repeatability and shade alpha");
        System.out.println("Host geometry contracts; actual SystemUI gestures and frame timing are not tested here.");
    }
}
