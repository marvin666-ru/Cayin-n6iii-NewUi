package dev.hificontrol.n6iii.shadeprobe;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Compact skin for Cayin's SystemUI volume window; the native buttons keep their listeners. */
public final class VolumeTheme {
    private static final WeakHashMap<Dialog, WeakReference<Binding>> bindings = new WeakHashMap<>();

    public static void install(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod("android.app.Dialog", loader, "show", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam hook) {
                    Dialog dialog = (Dialog) hook.thisObject;
                    WeakReference<Binding> reference = bindings.get(dialog);
                    Binding binding = reference == null ? null : reference.get();
                    try {
                        if (binding == null) {
                            binding = Binding.find(dialog);
                            if (binding == null) return;
                            binding.prepare();
                            bindings.put(dialog, new WeakReference<>(binding));
                        }
                        binding.show(dialog);
                    } catch (Throwable error) {
                        XposedBridge.log("HiFiShade native volume skin failed: " + error);
                    }
                }
            });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade native volume hook unavailable: " + error);
        }
    }

    private static final class Binding implements TextWatcher {
        private final Context context;
        private final ViewGroup root;
        private final ImageButton less, more;
        private final FrameLayout numberContainer;
        private final TextView number;
        private ProgressBar level;
        private int maximum;

        private Binding(ViewGroup root, ImageButton less, ImageButton more,
                        FrameLayout numberContainer, TextView number) {
            this.context = root.getContext();
            this.root = root; this.less = less; this.more = more;
            this.numberContainer = numberContainer; this.number = number;
        }

        static Binding find(Dialog dialog) {
            Window window = dialog.getWindow();
            if (window == null) return null;
            View decor = window.getDecorView();
            Context context = decor.getContext();
            View root = find(decor, context, "container_volume");
            View less = find(decor, context, "volume_subtract");
            View more = find(decor, context, "volume_add");
            View container = find(decor, context, "container_text");
            View number = find(decor, context, "volume_text");
            if (!(root instanceof ViewGroup) || !(less instanceof ImageButton)
                    || !(more instanceof ImageButton) || !(container instanceof FrameLayout)
                    || !(number instanceof TextView)) return null;
            return new Binding((ViewGroup) root, (ImageButton) less, (ImageButton) more,
                    (FrameLayout) container, (TextView) number);
        }

        private static View find(View root, Context context, String name) {
            int id = context.getResources().getIdentifier(name, "id", "com.android.systemui");
            return id == 0 ? null : root.findViewById(id);
        }

        void prepare() {
            boolean russian = "ru".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(10), dp(16), dp(8));
            card.setBackground(rounded(ThemePalette.SURFACE, 14));
            card.setElevation(dp(12));
            LinearLayout heading = new LinearLayout(context);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(context);
            title.setText(russian ? "Громкость" : "Volume");
            title.setTextColor(ThemePalette.FOREGROUND); title.setTextSize(13);
            heading.addView(title, new LinearLayout.LayoutParams(0, dp(24), 1));

            // Keep both native IDs and view instances: SystemUI continues to update
            // the number and handle limits, routing, button clicks and long presses.
            for (int i = 0; i < root.getChildCount(); i++) root.getChildAt(i).setVisibility(View.GONE);
            detach(numberContainer); numberContainer.setVisibility(View.VISIBLE);
            numberContainer.setMinimumWidth(0); numberContainer.setMinimumHeight(0);
            number.setTextSize(16); number.setTextColor(ThemePalette.FOREGROUND);
            number.setGravity(Gravity.CENTER);
            number.setLayoutParams(new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            heading.addView(numberContainer, new LinearLayout.LayoutParams(dp(52), dp(24)));
            card.addView(heading);
            LinearLayout controls = new LinearLayout(context);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            styleButton(less, false, russian ? "Уменьшить громкость" : "Decrease volume");
            controls.addView(less, new LinearLayout.LayoutParams(dp(36), dp(36)));
            level = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            GradientDrawable track = rounded(ThemePalette.PROGRESS_TRACK, 3);
            ClipDrawable fill = new ClipDrawable(rounded(ThemePalette.ACCENT, 3), Gravity.LEFT,
                    ClipDrawable.HORIZONTAL);
            LayerDrawable progress = new LayerDrawable(new Drawable[]{track, fill});
            progress.setId(0, android.R.id.background); progress.setId(1, android.R.id.progress);
            level.setProgressDrawable(progress);
            level.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(0, dp(5), 1);
            bar.setMargins(dp(12), 0, dp(12), 0); controls.addView(level, bar);
            styleButton(more, true, russian ? "Увеличить громкость" : "Increase volume");
            controls.addView(more, new LinearLayout.LayoutParams(dp(36), dp(36)));
            card.addView(controls, new LinearLayout.LayoutParams(-1, dp(40)));
            root.setMinimumHeight(0); root.setMinimumWidth(0);
            ViewGroup.LayoutParams rootSize = root.getLayoutParams();
            if (rootSize != null) {
                rootSize.width = ViewGroup.LayoutParams.MATCH_PARENT;
                rootSize.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                root.setLayoutParams(rootSize);
            }
            root.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            root.addView(card, new ViewGroup.LayoutParams(-1, -2));
            number.addTextChangedListener(this);
        }

        void show(Dialog dialog) {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            maximum = audio == null ? 100 : audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            update();
            Window window = dialog.getWindow();
            if (window == null) return;
            WindowManager.LayoutParams params = window.getAttributes();
            int width = context.getResources().getDisplayMetrics().widthPixels - dp(32);
            params.width = width; params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; params.y = dp(48);
            params.dimAmount = 0f;
            params.flags &= ~(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                    | WindowManager.LayoutParams.FLAG_FULLSCREEN);
            // A compact volume overlay must not become the focused window or
            // take system-bar control away from Spotify/the underlying app.
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            params.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE;
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setAttributes(params);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            dialog.setCanceledOnTouchOutside(true);
        }

        private void styleButton(ImageButton button, boolean plus, String description) {
            detach(button); button.setVisibility(View.VISIBLE);
            button.setPadding(dp(9), dp(9), dp(9), dp(9));
            button.setMinimumWidth(0); button.setMinimumHeight(0);
            button.setImageDrawable(new Mark(plus, context.getResources().getDisplayMetrics().density));
            button.setImageTintList(ThemePalette.WHITE);
            button.setBackgroundTintList(null);
            button.setBackground(new RippleDrawable(ThemePalette.RIPPLE,
                    rounded(ThemePalette.ICON_SURFACE, 10), null));
            button.setContentDescription(description);
        }

        private void update() {
            String text = number.getText().toString().trim();
            try { level.setMax(Math.max(1, maximum)); level.setProgress(Math.max(0, Integer.parseInt(text))); }
            catch (NumberFormatException ignored) { /* Keep the native label for unknown volume states. */ }
        }
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { update(); }
        @Override public void afterTextChanged(Editable value) { }
        private void detach(View view) {
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        }
        private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
        private GradientDrawable rounded(int color, int radius) {
            GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(dp(radius));
            return shape;
        }
    }

    private static final class Mark extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean plus;
        Mark(boolean plus, float density) {
            this.plus = plus; paint.setColor(ThemePalette.FOREGROUND);
            paint.setStrokeWidth(2f * density); paint.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override public void draw(Canvas canvas) {
            float x = getBounds().exactCenterX(), y = getBounds().exactCenterY();
            float size = Math.min(getBounds().width(), getBounds().height()) * .3f;
            canvas.drawLine(x - size, y, x + size, y, paint);
            if (plus) canvas.drawLine(x, y - size, x, y + size, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
