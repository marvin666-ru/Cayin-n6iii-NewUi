package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

/** Persistent, scrollable library category selector. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class LibraryCategoryStrip extends HorizontalScrollView {
    private static final int[] ICONS = {LibraryIconView.TRACK, LibraryIconView.ALBUM,
            LibraryIconView.ARTIST, LibraryIconView.FOLDER, LibraryIconView.HEART,
            LibraryIconView.PLAYLIST, LibraryIconView.TRACK, LibraryIconView.HEART};

    LibraryCategoryStrip(Context context, Palette palette, List<Integer> order,
                         String[] names, int selectedMode, int savedX,
                         IntConsumer openCategory, IntConsumer rememberScroll) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x00000000);
        background.setCornerRadius(0);
        setBackground(background);
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setPadding(dp(4), dp(3), dp(4), dp(3));
        addView(line, new FrameLayout.LayoutParams(-2, -1));
        View active = null;
        for (int mode : order) {
            boolean selected = selectedMode == mode;
            LinearLayout button = new LinearLayout(context);
            button.setOrientation(LinearLayout.VERTICAL);
            button.setGravity(Gravity.CENTER);
            button.setMinimumWidth(dp(64));
            button.setPadding(dp(10), 0, dp(10), 0);
            button.setSelected(selected);
            button.setFocusable(true);
            button.setContentDescription(names[mode]);
            button.setOnClickListener(v -> openCategory.accept(mode));
            if (selected) {
                active = button;
                GradientDrawable underline = new GradientDrawable();
                underline.setColor(palette.accent);
                android.graphics.drawable.LayerDrawable layer = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{underline});
                layer.setLayerHeight(0, dp(2));
                layer.setLayerGravity(0, Gravity.BOTTOM);
                button.setBackground(layer);
            }
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(-2, -1);
            cell.setMargins(dp(2), 0, dp(2), 0);
            line.addView(button, cell);
            button.addView(new LibraryIconView(context, ICONS[mode], selected ? palette.accent : palette.muted),
                    new LinearLayout.LayoutParams(dp(17), dp(17)));
            TextView label = new TextView(context);
            label.setText(names[mode]);
            label.setTextSize(12);
            label.setTextColor(selected ? palette.accent : palette.muted);
            label.setTypeface(null, android.graphics.Typeface.BOLD);
            label.setGravity(Gravity.CENTER);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            label.setSingleLine(true);
            LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-2, -2);
            labelSize.topMargin = dp(2);
            button.addView(label, labelSize);
        }
        View selected = active;
        post(() -> {
            int x = savedX;
            if (selected != null) {
                int edge = dp(6);
                x = Math.max(selected.getRight() + edge - getWidth(),
                        Math.min(x, selected.getLeft() - edge));
            }
            scrollTo(x, 0);
            rememberScroll.accept(getScrollX());
            setOnScrollChangeListener((view, scrollX, scrollY, oldX, oldY) ->
                    rememberScroll.accept(scrollX));
        });
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
