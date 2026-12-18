package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Volume card matching the SystemUI skin, with an accessible, draggable level control. */
@android.annotation.SuppressLint("ViewConstructor") // Created programmatically with explicit actions, never from XML.
final class CompactVolumePanel extends LinearLayout {
    final SeekBar slider;
    private final TextView title, number;
    private final java.text.NumberFormat numbers;

    CompactVolumePanel(Context context, Palette palette, Runnable decrease, Runnable increase) {
        super(context);
        numbers = java.text.NumberFormat.getIntegerInstance(context.getResources().getConfiguration().getLocales().get(0));
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(10), dp(16), dp(8));
        setBackground(rounded(palette.panel, 14));
        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        title = label(13, palette.text);
        heading.addView(title, new LayoutParams(0, dp(24), 1));
        number = label(16, palette.text);
        number.setGravity(Gravity.CENTER);
        heading.addView(number, new LayoutParams(dp(52), dp(24)));
        addView(heading);
        LinearLayout controls = new LinearLayout(context);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.addView(button(false, palette, decrease), new LayoutParams(dp(36), dp(36)));
        slider = new SeekBar(context);
        slider.setThumb(null);
        slider.setThumbOffset(0);
        slider.setSplitTrack(false);
        slider.setPadding(0, 0, 0, 0);
        slider.setMinHeight(dp(5));
        slider.setMaxHeight(dp(5));
        ClipDrawable fill = new ClipDrawable(rounded(palette.accent, 3), Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable track = new LayerDrawable(new Drawable[]{rounded(0xff49494f, 3), fill});
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        slider.setProgressDrawable(track);
        LayoutParams bar = new LayoutParams(0, dp(40), 1);
        bar.setMargins(dp(12), 0, dp(12), 0);
        controls.addView(slider, bar);
        controls.addView(button(true, palette, increase), new LayoutParams(dp(36), dp(36)));
        addView(controls, new LayoutParams(-1, dp(40)));
    }

    void update(String heading, int value, int maximum) {
        title.setText(heading);
        if (!slider.isPressed()) number.setText(numbers.format(value));
        slider.setContentDescription(heading);
        slider.setMax(maximum);
        if (!slider.isPressed()) slider.setProgress(value);
    }

    void preview(int value) { number.setText(numbers.format(value)); }

    private TextView label(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size); view.setTextColor(color); view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        return view;
    }

    private View button(boolean plus, Palette palette, Runnable action) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(palette.text); paint.setStrokeWidth(dp(2)); paint.setStrokeCap(Paint.Cap.ROUND);
        View button = new View(getContext()) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float x = getWidth() / 2f, y = getHeight() / 2f, size = dp(5.4f);
                canvas.drawLine(x - size, y, x + size, y, paint);
                if (plus) canvas.drawLine(x, y - size, x, y + size, paint);
            }
        };
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffc79f),
                rounded(palette.line, 10), null));
        button.setContentDescription(UiText.get(plus ? R.string.hifi_increase_volume : R.string.hifi_decrease_volume));
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(radius)); return shape;
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
