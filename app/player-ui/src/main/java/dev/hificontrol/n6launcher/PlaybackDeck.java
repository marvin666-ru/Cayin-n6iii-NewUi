package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;

/** Playback controls for the local player and external media sessions. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PlaybackDeck extends LinearLayout {
    private final Palette palette;
    private final boolean hasModeButtons;

    PlaybackDeck(Context context, Palette palette, boolean hasModeButtons) {
        super(context);
        this.palette = palette;
        this.hasModeButtons = hasModeButtons;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(5), 0, dp(5), 0);
    }

    TransportButton addTransport(int symbol, boolean primary, Runnable action) {
        TransportButton button = new TransportButton(getContext(), symbol,
                primary ? palette.background : Palette.ICON, dp(primary ? 17 : 15));
        int width = primary ? dp(52) : hasModeButtons ? 0 : dp(62);
        LayoutParams params = new LayoutParams(width, dp(52), width == 0 ? 1 : 0);
        params.leftMargin = params.rightMargin = dp(3);
        if (primary) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Palette.ICON);
            button.setBackground(ripple(circle, palette.accent));
        } else button.setBackground(flatKey(palette, dp(11)));
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        addView(button, params);
        return button;
    }

    PlayerSideButton addMode(int symbol, Runnable action) {
        PlayerSideButton button = new PlayerSideButton(getContext(), symbol);
        LayoutParams params = new LayoutParams(0, dp(52), 1);
        params.leftMargin = params.rightMargin = dp(3);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        styleModeButton(button, palette, false);
        addView(button, params);
        return button;
    }

    static void styleModeButton(PlayerSideButton button, Palette palette, boolean active) {
        if (button == null || (Integer.valueOf(palette.accent).equals(button.getTag())
                && active == button.isSelected())) return;
        float density = button.getResources().getDisplayMetrics().density;
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(10 * density);
        GradientDrawable indicator = null;
        if (active) {
            indicator = new GradientDrawable();
            indicator.setCornerRadius(density);
            indicator.setColor(palette.accent);
            indicator.setSize(Math.round(10 * density), Math.max(1, Math.round(2 * density)));
        }
        LayerDrawable surface = null;
        if (indicator != null) {
            surface = new LayerDrawable(new Drawable[]{indicator});
            surface.setLayerGravity(0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            surface.setLayerInsetBottom(0, Math.round(4 * density));
        }
        button.setBackground(new RippleDrawable(pressColor(palette.accent), surface, mask));
        button.setSelected(active);
        button.setTag(palette.accent);
    }

    static Drawable flatKey(Palette palette, int radius) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radius);
        return new RippleDrawable(pressColor(palette.accent), null, mask);
    }

    static Drawable selectedKey(Palette palette, int radius) {
        GradientDrawable key = new GradientDrawable();
        key.setColor(blend(palette.panel, palette.accent, .13f));
        key.setCornerRadius(radius);
        return ripple(key, palette.accent);
    }

    private static Drawable ripple(Drawable surface, int color) {
        return new RippleDrawable(pressColor(color), surface, null);
    }

    private static ColorStateList pressColor(int color) {
        return ColorStateList.valueOf((color & 0x00ffffff) | 0x38000000);
    }

    private static int blend(int from, int to, float fraction) {
        float base = 1 - fraction;
        return Color.rgb(Math.round(Color.red(from) * base + Color.red(to) * fraction),
                Math.round(Color.green(from) * base + Color.green(to) * fraction),
                Math.round(Color.blue(from) * base + Color.blue(to) * fraction));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
