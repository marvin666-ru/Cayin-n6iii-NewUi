package dev.hificontrol.n6iii.shadeprobe;

import android.app.Activity;
import android.app.Dialog;
import android.os.Bundle;
import android.content.Context;
import android.util.AttributeSet;
import android.widget.CheckedTextView;
import android.widget.PopupWindow;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.Spinner;
import android.widget.ListPopupWindow;
import android.widget.ListView;
import android.widget.TextView;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;
import static dev.hificontrol.n6iii.shadeprobe.ThemePalette.*;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Scoped to Settings. Binds once per preference/layout, never per animation frame. */
public final class SettingsTheme {
    private static final WeakHashMap<View, Drawable> cards = new WeakHashMap<>();
    private static final WeakHashMap<ListView, Boolean> spinnerPopups = new WeakHashMap<>();
    private static final WeakHashMap<View, NodeInfo> nodes = new WeakHashMap<>();

    /** Metadata never retains its weak map key, a View or its Context. */
    private static final class NodeInfo {
        final int resourceId;
        final String name;
        final boolean mainSwitch, legacySwitch, switchCompat, toolbar;
        boolean styled, preference, category, pending;
        NodeInfo(View view) {
            resourceId = view.getId();
            String entry = "";
            if (resourceId != View.NO_ID) {
                try { entry = view.getResources().getResourceEntryName(resourceId); }
                catch (android.content.res.Resources.NotFoundException ignored) { }
            }
            name = entry;
            String type = view.getClass().getName();
            mainSwitch = type.endsWith("MainSwitchBar");
            legacySwitch = type.equals("com.android.settings.widget.SwitchBar");
            switchCompat = type.contains("SwitchCompat");
            toolbar = type.endsWith("Toolbar");
        }
    }

    private static NodeInfo node(View view) {
        NodeInfo info = nodes.get(view);
        if (info == null || info.resourceId != view.getId()) {
            NodeInfo previous = info;
            info = new NodeInfo(view);
            if (previous != null) {
                info.preference = previous.preference;
                info.category = previous.category;
                info.pending = previous.pending;
            }
            nodes.put(view, info);
        }
        return info;
    }

    /** One queued final pass per row, after Cayin's subclass bind has returned. */
    private static void schedule(View view) {
        NodeInfo info = node(view);
        if (info.pending) return;
        info.pending = true;
        WeakReference<View> reference = new WeakReference<>(view);
        view.post(() -> {
            View current = reference.get();
            if (current == null) return;
            NodeInfo latest = node(current);
            latest.pending = false;
            if (latest.preference) stylePreference(current, latest.category);
            else styleTree(current);
        });
    }

    public static void install(ClassLoader loader) {
        XposedBridge.log("HiFi Settings theme loaded");
        XposedHelpers.findAndHookMethod("android.app.Activity", loader,
                "onPostResume", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        Activity activity = (Activity) hook.thisObject;
                        Window window = activity.getWindow();
                        if (window == null) return;
                        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BACKGROUND));
                        window.setStatusBarColor(BACKGROUND);
                        window.setNavigationBarColor(BACKGROUND);
                        View decor = window.getDecorView();
                        decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                                & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                        schedule(decor);
                    }
                });
        // Cayin uses multiple preference adapters. Bind at the common preference
        // layer, then finish after subclass binding has returned on the UI thread.
        hook(loader, "androidx.preference.Preference", "onBindViewHolder",
                "androidx.preference.PreferenceViewHolder", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        View row = (View) XposedHelpers.getObjectField(hook.args[0], "itemView");
                        boolean category = hook.thisObject.getClass().getName().contains("PreferenceCategory");
                        NodeInfo info = node(row);
                        info.preference = true;
                        info.category = category;
                        preparePreferenceSurface(row, category);
                        schedule(row);
                    }
                });
        // Hide the actual preference rather than only changing the getter:
        // optimized Settings code can inline Preference.isVisible().
        XposedHelpers.findAndHookConstructor("com.android.settings.display.darkmode.DarkModePreference",
                loader, Context.class, AttributeSet.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        XposedHelpers.callMethod(hook.thisObject, "setVisible", false);
                    }
                });
        XposedHelpers.findAndHookMethod("androidx.preference.Preference", loader,
                "setVisible", boolean.class, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam hook) {
                        if ("dark_ui_mode".equals(XposedHelpers.callMethod(hook.thisObject, "getKey"))) {
                            hook.args[0] = false;
                        }
                    }
                });
        hook(loader, "com.android.settings.widget.SwitchBar", "setTextViewLabelAndBackground",
                boolean.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        styleLegacySwitch((View) hook.thisObject);
                    }
                });
        // Bind at public state changes rather than the small private background
        // helper, which compiled Settings callers can inline.
        XposedHelpers.findAndHookConstructor("com.android.settingslib.widget.MainSwitchBar", loader,
                Context.class, AttributeSet.class, int.class, int.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        styleMainSwitch((View) hook.thisObject);
                    }
                });
        XposedHelpers.findAndHookMethod("com.android.settingslib.widget.MainSwitchBar", loader,
                "onCheckedChanged", CompoundButton.class, boolean.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        styleMainSwitch((View) hook.thisObject);
                    }
                });
        hook(loader, "com.android.settingslib.widget.MainSwitchBar", "setChecked",
                boolean.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        styleMainSwitch((View) hook.thisObject);
                    }
                });
        hook(loader, "com.android.settingslib.widget.MainSwitchBar", "setEnabled",
                boolean.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        styleMainSwitch((View) hook.thisObject);
                    }
                });
        try {
            XposedHelpers.findAndHookMethod("androidx.preference.PreferenceFragmentCompat", loader,
                    "onViewCreated", View.class, Bundle.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            XposedHelpers.callMethod(hook.thisObject, "setDivider", new Object[]{null});
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFi Settings divider hook unavailable: " + error);
        }
        // Covers late-attached header, recycler and custom Settings layouts.
        hook(loader, "androidx.recyclerview.widget.RecyclerView", "onChildAttachedToWindow",
                View.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        View row = (View) hook.args[0];
                        NodeInfo info = node(row);
                        if (info.preference) preparePreferenceSurface(row, info.category);
                        schedule(row);
                    }
                });
        XposedHelpers.findAndHookMethod("android.widget.Spinner", loader, "onLayout",
                boolean.class, int.class, int.class, int.class, int.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        Spinner spinner = (Spinner) hook.thisObject;
                        if (isSettingsSpinner(spinner) && spinner.getSelectedView() != null) {
                            styleTree(spinner.getSelectedView());
                        }
                    }
                });
        XposedHelpers.findAndHookMethod("android.widget.ListPopupWindow", loader, "show",
                new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam hook) {
                        ListPopupWindow popup = (ListPopupWindow) hook.thisObject;
                        if (popup.getAnchorView() instanceof Spinner
                                && isSettingsSpinner((Spinner) popup.getAnchorView())) {
                            popup.setBackgroundDrawable(surface(popup.getAnchorView(), 10));
                        }
                    }
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        ListPopupWindow popup = (ListPopupWindow) hook.thisObject;
                        if (!(popup.getAnchorView() instanceof Spinner)
                                || !isSettingsSpinner((Spinner) popup.getAnchorView())) return;
                        ListView list = popup.getListView();
                        if (list == null) return;
                        spinnerPopups.put(list, Boolean.TRUE);
                        list.setBackground(surface(list, 10));
                        list.setSelector(new RippleDrawable(RIPPLE, null, surface(list, 10)));
                        styleSpinnerRows(list);
                    }
                });
        XposedHelpers.findAndHookMethod("android.widget.ListView", loader, "layoutChildren",
                new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        ListView list = (ListView) hook.thisObject;
                        if (spinnerPopups.containsKey(list)) styleSpinnerRows(list);
                    }
                });
        XposedHelpers.findAndHookMethod("android.widget.PopupWindow", loader,
                "showAsDropDown", View.class, int.class, int.class, int.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam hook) {
                        View content = ((PopupWindow) hook.thisObject).getContentView();
                        if (content == null) return;
                        content.setBackground(surface(content, 14));
                        styleTree(content);
                        content.post(() -> {
                            if (content.isAttachedToWindow()) styleTree(content);
                        });
                    }
                });
        XposedHelpers.findAndHookMethod("android.app.Dialog", loader, "show", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam hook) {
                Window window = ((Dialog) hook.thisObject).getWindow();
                if (window == null) return;
                window.setBackgroundDrawable(surface(window.getDecorView(), 14));
                styleTree(window.getDecorView());
            }
        });
    }

    private static void hook(ClassLoader loader, String owner, String method,
                             Object argument, XC_MethodHook callback) {
        try {
            Object type = argument instanceof String
                    ? Class.forName((String) argument, false, loader) : argument;
            XposedHelpers.findAndHookMethod(owner, loader, method, type, callback);
        } catch (Throwable error) {
            XposedBridge.log("HiFi Settings optional hook unavailable: " + owner + "." + method + ": " + error);
        }
    }

    private static int dp(View view, int size) {
        return Math.round(view.getResources().getDisplayMetrics().density * size);
    }

    private static GradientDrawable surface(View view, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(SURFACE);
        background.setCornerRadius(dp(view, radius));
        return background;
    }

    // Establish geometry before first layout. The deferred pass only needs to
    // reassert the surface after subclass binding and style its descendants.
    private static void preparePreferenceSurface(View row, boolean category) {
        if (!category) {
            int switchId = row.getResources().getIdentifier("settingslib_main_switch_bar", "id", "com.android.settings");
            View mainSwitch = switchId == 0 ? null : row.findViewById(switchId);
            if (mainSwitch != null && mainSwitch != row && node(mainSwitch).mainSwitch) {
                row.setBackground(null);
                return;
            }
            Drawable background = cards.get(row);
            if (background == null) {
                background = new RippleDrawable(RIPPLE, surface(row, CORNER_RADIUS_DP), surface(row, CORNER_RADIUS_DP));
                cards.put(row, background);
            }
            if (row.getBackground() != background) row.setBackground(background);
            row.setPadding(dp(row, 12), dp(row, 10), dp(row, 12), dp(row, 10));
            row.setMinimumHeight(dp(row, 68));
            ViewGroup.LayoutParams params = row.getLayoutParams();
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                int side = dp(row, 12), gap = dp(row, 3);
                if (margins.leftMargin != side || margins.rightMargin != side
                        || margins.topMargin != gap || margins.bottomMargin != gap) {
                    margins.leftMargin = margins.rightMargin = side;
                    margins.topMargin = margins.bottomMargin = gap;
                    row.setLayoutParams(margins);
                }
            }
        }
    }

    private static void stylePreference(View row, boolean category) {
        preparePreferenceSurface(row, category);
        styleTree(row, true);
        View title = row.findViewById(android.R.id.title);
        if (title instanceof TextView) {
            TextView text = (TextView) title;
            text.setTextColor(TEXT);
            text.setTextSize(category ? 13f : 17f);
            if (category) text.setTypeface(null, Typeface.BOLD);
        }
    }

    private static void styleLegacySwitch(View view) {
        Drawable background = cards.get(view);
        if (background == null) {
            background = surface(view, CORNER_RADIUS_DP);
            cards.put(view, background);
        }
        if (view.getBackground() != background) view.setBackground(background);
        TextView label = (TextView) XposedHelpers.getObjectField(view, "mTextView");
        if (label != null) label.setTextColor(TEXT);
    }

    private static void styleMainSwitch(View view) {
        View frame = (View) XposedHelpers.getObjectField(view, "mFrameView");
        TextView label = (TextView) XposedHelpers.getObjectField(view, "mTextView");
        if (frame != null) {
            for (View parent = frame; parent != view && parent.getParent() instanceof View; ) {
                parent = (View) parent.getParent();
                if (parent.getBackground() != null) parent.setBackground(null);
            }
            Drawable background = cards.get(frame);
            if (background == null) {
                background = surface(frame, CORNER_RADIUS_DP);
                cards.put(frame, background);
            }
            if (frame.getBackground() != background) frame.setBackground(background);
        }
        if (label != null) label.setTextColor(TEXT);
    }

    private static boolean isSettingsSpinner(Spinner spinner) {
        String name = node(spinner).name;
        return "filter_spinner".equals(name) || "spinner".equals(name);
    }

    private static void styleSpinnerRows(ListView list) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getBackground() != null) row.setBackground(null);
            styleTree(row);
        }
    }

    private static void styleSpinner(Spinner spinner) {
        Drawable arrow = new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path triangle = new Path();
            @Override public void draw(Canvas canvas) {
                Rect bounds = getBounds();
                paint.setColor(FOREGROUND);
                triangle.reset();
                triangle.moveTo(bounds.left, bounds.top);
                triangle.lineTo(bounds.right, bounds.top);
                triangle.lineTo(bounds.exactCenterX(), bounds.bottom);
                triangle.close();
                canvas.drawPath(triangle, paint);
            }
            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
            @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
        LayerDrawable background = new LayerDrawable(new Drawable[] {surface(spinner, 10), arrow});
        background.setLayerSize(1, dp(spinner, 8), dp(spinner, 5));
        background.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
        background.setLayerInsetEnd(1, dp(spinner, 12));
        spinner.setBackgroundTintList(null);
        spinner.setBackground(new RippleDrawable(RIPPLE, background, surface(spinner, 10)));
        spinner.setPaddingRelative(dp(spinner, 10), spinner.getPaddingTop(), dp(spinner, 26), spinner.getPaddingBottom());
        spinner.setPopupBackgroundDrawable(surface(spinner, 10));
    }

    private static void styleTree(View view) { styleTree(view, false); }

    private static void styleTree(View view, boolean preferenceRoot) {
        NodeInfo info = node(view);
        // Managed rows have their own final bind pass. A decor/parent traversal
        // must not style them a second time or race a pending subclass bind.
        if (info.preference && !preferenceRoot) return;
        String id = info.name;
        boolean first = !info.styled;
        if (info.mainSwitch) styleMainSwitch(view);
        else if (info.legacySwitch) styleLegacySwitch(view);
        if (first && (id.equals("action_bar") || id.equals("action_bar_container")
                || id.equals("app_bar") || id.equals("appbar") || id.equals("toolbar")
                || info.toolbar || id.equals("settings_homepage_container")
                || id.equals("homepage_container") || id.equals("main_content_scrollable_container")
                || id.equals("main_content") || id.equals("container_material")
                || id.equals("list_container") || id.equals("recycler_view") || id.equals("pinned_header"))) {
            view.setBackgroundColor(BACKGROUND);
        }
        if (view instanceof Spinner && first && isSettingsSpinner((Spinner) view)) {
            styleSpinner((Spinner) view);
        }
        if (view instanceof CompoundButton) {
            CompoundButton button = (CompoundButton) view;
            button.setTextColor(TEXT);
            if (first) {
                if (button instanceof Switch) {
                    ((Switch) button).setTrackTintList(TRACK);
                    ((Switch) button).setThumbTintList(THUMB);
                } else if (info.switchCompat) {
                    XposedHelpers.callMethod(view, "setTrackTintList", TRACK);
                    XposedHelpers.callMethod(view, "setThumbTintList", THUMB);
                } else button.setButtonTintList(CHECKABLE);
            }
        } else if (view instanceof TextView) {
            TextView text = (TextView) view;
            // Keep error/warning labels semantically distinct.
            if (!id.contains("error") && !id.contains("warning")) {
                if (id.equals("summary") || id.equals("text2") || id.contains("subtitle")) {
                    if (text.getCurrentTextColor() != SECONDARY) text.setTextColor(SECONDARY);
                } else text.setTextColor(TEXT);
            }
            if (first && view instanceof CheckedTextView) {
                ((CheckedTextView) view).setCheckMarkTintList(CHECKABLE);
            }
            if (id.equals("summary")) text.setTextSize(12f);
            if (id.equals("homepage_title")) {
                text.setTextSize(26f);
                text.setTypeface(null, Typeface.BOLD);
            }
            if (first && view instanceof Button && !(view instanceof EditText)) {
                view.setBackground(new RippleDrawable(RIPPLE, surface(view, 12), surface(view, 12)));
            }
            if (first && view instanceof EditText) view.setBackgroundTintList(INPUT_LINE);
        } else if (view instanceof ImageView && first) {
            // Preference/navigation glyphs only; leave photos, QR codes and diagrams intact.
            if (id.equals("icon") || id.contains("search") || id.contains("home")
                    || id.contains("expand") || id.contains("arrow") || id.equals("widget_frame")) {
                Drawable image = ((ImageView) view).getDrawable();
                if (image != null && image.getIntrinsicWidth() <= dp(view, 40)) {
                    ((ImageView) view).setImageTintList(WHITE);
                }
            }
        } else if (view instanceof SeekBar && first) {
            SeekBar slider = (SeekBar) view;
            slider.setProgressTintList(ACTIVE);
            slider.setThumbTintList(ACTIVE);
            slider.setProgressBackgroundTintList(CONTROL_TRACK);
        }
        info.styled = true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleTree(group.getChildAt(i));
        }
    }
}
