package dev.hificontrol.n6iii.shadeprobe;

import android.view.View;

public final class ShadeGeometryContracts {
    private static void eq(int expected, int actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }
    public static void main(String[] args) {
        View root = new View(), parent = new View(), media = new View();
        parent.parent = root; parent.top = 100; parent.scroll = 5;
        media.parent = parent; media.top = 50; media.height = 40;
        eq(179, ShadeGeometry.compactPadding(root, media, 4, 10));
        // The opening/closing transforms must never feed back into the layout padding.
        for (int t = -200; t <= 200; t++) {
            parent.translation = t; media.translation = -t / 2f;
            eq(179, ShadeGeometry.compactPadding(root, media, 4, 10));
        }
        parent.scroll = 8;
        eq(176, ShadeGeometry.compactPadding(root, media, 4, 10));
        eq(Integer.MIN_VALUE, ShadeGeometry.compactPadding(new View(), media, 4, 10));
        float previous = 740f;
        for (int i = 0; i <= 1000; i++) {
            float fraction = i / 1000f;
            float target = 790f + 600f * fraction;
            float actual = ShadeGeometry.blendPadding(740f, target, fraction);
            if (actual < previous || actual > target || !Float.isFinite(actual))
                throw new AssertionError("Non-continuous spacing at " + fraction);
            previous = actual;
            if (fraction >= .12f && Math.abs(actual - target) > .001f)
                throw new AssertionError("Expanded spacing changed");
        }
        if (Math.abs(ShadeGeometry.blendPadding(740f, 790f, .000001f) - 740f) > .001f)
            throw new AssertionError("Jump at compact/expanded boundary");
        float alpha = 1f;
        for (int i = 100; i >= 0; i--) {
            float next = ShadeGeometry.revealAlpha(i / 100f);
            if (next > alpha || next < 0f || next > 1f)
                throw new AssertionError("Closing alpha does not follow the panel");
            alpha = next;
        }
        if (alpha != 0f || ShadeGeometry.revealAlpha(1f) != 1f)
            throw new AssertionError("Surface stays visible at closure");
        System.out.println("PASS stable layout under translations, scroll/ancestor fallback, continuous compact-to-expanded spacing");
        System.out.println("Host View doubles; actual SystemUI gestures and frame timing are not tested here.");
    }
}
