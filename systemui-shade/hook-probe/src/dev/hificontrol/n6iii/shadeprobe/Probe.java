package dev.hificontrol.n6iii.shadeprobe;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.RippleDrawable;
import android.service.notification.StatusBarNotification;
import java.util.WeakHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.lang.ref.WeakReference;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.TextClock;
import android.widget.Toolbar;
import android.util.Log;
import android.text.TextUtils;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import de.robv.android.xposed.XC_MethodHook;

public final class Probe implements IXposedHookLoadPackage {
    private static final int SHADE_CARD_COLOR = ThemePalette.SURFACE;
    private static final int SHADE_CORNER_RADIUS_DP = ThemePalette.CORNER_RADIUS_DP;
    private static boolean quickSettingsExpanded;
    private static final Float NO_OVER_EXPANSION = 0f;
    private static WeakReference<Object> notificationScrimController = new WeakReference<>(null);
    private static java.lang.reflect.Field notificationScrimState;
    private static java.lang.reflect.Field notificationScrimExpansion;
    private static java.lang.ref.WeakReference<LinearLayout> expandedPanel = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<View> brightnessSlider = new java.lang.ref.WeakReference<>(null);
    private static float shadeExpansion;
    private static boolean shadePanelVisible;
    private static float shadePanelFraction;
    private static boolean shadeMotionPending;
    private static float appliedShadeExpansion = Float.NaN;
    private static int appliedPanelWidth, appliedPagerHeight, appliedSlotTop, appliedSliderTop;
    private static WeakReference<Object> motionAnimator = new WeakReference<>(null);
    private static WeakReference<View> compactBrightnessSlot = new WeakReference<>(null);
    private static WeakReference<View> expandedPager = new WeakReference<>(null);
    private static WeakReference<View> expandedHeader = new WeakReference<>(null);
    private static WeakReference<View> expandedFooter = new WeakReference<>(null);
    private static final int[] motionLocation = new int[2];
    private static final Rect motionPagerClip = new Rect();
    private static final Rect appliedPagerClip = new Rect();
    private static WeakReference<LinearLayout> preparedQuickPanel = new WeakReference<>(null);
    private static int preparedDensityDpi;
    private static int expandedBrightnessIndex;
    private static ViewGroup.LayoutParams expandedBrightnessParams;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam params) {
        if ("com.android.settings".equals(params.packageName)) {
            SettingsTheme.install(params.classLoader);
            return;
        }
        if (!"com.android.systemui".equals(params.packageName)) return;
        XposedBridge.log("HiFiShadeProbe loaded in " + params.processName);
        VolumeTheme.install(params.classLoader);
        hookNotificationCards(params.classLoader);
        hookNotificationFooter(params.classLoader);
        hookPanelVisibility(params.classLoader);
        hookCompactOvershoot(params.classLoader);
        hookNotificationBoundaries(params.classLoader);
        hookNotificationBackdrop(params.classLoader);
        hookMediaSwipeDismissal(params.classLoader);
        hookNotificationGuts(params.classLoader);
        hookEditButtonTouch(params.classLoader);
        hookCustomizerColors(params.classLoader);
        hookHiddenEditorTiles(params.classLoader);
        try {
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.QSAnimator",
                    params.classLoader, "setPosition", float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (expandedPanel.get() == null) return;
                            // The stock morph assumes horizontal tiles. Do not run its
                            // height/translation animators on our vertical tile layout.
                            prepareMotionAnimator(hook.thisObject);
                            hook.setResult(null);
                        }
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            if (expandedPanel.get() != null) requestShadeMotion();
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.QSAnimator",
                    params.classLoader, "updateAnimators", new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (expandedPanel.get() == null) return;
                            // Native onLayoutChange rebuilds tile/height animators. Our
                            // setPosition hook never uses them, and rebuilding/resetting
                            // their heights during a collapse adds unnecessary layout work.
                            prepareMotionAnimator(hook.thisObject);
                            appliedShadeExpansion = Float.NaN;
                            requestShadeMotion();
                            hook.setResult(null);
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.QSFragment",
                    params.classLoader, "setQsExpansion", float.class, float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            shadeExpansion = Math.max(0f, Math.min(1f, (Float) hook.args[0]));
                        }
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            shadeExpansion = Math.max(0f, Math.min(1f, (Float) hook.args[0]));
                            requestShadeMotion();
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.PagedTileLayout",
                    params.classLoader, "onMeasure", int.class, int.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (XposedHelpers.getIntField(hook.thisObject, "mMinRows") != 2) {
                                XposedHelpers.callMethod(hook.thisObject, "setMinRows", 2);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.SideLabelTileLayout",
                    params.classLoader, "updateMaxRows", int.class, int.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (hook.thisObject.getClass().getName().contains("QuickQSPanel")) return;
                            XposedHelpers.setIntField(hook.thisObject, "mMaxAllowedRows", 2);
                            XposedHelpers.setIntField(hook.thisObject, "mMinRows", 2);
                        }
                    });
            Class<?> iconClass = Class.forName(
                    "com.android.systemui.plugins.qs.QSIconView", false, params.classLoader);
            XposedHelpers.findAndHookConstructor(
                    "com.android.systemui.qs.tileimpl.QSTileViewImpl",
                    params.classLoader, Context.class, iconClass, boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            boolean quickTile = Boolean.TRUE.equals(hook.args[2]);
                            LinearLayout tile = (LinearLayout) hook.thisObject;
                            if (tile.getChildCount() < 2) return;
                            View icon = tile.getChildAt(0);
                            View labels = tile.getChildAt(1);
                            int iconSize = dp(tile.getContext(), quickTile ? 36 : 46);
                            tile.setOrientation(LinearLayout.VERTICAL);
                            tile.setGravity(Gravity.CENTER_HORIZONTAL);
                            tile.setPadding(0, dp(tile.getContext(), quickTile ? 5 : 2),
                                    0, dp(tile.getContext(), quickTile ? 0 : 2));
                            tile.removeView(icon);
                            FrameLayout iconFrame = new FrameLayout(tile.getContext());
                            iconFrame.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
                            FrameLayout.LayoutParams innerIcon = new FrameLayout.LayoutParams(
                                    dp(tile.getContext(), quickTile ? 22 : 28),
                                    dp(tile.getContext(), quickTile ? 22 : 28), Gravity.CENTER);
                            iconFrame.addView(icon, innerIcon);
                            tile.addView(iconFrame, 0);
                            if (quickTile) iconFrame.setTranslationY(dp(tile.getContext(), 7));
                            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT);
                            labelParams.topMargin = dp(tile.getContext(), quickTile ? 3 : 4);
                            labels.setLayoutParams(labelParams);
                            if (labels instanceof LinearLayout) {
                                LinearLayout container = (LinearLayout) labels;
                                container.setGravity(Gravity.CENTER_HORIZONTAL);
                                for (int i = 0; i < container.getChildCount(); i++) {
                                    View child = container.getChildAt(i);
                                    if (child instanceof TextView) {
                                        ((TextView) child).setGravity(Gravity.CENTER);
                                    }
                                }
                            }
                            for (int i = 2; i < tile.getChildCount(); i++) {
                                tile.getChildAt(i).setVisibility(View.GONE);
                            }
                            GradientDrawable circle = new GradientDrawable();
                            circle.setShape(GradientDrawable.OVAL);
                            circle.setColor(ThemePalette.ICON_SURFACE);
                            iconFrame.setBackground(circle);
                            tile.setBackground(null);
                            TextView title = (TextView) XposedHelpers.getObjectField(tile, "label");
                            title.setTextColor(Color.WHITE);
                            if (quickTile) {
                                title.setTranslationX(-dp(tile.getContext(), 3));
                                title.setTranslationY(dp(tile.getContext(), 7));
                                title.setSingleLine(true);
                                title.setEllipsize(TextUtils.TruncateAt.END);
                                title.setTextSize(8.5f);
                            }
                            TextView subtitle = (TextView) XposedHelpers.getObjectField(tile, "secondaryLabel");
                            if (subtitle != null) {
                                subtitle.setTextColor(ThemePalette.SECONDARY);
                                if (quickTile) subtitle.setVisibility(View.GONE);
                            }
                            if (!quickTile) alignExpandedTile(tile);
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.tileimpl.QSTileViewImpl",
                    params.classLoader, "updateResources", new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            LinearLayout tile = (LinearLayout) hook.thisObject;
                            if (tile.getChildCount() == 0) return;
                            View icon = tile.getChildAt(0);
                            if (icon.getLayoutParams().height == dp(tile.getContext(), 46)) alignExpandedTile(tile);
                        }
                    });
            // Verified against the Android 12 SystemUI APK read from the N6iii.
            // Supply the native animator's target tint instead of painting over it after binding.
            try {
                // Cayin also calls the static color resolver directly for some quick icons.
                XposedHelpers.findAndHookMethod("com.android.systemui.qs.tileimpl.QSIconViewImpl",
                        params.classLoader, "getIconColorForState", Context.class, int.class,
                        new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam hook) {
                                hook.setResult(ThemePalette.iconColor((Integer) hook.args[1]));
                            }
                        });
                XposedHelpers.findAndHookMethod("com.android.systemui.qs.tileimpl.QSIconViewImpl",
                        params.classLoader, "getColor", int.class, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam hook) {
                                hook.setResult(ThemePalette.iconColor((Integer) hook.args[0]));
                            }
                        });
            } catch (Throwable error) {
                XposedBridge.log("HiFiShade native tile color hook unavailable: " + error);
            }
            Class<?> tileState = Class.forName(
                    "com.android.systemui.plugins.qs.QSTile$State", false, params.classLoader);
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.tileimpl.QSTileViewImpl",
                    params.classLoader, "handleStateChanged", tileState,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                LinearLayout tile = (LinearLayout) hook.thisObject;
                                if (tile.getChildCount() < 2) return;
                                View iconFrame = tile.getChildAt(0);
                                if (!(iconFrame.getBackground() instanceof GradientDrawable)) return;
                                GradientDrawable circle = (GradientDrawable) iconFrame.getBackground();
                                int state = XposedHelpers.getIntField(hook.args[0], "state");
                                int color = state == 2 ? ThemePalette.ACTIVE_SURFACE : ThemePalette.ICON_SURFACE;
                                if (circle.getColor() == null || circle.getColor().getDefaultColor() != color) {
                                    circle.setColor(color);
                                }
                                tile.setBackground(null);
                                if (tile.getClass().getName().equals("com.android.systemui.qs.customize.CustomizeTileView")) {
                                    styleEditTile(tile);
                                }
                                TextView title = (TextView) XposedHelpers.getObjectField(tile, "label");
                                int titleColor = state == 0 ? 0xff77797f : ThemePalette.FOREGROUND;
                                if (title != null && title.getCurrentTextColor() != titleColor) title.setTextColor(titleColor);
                                TextView subtitle = (TextView) XposedHelpers.getObjectField(tile, "secondaryLabel");
                                if (subtitle != null && subtitle.getCurrentTextColor() != ThemePalette.SECONDARY) subtitle.setTextColor(ThemePalette.SECONDARY);
                                View side = (View) XposedHelpers.getObjectField(tile, "sideView");
                                if (side != null && side.getVisibility() != View.GONE) side.setVisibility(View.GONE);
                            } catch (Throwable error) {
                                XposedBridge.log("HiFiShadeProbe tile update failed: " + error);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.QuickQSPanel$QQSSideLabelTileLayout",
                    params.classLoader, "onMeasure", int.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            XposedHelpers.setIntField(hook.thisObject, "mResourceColumns", 5);
                            XposedHelpers.callMethod(hook.thisObject, "setMaxColumns", 5);
                            View row = (View) hook.thisObject;
                            int sidePadding = dp(row.getContext(), 3);
                            if (row.getPaddingLeft() != sidePadding
                                    || row.getPaddingRight() != sidePadding) {
                                row.setPadding(sidePadding, row.getPaddingTop(),
                                        sidePadding, row.getPaddingBottom());
                            }
                            View slot = compactBrightnessSlot.get();
                            boolean joined = slot != null && slot.getParent() == row.getParent();
                            if (joined) {
                                if (row.getBackground() != null) row.setBackground(null);
                            } else if (row.getBackground() == null) {
                                row.setBackground(card(row.getContext(), SHADE_CARD_COLOR, SHADE_CORNER_RADIUS_DP));
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.QSPanel",
                    params.classLoader, "onMeasure", int.class, int.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (expandedPanel.get() != hook.thisObject) return;
                            View slider = brightnessSlider.get();
                            if (slider != null && slider.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                                ((ViewGroup.MarginLayoutParams) slider.getLayoutParams()).topMargin = -dp(slider.getContext(), 16);
                            }
                        }
                    });
            // QSPanel hardcodes four expanded columns when it switches layouts,
            // overriding the five-column resource value. Keep the pager in sync.
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.PagedTileLayout", params.classLoader,
                    "setMaxColumns", int.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            hook.args[0] = 5;
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.QSPanel", params.classLoader,
                    "onFinishInflate", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            View panel = (View) hook.thisObject;
                            if (!panel.getClass().getName().equals("com.android.systemui.qs.QSPanel")) return;
                            panel.post(() -> styleExpandedPanel((LinearLayout) panel));
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.QuickStatusBarHeader", params.classLoader,
                    "setExpanded", boolean.class,
                    Class.forName("com.android.systemui.qs.QuickQSPanelController", false, params.classLoader),
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            View header = (View) hook.thisObject;
                            boolean expanded = Boolean.TRUE.equals(hook.args[0]);
                            quickSettingsExpanded = expanded;
                            shadeReferences(header.getRootView()).invalidateGeometry();
                            requestShadeMotion();
                            View duplicateDate = findDescendant((ViewGroup) header,
                                    "date_container");
                            if (duplicateDate != null) {
                                duplicateDate.setVisibility(expanded ? View.GONE : View.VISIBLE);
                                if (!expanded) {
                                    ViewGroup parent = (ViewGroup) duplicateDate.getParent();
                                    parent.setClipChildren(false);
                                    parent.setClipToPadding(false);
                                    ((ViewGroup) header).setClipChildren(false);
                                    duplicateDate.post(() -> {
                                        duplicateDate.setTranslationX(
                                                dp(header.getContext(), 16) - duplicateDate.getLeft());
                                        duplicateDate.setTranslationY(dp(header.getContext(), 26));
                                    });
                                }
                            }
                            View statusRow = findDescendant((ViewGroup) header,
                                    "quick_qs_status_icons");
                            if (statusRow instanceof ViewGroup) {
                                View duplicateClock = findDescendant((ViewGroup) statusRow, "clock");
                                if (duplicateClock != null) {
                                    duplicateClock.setVisibility(View.GONE);
                                    duplicateClock.setAlpha(0f);
                                }
                                View rightIcons = findDescendant((ViewGroup) statusRow, "rightLayout");
                                if (rightIcons != null) {
                                    rightIcons.setTranslationY(expanded
                                            ? -dp(header.getContext(), 48) : 0f);
                                }
                            }
                        }
                    });
            // Cayin puts its audio indicators in the left side of the status bar.
            // Android's heads-up ticker uses that same space. The notification card
            // remains available; only the duplicate one-line ticker is suppressed.
            Class<?> notificationEntry = Class.forName(
                    "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                    false, params.classLoader);
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.HeadsUpStatusBarView", params.classLoader,
                    "setEntry", notificationEntry, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                TextView ticker = (TextView) XposedHelpers.getObjectField(
                                        hook.thisObject, "mTextView");
                                if (ticker != null) ticker.setVisibility(View.GONE);
                            } catch (Throwable error) {
                                XposedBridge.log("HiFiShade heads-up ticker styling failed: " + error);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.tileimpl.QSTileViewImpl",
                    params.classLoader, "setLabelColor", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            TextView label = (TextView) XposedHelpers.getObjectField(hook.thisObject, "label");
                            if (label != null && label.getCurrentTextColor() != Color.WHITE) label.setTextColor(Color.WHITE);
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.tileimpl.QSTileViewImpl",
                    params.classLoader, "setSecondaryLabelColor", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            TextView label = (TextView) XposedHelpers.getObjectField(
                                    hook.thisObject, "secondaryLabel");
                            if (label != null && label.getCurrentTextColor() != ThemePalette.SECONDARY) label.setTextColor(ThemePalette.SECONDARY);
                        }
                    });
            Class<?> mediaData = Class.forName(
                    "com.android.systemui.media.MediaData", false, params.classLoader);
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.media.MediaControlPanel",
                    params.classLoader, "bindPlayer", mediaData, String.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                Object holder = XposedHelpers.getObjectField(
                                        hook.thisObject, "mPlayerViewHolder");
                                if (holder == null) return;
                                View root = (View) holder.getClass().getMethod("getPlayer").invoke(holder);
                                root.post(() -> {
                                    try {
                                        styleMedia(root);
                                    } catch (Throwable error) {
                                        XposedBridge.log("HiFiShade media styling failed: " + Log.getStackTraceString(error));
                                    }
                                });
                            } catch (Throwable error) {
                                XposedBridge.log("HiFiShade media hook failed: " + error);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.settings.brightness.BrightnessSliderView",
                    params.classLoader, "onFinishInflate",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                View sliderView = (View) hook.thisObject;
                                SeekBar seek = (SeekBar) XposedHelpers.getObjectField(
                                        sliderView, "mSlider");
                                int height = dp(sliderView.getContext(), 26);
                                seek.setProgressDrawable(new BrightnessBarDrawable(height));
                                seek.setThumb(null);
                                seek.setPadding(dp(sliderView.getContext(), 14), 0,
                                        dp(sliderView.getContext(), 14), 0);
                                seek.setMinimumHeight(height);
                                ViewGroup.LayoutParams layout = seek.getLayoutParams();
                                layout.height = height;
                                seek.setLayoutParams(layout);
                            } catch (Throwable error) {
                                XposedBridge.log("HiFiShade brightness styling failed: "
                                        + Log.getStackTraceString(error));
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.qs.QSFooterView", params.classLoader,
                    "updateVisibilities", boolean.class, boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                View buildText = (View) XposedHelpers.getObjectField(
                                        hook.thisObject, "mBuildText");
                                if (buildText != null) buildText.setVisibility(View.GONE);
                            } catch (Throwable error) {
                                XposedBridge.log("HiFiShade footer styling failed: " + error);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "android.widget.TextView", params.classLoader,
                    "setTextColor", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            if ((int) hook.args[0] == Color.WHITE) return;
                            TextView view = (TextView) hook.thisObject;
                            if (view.getId() == View.NO_ID) return;
                            try {
                                if ("tile_label".equals(view.getResources()
                                        .getResourceEntryName(view.getId()))) {
                                    view.setTextColor(Color.WHITE);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            XposedBridge.log("HiFiShadeProbe tile constructor hooked");
        } catch (Throwable error) {
            XposedBridge.log("HiFiShadeProbe hook failed: " + error);
        }
    }

    private static void hookNotificationCards(ClassLoader loader) {
        try {
            String rowPackage = "com.android.systemui.statusbar.notification.row.";
            Class<?> notificationRow = Class.forName(rowPackage + "ExpandableNotificationRow", false, loader);
            WeakHashMap<View, NotificationSurface> surfaces = new WeakHashMap<>();
            XposedHelpers.findAndHookMethod(rowPackage + "NotificationBackgroundView",
                    loader, "onDraw", Canvas.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            View view = (View) hook.thisObject;
                            if (!notificationRow.isInstance(view.getParent())) return;
                            Drawable original = (Drawable) XposedHelpers.getObjectField(view, "mBackground");
                            if (!(original instanceof GradientDrawable) && !(original instanceof LayerDrawable)
                                    && !(original instanceof NinePatchDrawable)) return;
                            NotificationSurface styled = surfaces.get(view);
                            if (styled == null || (styled.source.get() != original && styled.surface != original)) {
                                styled = new NotificationSurface(view, original);
                                surfaces.put(view, styled);
                            }
                            if (styled.surface == null) return;
                            int alpha = original.getAlpha();
                            if (styled.surface.getAlpha() != alpha) styled.surface.setAlpha(alpha);
                            boolean pressed = view.isPressed() || ((View) view.getParent()).isPressed();
                            styled.setPressed(pressed);
                            if (original != styled.surface) {
                                original.setCallback(null);
                                styled.surface.setCallback(view);
                                XposedHelpers.setObjectField(view, "mBackground", styled.surface);
                            }
                        }
                    });
            XposedBridge.log("HiFiShade notification cards hooked");
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade notification card hook unavailable: " + error);
        }
    }

    private static final class NotificationSurface {
        // A weak reference keeps a drawable callback from retaining the row across removals.
        private final java.lang.ref.WeakReference<Drawable> source;
        private final GradientDrawable surface;
        private final int normalColor, pressedColor;
        private boolean pressed;

        private NotificationSurface(View view, Drawable original) {
            source = new java.lang.ref.WeakReference<>(original);
            Object entry = XposedHelpers.callMethod(view.getParent(), "getEntry");
            StatusBarNotification item = entry == null ? null
                    : (StatusBarNotification) XposedHelpers.callMethod(entry, "getSbn");
            boolean night = (view.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            normalColor = night ? SHADE_CARD_COLOR : 0xfff4f4f4;
            pressedColor = night ? 0xff38393c : 0xffdedee1;
            if (item != null && item.getNotification().extras != null
                    && item.getNotification().extras.getBoolean("android.colorized")) {
                surface = null;
                return;
            }
            surface = card(view.getContext(), normalColor, SHADE_CORNER_RADIUS_DP);
        }

        private void setPressed(boolean next) {
            if (pressed == next) return;
            pressed = next;
            surface.setColor(pressed ? pressedColor : normalColor);
        }
    }

    private static void hookNotificationFooter(ClassLoader loader) {
        try {
            String footer = "com.android.systemui.statusbar.notification.row.FooterView";
            XC_MethodHook style = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam hook) {
                    ViewGroup view = (ViewGroup) hook.thisObject;
                    styleFooterButton(view, "manage_text");
                    styleFooterButton(view, "dismiss_text");
                }
            };
            XposedHelpers.findAndHookMethod(footer, loader, "onFinishInflate", style);
            XposedHelpers.findAndHookMethod(footer, loader, "onConfigurationChanged", Configuration.class, style);
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade notification footer hook unavailable: " + error);
        }
    }

    private static void styleFooterButton(ViewGroup footer, String name) {
        int id = footer.getResources().getIdentifier(name, "id", "com.android.systemui");
        View button = footer.findViewById(id);
        if (button == null) return;
        int start = button.getPaddingStart();
        int end = button.getPaddingEnd();
        int top = button.getPaddingTop();
        int bottom = button.getPaddingBottom();
        boolean night = (button.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int background = night ? SHADE_CARD_COLOR : 0xfff4f4f4;
        GradientDrawable pill = card(button.getContext(), background, SHADE_CORNER_RADIUS_DP);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(night ? 0x30ffffff : 0x22000000),
                pill, null));
        button.setPaddingRelative(start, top, end, bottom);
    }

    private static void hookPanelVisibility(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.phone.NotificationPanelViewController",
                    loader, "calculateNotificationsTopPadding", new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            LinearLayout panel = expandedPanel.get();
                            if (panel == null || panel.getMeasuredHeight() == 0
                                    || XposedHelpers.getIntField(hook.thisObject, "mBarState") != 0) return;
                            if (Boolean.TRUE.equals(XposedHelpers.callMethod(
                                    XposedHelpers.getObjectField(hook.thisObject, "mQs"), "isCustomizing"))) return;
                            ShadeReferences refs = shadeReferences(panel.getRootView());
                            // Use measured layout endpoints, never getLocationInWindow or
                            // animated media positions. Native padding owns scrolling and
                            // hit testing; feeding animated positions back caused the lag.
                            int expandedBottom = panel.getTop() + panel.getMeasuredHeight()
                                    - panel.getPaddingBottom() - dp(panel.getContext(), 48);
                            int target = expandedBottom + dp(panel.getContext(), 4) - refs.notificationInset;
                            int nativeMax = XposedHelpers.getIntField(hook.thisObject, "mQsMaxExpansionHeight");
                            float corrected = ShadeGeometry.notificationPadding(
                                    ((Number) hook.getResult()).floatValue(), shadeExpansion,
                                    nativeMax, target, dp(panel.getContext(), 36));
                            hook.setResult(corrected);
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.phone.NotificationPanelViewController",
                    loader, "onHeightUpdated", float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            boolean visible = (Float) hook.args[0] > 0f
                                    && XposedHelpers.getIntField(hook.thisObject, "mBarState") == 0;
                            if (visible != shadePanelVisible) {
                                shadePanelVisible = visible;
                                requestShadeMotion();
                            }
                        }
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            if (shadePanelVisible) {
                                shadePanelFraction = ((Number) XposedHelpers.callMethod(
                                        hook.thisObject, "getExpandedFraction")).floatValue();
                                requestShadeMotion();
                            } else {
                                shadePanelFraction = 0f;
                                // A collapsed root may not receive another pre-draw.
                                // Do not leave the old button surface waiting for it.
                                hideShadeSurfaces();
                            }
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade panel visibility hook unavailable: " + error);
        }
    }

    private static void hookCompactOvershoot(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.phone.NotificationPanelViewController",
                    loader, "setOverExpansion", float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if ((Float) hook.args[0] == 0f || shadeExpansion > 0f) return;
                            if (XposedHelpers.getIntField(hook.thisObject, "mBarState") != 0) return;
                            // Native overshoot translates QS by half the amount applied
                            // to the notification stack. Our compact cards should settle
                            // together, without a second spring-back after finger release.
                            hook.args[0] = NO_OVER_EXPANSION;
                        }
                    });
            XposedBridge.log("HiFiShade compact overshoot hook installed");
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade compact overshoot hook unavailable: " + error);
        }
    }

    private static int notificationBoundary(View reference) {
        View slider = brightnessSlider.get();
        if (slider == null || !shadePanelVisible) return -1;
        View root = reference.getRootView();
        ShadeReferences references = shadeReferences(root);
        View media = references.media(root);
        if (media == null || !media.isShown() || media.getHeight() == 0) return -1;
        int[] location = references.location;
        int windowBoundary = references.notificationWindowBoundary(root, media);
        reference.getLocationInWindow(location);
        return windowBoundary - location[1];
    }

    private static int qsClippingBoundary(View reference) {
        int boundary = notificationBoundary(reference);
        View slider = brightnessSlider.get();
        if (slider == null || !shadePanelVisible) return boundary;
        View root = reference.getRootView();
        if (boundary < 0) {
            View panel = expandedPanel.get();
            if (panel == null || panel.getRootView() != root || !panel.isShown()
                    || slider.getHeight() == 0 || !(panel.getBackground() instanceof QsPanelBackground)) {
                return boundary;
            }
            // With no media card, the native notification cutout can still intersect
            // the themed QS panel. Keep it below the same edge the drawable uses.
            int[] location = shadeReferences(root).location;
            panel.getLocationInWindow(location);
            int panelTop = location[1];
            reference.getLocationInWindow(location);
            QsPanelBackground background = (QsPanelBackground) panel.getBackground();
            return panelTop - location[1] + (int) Math.ceil(background.bottomEdge(smooth(shadeExpansion)));
        }
        ShadeReferences references = shadeReferences(root);
        View media = references.media(root);
        int[] location = references.location;
        media.getLocationInWindow(location);
        int mediaTop = location[1];
        slider.getLocationInWindow(location);
        int gap = Math.max(0, mediaTop - location[1] - slider.getHeight() - dp(slider.getContext(), 4));
        // QS clips out the notification area during its own translation. Keep
        // that moving mask independent of the fixed inter-card notification gap.
        return boundary - dp(media.getContext(), 4) + gap;
    }

    private static void hookNotificationBoundaries(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout",
                    loader, "drawBackground", Canvas.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            // Cards draw their own surface. The section surface survives clipping as an empty strip.
                            if (isUnlockedShade() || notificationBoundary((View) hook.thisObject) >= 0) hook.setResult(null);
                        }
                    });
            WeakHashMap<ViewGroup, NotificationRows> rowStates = new WeakHashMap<>();
            String stackClass = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout";
            XposedHelpers.findAndHookMethod(stackClass, loader, "setTopPadding", int.class,
                    boolean.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (!isUnlockedShade() || notificationBoundary((View) hook.thisObject) < 0) return;
                            // Follow the compact media boundary immediately. The native
                            // one-shot flag would otherwise animate the padding a second time.
                            hook.args[1] = false;
                            XposedHelpers.setObjectField(hook.thisObject, "mAnimateNextTopPaddingChange", false);
                        }
                    });
            XC_MethodHook invalidateRows = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam hook) {
                    NotificationRows rows = rowStates.get((ViewGroup) hook.thisObject);
                    if (rows != null) rows.dirty = true;
                }
            };
            XposedHelpers.findAndHookMethod(stackClass, loader, "onViewAdded", View.class, invalidateRows);
            XposedHelpers.findAndHookMethod(stackClass, loader, "onViewRemoved", View.class, invalidateRows);
            XposedHelpers.findAndHookMethod(stackClass, loader, "onLayout", boolean.class,
                    int.class, int.class, int.class, int.class, invalidateRows);
            Class<?> expandable = Class.forName(
                    "com.android.systemui.statusbar.notification.row.ExpandableView", false, loader);
            XposedHelpers.findAndHookMethod(stackClass, loader, "changeViewPosition",
                    expandable, int.class, invalidateRows);
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout",
                    loader, "dispatchDraw", Canvas.class, new XC_MethodHook() {
                        private final Rect clip = new Rect();
                        private final Rect currentClip = new Rect();
                        private boolean clipping;

                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            ViewGroup stack = (ViewGroup) hook.thisObject;
                            int boundary = notificationBoundary(stack);
                            int clipTop = boundary;
                            NotificationRows rows = rowStates.get(stack);
                            if (rows == null) {
                                rows = new NotificationRows();
                                rowStates.put(stack, rows);
                            }
                            clipTop = rows.update(stack, boundary);
                            if (boundary >= 0) {
                                clip.set(0, Math.min(stack.getHeight(), Math.max(0, clipTop)),
                                        stack.getWidth(), stack.getHeight());
                                if (!stack.getClipBounds(currentClip) || !clip.equals(currentClip)) stack.setClipBounds(clip);
                                clipping = true;
                            } else if (clipping) {
                                stack.setClipBounds(null);
                                clipping = false;
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout",
                    loader, "setRoundedClippingBounds", int.class, int.class, int.class,
                    int.class, int.class, int.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            int boundary = notificationBoundary((View) hook.thisObject);
                            if (boundary >= 0) hook.args[1] = Math.min((Integer) hook.args[3],
                                    boundary);
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.QSContainerImpl", loader,
                    "setFancyClipping", int.class, int.class, int.class, boolean.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (!Boolean.TRUE.equals(hook.args[3])) return;
                            int boundary = qsClippingBoundary((View) hook.thisObject);
                            if (boundary >= 0) hook.args[0] = Math.max((Integer) hook.args[0], boundary);
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.statusbar.phone.ScrimController", loader,
                    "setNotificationsBounds", float.class, float.class, float.class, float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            View scrim = (View) XposedHelpers.getObjectField(hook.thisObject, "mNotificationsScrim");
                            if (scrim == null) return;
                            int boundary = notificationBoundary(scrim);
                            if (boundary >= 0) {
                                hook.args[1] = Math.max((Float) hook.args[1], (float) boundary);
                                int tint = (Integer) XposedHelpers.callMethod(scrim, "getTint");
                                if (tint != ThemePalette.BACKGROUND) XposedHelpers.callMethod(scrim, "setTint", ThemePalette.BACKGROUND);
                            }
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade notification boundary hook unavailable: " + error);
        }
    }

    private static final class HiddenNotification {
        final float alpha;
        long pass;
        HiddenNotification(float alpha, long pass) { this.alpha = alpha; this.pass = pass; }
    }

    private static final class NotificationRows {
        private final ArrayList<WeakReference<View>> rows = new ArrayList<>();
        private final WeakHashMap<View, HiddenNotification> hidden = new WeakHashMap<>();
        private boolean dirty = true;
        private long pass;
        private int childCount = -1;

        private int update(ViewGroup stack, int boundary) {
            pass++;
            int clipTop = boundary;
            if (boundary >= 0) {
                Object animator = XposedHelpers.getObjectField(stack, "mStateAnimator");
                boolean animating = (Boolean) XposedHelpers.callMethod(animator, "isRunning");
                if (childCount != stack.getChildCount() || dirty && !animating) rebuild(stack);
                if (animating) {
                    dirty = true;
                    for (WeakReference<View> reference : rows) {
                        View row = reference.get();
                        if (row != null) clipTop = Math.max(clipTop, hideFragment(row, boundary));
                    }
                } else {
                    int low = 0, high = rows.size();
                    while (low < high) {
                        int middle = (low + high) >>> 1;
                        View row = rows.get(middle).get();
                        if (row == null) { dirty = true; break; }
                        if (row.getY() < boundary) low = middle + 1;
                        else high = middle;
                    }
                    if (low > 0) {
                        View row = rows.get(low - 1).get();
                        if (row != null) clipTop = Math.max(clipTop, hideFragment(row, boundary));
                    }
                }
            }
            if (!hidden.isEmpty()) {
                Iterator<Map.Entry<View, HiddenNotification>> iterator = hidden.entrySet().iterator();
                while (iterator.hasNext()) {
                    Map.Entry<View, HiddenNotification> entry = iterator.next();
                    HiddenNotification state = entry.getValue();
                    if (state.pass == pass) continue;
                    View row = entry.getKey();
                    if (row.getAlpha() == 0f) row.setAlpha(state.alpha);
                    iterator.remove();
                }
            }
            return clipTop;
        }

        private void rebuild(ViewGroup stack) {
            rows.clear();
            childCount = stack.getChildCount();
            for (int i = 0; i < childCount; i++) {
                View row = stack.getChildAt(i);
                if (row.getVisibility() != View.GONE && row.getClass().getName().equals(
                        "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow")) {
                    rows.add(new WeakReference<>(row));
                }
            }
            rows.sort((first, second) -> Float.compare(first.get().getY(), second.get().getY()));
            dirty = false;
        }

        private int hideFragment(View row, int boundary) {
            float top = row.getY();
            if (row.getVisibility() == View.GONE || top >= boundary) return boundary;
            int height = (Integer) XposedHelpers.callMethod(row, "getActualHeight");
            float bottom = top + height;
            // Fully hidden rows are already clipped by Android.
            if (bottom <= boundary || bottom - boundary > dp(row.getContext(), 24)) return boundary;
            HiddenNotification state = hidden.get(row);
            if (state == null) {
                state = new HiddenNotification(row.getAlpha(), pass);
                hidden.put(row, state);
            }
            state.pass = pass;
            if (row.getAlpha() != 0f) row.setAlpha(0f);
            return (int) Math.ceil(bottom);
        }
    }

    private static void hookMediaSwipeDismissal(ClassLoader loader) {
        try {
            Class<?> filter = Class.forName("com.android.systemui.media.MediaDataFilter", false, loader);
            Class<?> data = Class.forName("com.android.systemui.media.MediaData", false, loader);
            java.lang.reflect.Field entries = filter.getDeclaredField("userEntries");
            entries.setAccessible(true);
            WeakHashMap<Object, java.util.Set<String>> hidden = new WeakHashMap<>();
            XposedHelpers.findAndHookMethod(filter.getName(), loader, "onMediaDataLoaded", String.class, String.class,
                    data, boolean.class, boolean.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            java.util.Set<String> keys = hidden.get(hook.thisObject);
                            if (keys == null) return;
                            String key = (String) hook.args[0];
                            String oldKey = (String) hook.args[1];
                            if (oldKey != null && !oldKey.equals(key) && keys.remove(oldKey)) keys.add(key);
                            if (!keys.contains(key)) return;
                            if (Boolean.TRUE.equals(XposedHelpers.callMethod(hook.args[2], "getActive"))) {
                                keys.remove(key);
                            } else hook.setResult(null);
                        }
                    });
            XposedHelpers.findAndHookMethod(filter.getName(), loader, "onMediaDataRemoved", String.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    java.util.Set<String> keys = hidden.get(hook.thisObject);
                    if (keys != null) keys.remove(hook.args[0]);
                }
            });
            XposedHelpers.findAndHookMethod(filter.getName(), loader, "onSwipeToDismiss", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam hook) throws IllegalAccessException {
                    java.util.Map<?, ?> visible = (java.util.Map<?, ?>) entries.get(hook.thisObject);
                    for (Object key : new ArrayList<>(visible.keySet())) {
                        if (!(key instanceof String)) continue;
                        // Remove the presentation, leaving MediaDataManager and playback intact.
                        XposedHelpers.callMethod(hook.thisObject, "onMediaDataRemoved", key);
                        hidden.computeIfAbsent(hook.thisObject, ignored -> new java.util.HashSet<>())
                                .add((String) key);
                    }
                }
            });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade media swipe hook unavailable: " + error);
        }
    }

    private static boolean isUnlockedShade() {
        Object controller = notificationScrimController.get();
        if (controller == null || notificationScrimState == null) return false;
        try {
            Object state = notificationScrimState.get(controller);
            return state instanceof Enum<?> && "UNLOCKED".equals(((Enum<?>) state).name());
        } catch (IllegalAccessException error) {
            return false;
        }
    }

    private static boolean isShadeBackdropOpen() {
        Object controller = notificationScrimController.get();
        if (!isUnlockedShade() || controller == null || notificationScrimExpansion == null) return false;
        try {
            // Heads-up uses UNLOCKED too, but must retain the native bounded scrim.
            return notificationScrimExpansion.getFloat(controller) > 0f;
        } catch (IllegalAccessException error) {
            return false;
        }
    }

    private static void hookNotificationBackdrop(ClassLoader loader) {
        try {
            Class<?> controller = Class.forName("com.android.systemui.statusbar.phone.ScrimController", false, loader);
            notificationScrimState = controller.getDeclaredField("mState");
            notificationScrimState.setAccessible(true);
            notificationScrimExpansion = controller.getDeclaredField("mPanelExpansion");
            notificationScrimExpansion.setAccessible(true);
            WeakReference<?>[] backdrop = {new WeakReference<>(null)};
            WeakReference<?>[] behind = {new WeakReference<>(null)};
            Class<?> scrimView = Class.forName("com.android.systemui.scrim.ScrimView", false, loader);
            java.lang.reflect.Field drawable = scrimView.getDeclaredField("mDrawable");
            drawable.setAccessible(true);
            XposedHelpers.findAndHookMethod(controller.getName(), loader, "setNotificationsBounds",
                    float.class, float.class, float.class, float.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            if (notificationScrimController.get() != hook.thisObject) {
                                notificationScrimController = new WeakReference<>(hook.thisObject);
                            }
                            Object next = XposedHelpers.getObjectField(hook.thisObject, "mNotificationsScrim");
                            if (backdrop[0].get() != next) backdrop[0] = new WeakReference<>(next);
                            Object base = XposedHelpers.getObjectField(hook.thisObject, "mScrimBehind");
                            if (behind[0].get() != base) behind[0] = new WeakReference<>(base);
                        }
                    });
            XposedHelpers.findAndHookMethod("com.android.systemui.scrim.ScrimView", loader,
                    "onDraw", Canvas.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) throws Throwable {
                            if (hook.thisObject != backdrop[0].get() && hook.thisObject != behind[0].get()) return;
                            if (!isShadeBackdropOpen()) return;
                            // A flat shade still needs an opaque backing at rest. Preserve the
                            // native fade alpha, but do not draw a separate rounded group panel.
                            Drawable nativeSurface = (Drawable) drawable.get(hook.thisObject);
                            int alpha = nativeSurface == null ? 0 : nativeSurface.getAlpha();
                            if (alpha > 0) ((Canvas) hook.args[0]).drawColor(
                                    (ThemePalette.BACKGROUND & 0x00ffffff) | (alpha << 24));
                            hook.setResult(null);
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade notification backdrop hook unavailable: " + error);
        }
    }

    private static void hookNotificationGuts(ClassLoader loader) {
        try {
            WeakHashMap<View, java.lang.ref.WeakReference<Drawable>> styled = new WeakHashMap<>();
            XposedHelpers.findAndHookMethod("com.android.systemui.statusbar.notification.row.NotificationGuts",
                    loader, "onDraw", Canvas.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            View view = (View) hook.thisObject;
                            Drawable old = (Drawable) XposedHelpers.getObjectField(view, "mBackground");
                            java.lang.ref.WeakReference<Drawable> current = styled.get(view);
                            if (old == null || (current != null && current.get() == old)) return;
                            boolean night = (view.getResources().getConfiguration().uiMode
                                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                            GradientDrawable background = card(view.getContext(),
                                    night ? SHADE_CARD_COLOR : 0xfff4f4f4, SHADE_CORNER_RADIUS_DP);
                            background.setAlpha(old.getAlpha());
                            old.setCallback(null);
                            background.setCallback(view);
                            XposedHelpers.setObjectField(view, "mBackground", background);
                            styled.put(view, new java.lang.ref.WeakReference<>(background));
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade notification long press styling unavailable: " + error);
        }
    }

    private static void hookEditButtonTouch(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.systemui.statusbar.phone.NotificationShadeWindowView", loader,
                    "dispatchTouchEvent", MotionEvent.class, new XC_MethodHook() {
                        private View pressed;
                        private View draggedBrightness;
                        private final int[] sliderPosition = new int[2];
                        private final Rect bounds = new Rect();

                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            MotionEvent event = (MotionEvent) hook.args[0];
                            int action = event.getActionMasked();
                            // The compact slider is drawn above its scroll parent's normal
                            // bounds. Route its complete gesture to the real control.
                            if (action == MotionEvent.ACTION_DOWN) {
                                draggedBrightness = null;
                                View slider = brightnessSlider.get();
                                if (shadeExpansion == 0f && slider != null && slider.isShown()) {
                                    slider.getLocationInWindow(sliderPosition);
                                    bounds.set(sliderPosition[0], sliderPosition[1],
                                            sliderPosition[0] + slider.getWidth(),
                                            sliderPosition[1] + slider.getHeight());
                                    if (bounds.contains((int) event.getRawX(), (int) event.getRawY())) {
                                        draggedBrightness = slider;
                                    }
                                }
                            }
                            if (draggedBrightness != null) {
                                View slider = draggedBrightness;
                                slider.getLocationInWindow(sliderPosition);
                                MotionEvent local = MotionEvent.obtain(event);
                                local.setLocation(event.getRawX() - sliderPosition[0],
                                        event.getRawY() - sliderPosition[1]);
                                try { slider.dispatchTouchEvent(local); }
                                finally { local.recycle(); }
                                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                                    draggedBrightness = null;
                                }
                                hook.setResult(true);
                                return;
                            }
                            if (action == MotionEvent.ACTION_DOWN) {
                                pressed = null;
                                if (!quickSettingsExpanded) return;
                                View root = (View) hook.thisObject;
                                View edit = root.findViewById(android.R.id.edit);
                                if (edit == null || !edit.isShown() || !edit.isEnabled()
                                        || !edit.getGlobalVisibleRect(bounds)
                                        || !bounds.contains((int) event.getRawX(), (int) event.getRawY())) return;
                                pressed = edit;
                                pressed.setPressed(true);
                            }
                            if (pressed == null) return;
                            boolean inside = pressed.getGlobalVisibleRect(bounds)
                                    && bounds.contains((int) event.getRawX(), (int) event.getRawY());
                            pressed.setPressed(inside);
                            if (action == MotionEvent.ACTION_UP) {
                                View button = pressed;
                                pressed = null;
                                button.setPressed(false);
                                if (inside) button.performClick();
                            } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                                pressed.setPressed(false);
                                pressed = null;
                            }
                            hook.setResult(true);
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade edit button touch hook unavailable: " + error);
        }
    }

    private static void hookHiddenEditorTiles(ClassLoader loader) {
        try {
            Class<?> state = Class.forName("com.android.systemui.plugins.qs.QSTile$State", false, loader);
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.customize.TileQueryHelper", loader,
                    "addTile", String.class, CharSequence.class, state, boolean.class,
                    new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam hook) {
                            // Filter the data before the adapter builds its sections, so
                            // there is no blank cell or draggable invisible tile. "night"
                            // is the separate Night Light tile and remains available.
                            if ("dark".equals(hook.args[0])) hook.setResult(null);
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade dark tile filter unavailable: " + error);
        }
    }

    private static void hookCustomizerColors(ClassLoader loader) {
        try {
            XC_MethodHook style = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam hook) {
                    ViewGroup customizer = (ViewGroup) hook.thisObject;
                    int id = customizer.getResources().getIdentifier("customize_container",
                            "id", "com.android.systemui");
                    View container = customizer.findViewById(id);
                    if (container != null) {
                        container.setBackgroundTintList(null);
                        container.setBackgroundColor(ThemePalette.BACKGROUND);
                    }
                    styleEditorLabels(customizer);
                }
            };
            String editor = "com.android.systemui.qs.customize.QSCustomizer";
            Class<?> adapter = Class.forName("com.android.systemui.qs.customize.TileAdapter", false, loader);
            XposedHelpers.findAndHookMethod(editor, loader, "show", int.class, int.class, adapter, style);
            XposedHelpers.findAndHookMethod(editor, loader, "showImmediately", style);
            Class<?> holder = Class.forName("com.android.systemui.qs.customize.TileAdapter$Holder", false, loader);
            XposedHelpers.findAndHookMethod("com.android.systemui.qs.customize.TileAdapter", loader,
                    "onBindViewHolder", holder, int.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            View item = (View) XposedHelpers.getObjectField(hook.args[0], "itemView");
                            View tile = (View) XposedHelpers.getObjectField(hook.args[0], "mTileView");
                            if (tile != null) {
                                styleEditTile(tile);
                                // handleStateChanged can be posted by the tile adapter.
                                tile.post(() -> styleEditTile(tile));
                            } else {
                                styleEditorLabels(item);
                            }
                        }
                    });
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade editor colors unavailable: " + error);
        }
    }

    private static void styleEditTile(View tile) {
        tile.setBackgroundTintList(null);
        applyCardBackground(tile, SHADE_CARD_COLOR, SHADE_CORNER_RADIUS_DP);
        styleEditorLabels(tile);
    }

    private static void styleEditorLabels(View view) {
        if (view instanceof Toolbar) {
            Toolbar toolbar = (Toolbar) view;
            toolbar.setBackgroundColor(ThemePalette.BACKGROUND);
            toolbar.setTitleTextColor(Color.WHITE);
            if (toolbar.getNavigationIcon() != null) toolbar.getNavigationIcon().mutate().setTint(Color.WHITE);
            if (toolbar.getOverflowIcon() != null) toolbar.getOverflowIcon().mutate().setTint(Color.WHITE);
        }
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(view.getId() == android.R.id.title ? ThemePalette.SECONDARY : ThemePalette.FOREGROUND);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleEditorLabels(group.getChildAt(i));
        }
    }

    private static void alignExpandedTile(LinearLayout tile) {
        tile.setPadding(0, dp(tile.getContext(), 2), 0, dp(tile.getContext(), 2));
        ViewGroup container = (ViewGroup) XposedHelpers.getObjectField(tile, "labelContainer");
        TextView title = (TextView) XposedHelpers.getObjectField(tile, "label");
        TextView subtitle = (TextView) XposedHelpers.getObjectField(tile, "secondaryLabel");
        XposedHelpers.callMethod(container, "setIgnoreLastView", false);
        XposedHelpers.callMethod(container, "setForceUnspecifiedMeasure", false);
        container.setPadding(0, 0, 0, 0);
        container.setTranslationX(0f);
        container.setTranslationY(0f);
        setLabelSize(container, dp(tile.getContext(), 38), dp(tile.getContext(), 4));
        if (container instanceof LinearLayout) {
            ((LinearLayout) container).setOrientation(LinearLayout.VERTICAL);
            ((LinearLayout) container).setGravity(Gravity.CENTER_HORIZONTAL);
        }
        title.setPadding(0, 0, 0, 0);
        title.setTranslationX(0f);
        title.setTranslationY(0f);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(false);
        title.setTextSize(11);
        title.setSingleLine(false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        setLabelSize(title, dp(tile.getContext(), 26), 0);
        if (subtitle != null) {
            subtitle.setPadding(0, 0, 0, 0);
            subtitle.setTranslationX(0f);
            subtitle.setTranslationY(0f);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setIncludeFontPadding(false);
            subtitle.setTextSize(10);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            setLabelSize(subtitle, dp(tile.getContext(), 12), 0);
        }
        View side = (View) XposedHelpers.getObjectField(tile, "sideView");
        if (side != null) side.setVisibility(View.GONE);
    }

    private static void setLabelSize(View view, int height, int topMargin) {
        ViewGroup.LayoutParams current = view.getLayoutParams();
        LinearLayout.LayoutParams params = current instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) current : new LinearLayout.LayoutParams(-1, height);
        if (current == params && params.width == -1 && params.height == height
                && params.topMargin == topMargin && params.bottomMargin == 0
                && params.leftMargin == 0 && params.rightMargin == 0
                && params.getMarginStart() == 0 && params.getMarginEnd() == 0 && params.weight == 0) return;
        params.width = -1;
        params.height = height;
        params.setMargins(0, topMargin, 0, 0);
        params.setMarginStart(0);
        params.setMarginEnd(0);
        params.weight = 0;
        view.setLayoutParams(params);
    }

    private static void applyCardBackground(View view, int color, int radiusDp) {
        Drawable current = view.getBackground();
        if (current instanceof GradientDrawable) {
            GradientDrawable background = (GradientDrawable) current;
            ColorStateList colors = background.getColor();
            if (colors != null && colors.getDefaultColor() == color
                    && background.getCornerRadius() == dp(view.getContext(), radiusDp)) return;
        }
        view.setBackground(card(view.getContext(), color, radiusDp));
    }

    private static final WeakHashMap<View, ShadeReferences> shadeReferences = new WeakHashMap<>();

    private static ShadeReferences shadeReferences(View root) {
        ShadeReferences references = shadeReferences.get(root);
        if (references == null || references.disposed
                || references.densityDpi != root.getResources().getConfiguration().densityDpi) {
            if (references != null) references.dispose();
            references = new ShadeReferences(root);
            shadeReferences.put(root, references);
        }
        return references;
    }

    private static final class ShadeReferences {
        private final int mediaId, quickPanelId, densityDpi;
        private final int notificationInset;
        private final int notificationStackId;
        private WeakReference<View> notificationStack = new WeakReference<>(null);
        private boolean notificationsHidden;
        private final int[] location = new int[2];
        private final WeakReference<View> root;
        private WeakReference<ViewTreeObserver> observer = new WeakReference<>(null);
        private boolean disposed;
        private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
            if (shadeMotionPending) {
                shadeMotionPending = false;
                applyShadeMotion();
            }
            updateNotificationVisibility();
            return true;
        };
        private final View.OnAttachStateChangeListener attachment = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) {
                dispose();
                if (shadeReferences.get(view) == ShadeReferences.this) shadeReferences.remove(view);
            }
        };
        private boolean boundaryValid;
        private int windowBoundary;
        private long geometryFrame = Long.MIN_VALUE;
        private final View.OnLayoutChangeListener geometryChanged =
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> invalidateGeometry();

        private void updateNotificationVisibility() {
            View view = root.get();
            if (view == null || disposed) return;
            View stack = notificationStack.get();
            if (stack == null || stack.getRootView() != view) {
                restoreNotifications();
                stack = view.findViewById(notificationStackId);
                notificationStack = new WeakReference<>(stack);
            }
            if (stack == null) return;
            if (shadePanelVisible && ShadeGeometry.hideNotifications(shadeExpansion)) {
                // INVISIBLE preserves measurement while also excluding hidden cards
                // from touch dispatch and accessibility. No new scrolling mode.
                if (stack.getVisibility() == View.VISIBLE) {
                    stack.setVisibility(View.INVISIBLE);
                    notificationsHidden = true;
                }
            } else restoreNotifications();
        }

        private void restoreNotifications() {
            View stack = notificationStack.get();
            if (notificationsHidden && stack != null && stack.getVisibility() == View.INVISIBLE) {
                stack.setVisibility(View.VISIBLE);
            }
            notificationsHidden = false;
        }

        void invalidateGeometry() { boundaryValid = false; }

        int notificationWindowBoundary(View root, View media) {
            // Android locks this clock for a frame; unlike a pre-draw reset it
            // also covers geometry queries made during measure/layout.
            long frame = AnimationUtils.currentAnimationTimeMillis();
            if (!boundaryValid || geometryFrame != frame || root.isLayoutRequested()) {
                geometryFrame = frame;
                media.getLocationInWindow(location);
                int top = location[1];
                int bottom = top + media.getHeight();
                // Match the small card gap, independently of the translated
                // brightness slider and the media hierarchy's opening animation.
                windowBoundary = bottom + dp(media.getContext(), 4);
                boundaryValid = true;
            }
            return windowBoundary;
        }

        private java.lang.ref.WeakReference<View> media = new java.lang.ref.WeakReference<>(null);
        private java.lang.ref.WeakReference<View> quickPanel = new java.lang.ref.WeakReference<>(null);

        ShadeReferences(View root) {
            this.root = new WeakReference<>(root);
            android.content.res.Resources resources = root.getResources();
            densityDpi = resources.getConfiguration().densityDpi;
            root.addOnLayoutChangeListener(geometryChanged);
            root.addOnAttachStateChangeListener(attachment);
            ViewTreeObserver tree = root.getViewTreeObserver();
            tree.addOnPreDrawListener(preDraw);
            observer = new WeakReference<>(tree);
            mediaId = resources.getIdentifier("media_carousel_scroller", "id", "com.android.systemui");
            quickPanelId = resources.getIdentifier("quick_qs_panel", "id", "com.android.systemui");
            int inset = resources.getIdentifier("notification_side_paddings", "dimen", "com.android.systemui");
            notificationInset = inset == 0 ? 0 : resources.getDimensionPixelSize(inset);
            notificationStackId = resources.getIdentifier("notification_stack_scroller", "id", "com.android.systemui");
        }

        void dispose() {
            if (disposed) return;
            disposed = true;
            restoreNotifications();
            notificationStack.clear();
            View view = root.get();
            ViewTreeObserver registered = observer.get();
            if (registered != null && registered.isAlive()) registered.removeOnPreDrawListener(preDraw);
            if (view != null) {
                view.removeOnLayoutChangeListener(geometryChanged);
                view.removeOnAttachStateChangeListener(attachment);
                ViewTreeObserver current = view.getViewTreeObserver();
                // A floating observer can be merged into another on attach.
                if (current != registered && current.isAlive()) current.removeOnPreDrawListener(preDraw);
            }
            View player = media.get();
            if (player != null) player.removeOnLayoutChangeListener(geometryChanged);
            media.clear();
            quickPanel.clear();
            observer.clear();
            invalidateGeometry();
        }

        View media(View root) {
            View view = media.get();
            if (view == null || !view.isAttachedToWindow()) {
                if (view != null) view.removeOnLayoutChangeListener(geometryChanged);
                view = root.findViewById(mediaId);
                if (view != null) view.addOnLayoutChangeListener(geometryChanged);
                media = new java.lang.ref.WeakReference<>(view);
            }
            return view;
        }

        View quickPanel(View root) {
            View view = quickPanel.get();
            if (view == null || !view.isAttachedToWindow()) {
                view = root.findViewById(quickPanelId);
                quickPanel = new java.lang.ref.WeakReference<>(view);
            }
            return view;
        }
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static GradientDrawable card(Context context, int color, int radiusDp) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radiusDp));
        return background;
    }

    private static void styleExpandedPanel(LinearLayout panel) {
        try {
            View brightness = childWithId(panel, "brightness_slider");
            View pager = childWithId(panel, "qs_pager");
            if (brightness == null || pager == null) return;
            View footer = childWithId(panel, "qs_footer");
            View actions = footer instanceof ViewGroup
                    ? findDescendant((ViewGroup) footer, "qs_footer_actions_container") : null;
            if (actions != null && actions.getParent() instanceof ViewGroup) {
                ((ViewGroup) actions.getParent()).removeView(actions);
                LinearLayout header = new LinearLayout(panel.getContext());
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.setPadding(dp(panel.getContext(), 16), 0,
                        dp(panel.getContext(), 8), 0);
                TextClock date = new TextClock(panel.getContext());
                date.setFormat12Hour("EEE, d MMMM");
                date.setFormat24Hour("EEE, d MMMM");
                date.setTextColor(Color.WHITE);
                date.setTextSize(16);
                date.setGravity(Gravity.CENTER_VERTICAL);
                header.addView(date, new LinearLayout.LayoutParams(0,
                        dp(panel.getContext(), 52), 1));
                LinearLayout actionRow = (LinearLayout) actions;
                actionRow.setGravity(Gravity.CENTER_VERTICAL);
                for (int i = 0; i < actionRow.getChildCount(); i++) {
                    View button = actionRow.getChildAt(i);
                    LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                            dp(panel.getContext(), 42), dp(panel.getContext(), 42));
                    buttonParams.leftMargin = dp(panel.getContext(), 6);
                    button.setLayoutParams(buttonParams);
                    button.setBackground(card(panel.getContext(), SHADE_CARD_COLOR, SHADE_CORNER_RADIUS_DP));
                    if (button instanceof ImageView) {
                        ((ImageView) button).setImageTintList(ColorStateList.valueOf(Color.WHITE));
                    }
                }
                header.addView(actionRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(panel.getContext(), 52)));
                expandedHeader = new WeakReference<>(header);
                panel.addView(header, 0, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(panel.getContext(), 52)));
            }
            ViewGroup.LayoutParams pagerParams = pager.getLayoutParams();
            if (pagerParams instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) pagerParams).topMargin = dp(panel.getContext(), 16);
                pager.setLayoutParams(pagerParams);
            }
            if (footer != null) {
                View pageIndicator = findDescendant((ViewGroup) footer,
                        "footer_page_indicator");
                if (pageIndicator != null && pageIndicator.getParent() instanceof LinearLayout) {
                    LinearLayout indicatorRow = (LinearLayout) pageIndicator.getParent();
                    for (int i = 0; i < indicatorRow.getChildCount(); i++) {
                        View item = indicatorRow.getChildAt(i);
                        if (item != pageIndicator) item.setVisibility(View.GONE);
                    }
                    indicatorRow.setGravity(Gravity.CENTER);
                    ViewGroup.LayoutParams indicatorParams = indicatorRow.getLayoutParams();
                    indicatorParams.height = dp(panel.getContext(), 8);
                    indicatorRow.setLayoutParams(indicatorParams);
                }
                ViewGroup.LayoutParams footerParams = footer.getLayoutParams();
                footerParams.height = dp(panel.getContext(), 8);
                if (footerParams instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) footerParams;
                    margins.topMargin = 0;
                    margins.bottomMargin = 0;
                }
                panel.removeView(footer);
                panel.addView(footer, panel.indexOfChild(pager) + 1, footerParams);
            }
            if (panel.indexOfChild(brightness) < panel.indexOfChild(footer)) {
                ViewGroup.LayoutParams params = brightness.getLayoutParams();
                panel.removeView(brightness);
                panel.addView(brightness, panel.indexOfChild(footer) + 1, params);
            }
            ViewGroup.LayoutParams brightnessParams = brightness.getLayoutParams();
            if (brightnessParams instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) brightnessParams).topMargin = 0;
                brightness.setLayoutParams(brightnessParams);
            }
            expandedPager = new WeakReference<>(pager);
            expandedFooter = new WeakReference<>(footer);
            panel.setBackground(new QsPanelBackground(panel, brightness));
            expandedPanel = new java.lang.ref.WeakReference<>(panel);
            brightnessSlider = new java.lang.ref.WeakReference<>(brightness);
            expandedBrightnessIndex = panel.indexOfChild(brightness);
            expandedBrightnessParams = brightness.getLayoutParams();
            preparedQuickPanel.clear();
            prepareShadeLayout();
            if (panel.getTranslationY() != -dp(panel.getContext(), 48)) panel.setTranslationY(-dp(panel.getContext(), 48));
            panel.invalidate();
        } catch (Throwable error) {
            XposedBridge.log("HiFiShade expanded panel styling failed: " + Log.getStackTraceString(error));
        }
    }

    private static float smooth(float value) {
        float p = Math.max(0f, Math.min(1f, value));
        return p * p * (3f - 2f * p);
    }

    private static void prepareShadeLayout() {
        LinearLayout panel = expandedPanel.get();
        View slider = brightnessSlider.get();
        if (panel == null || slider == null) return;
        View quickView = shadeReferences(panel.getRootView()).quickPanel(panel.getRootView());
        if (!(quickView instanceof LinearLayout)) return;
        LinearLayout quick = (LinearLayout) quickView;
        View slot = compactBrightnessSlot.get();
        if (slot == null || slot.getParent() != quick) {
            slot = new View(quick.getContext());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(quick.getContext(), 44));
            params.topMargin = dp(quick.getContext(), 4);
            params.bottomMargin = dp(quick.getContext(), 4);
            quick.addView(slot, Math.min(1, quick.getChildCount()), params);
            compactBrightnessSlot = new WeakReference<>(slot);
        }
        LinearLayout.LayoutParams slotParams = (LinearLayout.LayoutParams) slot.getLayoutParams();
        int slotHeight = dp(quick.getContext(), 44), margin = dp(quick.getContext(), 4);
        if (slotParams.height != slotHeight || slotParams.topMargin != margin || slotParams.bottomMargin != margin) {
            slotParams.height = slotHeight;
            slotParams.topMargin = slotParams.bottomMargin = margin;
            slot.setLayoutParams(slotParams);
        }
        preparedQuickPanel = new WeakReference<>(quick);
        preparedDensityDpi = panel.getResources().getConfiguration().densityDpi;
        // A single real slider stays in the expanded panel throughout the gesture.
        // The compact slot preserves media/notification layout without a second control.
        if (slider.getParent() != panel) {
            if (slider.getParent() instanceof ViewGroup) ((ViewGroup) slider.getParent()).removeView(slider);
            panel.addView(slider, Math.min(expandedBrightnessIndex, panel.getChildCount()), expandedBrightnessParams);
        }
        quick.setBackground(null);
        if (quick.getChildCount() > 0) quick.getChildAt(0).setBackground(null);
    }

    private static void prepareMotionAnimator(Object animator) {
        if (motionAnimator.get() == animator) return;
        // Clear stock transforms once when our panel takes over. Until the
        // custom panel exists, both native methods retain their original behavior.
        XposedHelpers.callMethod(animator, "clearAnimationState");
        motionAnimator = new WeakReference<>(animator);
        appliedShadeExpansion = Float.NaN;
    }

    private static void requestShadeMotion() {
        LinearLayout panel = expandedPanel.get();
        if (panel == null) return;
        shadeReferences(panel.getRootView());
        if (!shadeMotionPending) {
            shadeMotionPending = true;
            // Join the traversal already requested by native QS changes; posting
            // another animation callback would also redraw the following frame.
            panel.getRootView().invalidate();
        }
    }

    private static void hideShadeSurfaces() {
        View panel = expandedPanel.get();
        if (panel != null) {
            ShadeReferences references = shadeReferences.get(panel.getRootView());
            if (references != null) references.restoreNotifications();
            if (panel.getVisibility() != View.INVISIBLE) panel.setVisibility(View.INVISIBLE);
        }
        View quick = preparedQuickPanel.get();
        if (quick != null && quick.getVisibility() != View.INVISIBLE) quick.setVisibility(View.INVISIBLE);
        appliedShadeExpansion = Float.NaN;
        shadeMotionPending = false;
    }

    private static void applyShadeMotion() {
        LinearLayout panel = expandedPanel.get();
        View slider = brightnessSlider.get();
        View pager = expandedPager.get();
        if (panel == null || slider == null || pager == null) return;
        if (!shadePanelVisible) {
            hideShadeSurfaces();
            return;
        }
        View slot = compactBrightnessSlot.get();
        View quick = preparedQuickPanel.get();
        if (slot == null || quick == null || slot.getParent() != quick || slider.getParent() != panel
                || quick.getRootView() != panel.getRootView()
                || preparedDensityDpi != panel.getResources().getConfiguration().densityDpi) {
            prepareShadeLayout();
            appliedShadeExpansion = Float.NaN;
            slot = compactBrightnessSlot.get();
            quick = preparedQuickPanel.get();
        }
        if (slot == null || quick == null || slot.getHeight() == 0 || slider.getHeight() == 0) return;
        View scrollParent = panel.getParent() instanceof View ? (View) panel.getParent() : null;
        View row = ((ViewGroup) quick).getChildAt(0);
        float p = smooth(shadeExpansion);
        float revealAlpha = ShadeGeometry.revealAlpha(shadePanelFraction);
        float rowAlpha = 1f - smooth(shadeExpansion / 0.55f);
        float expandedAlpha = smooth((shadeExpansion - 0.12f) / 0.65f);
        // setQsExpansion is also called while idle. Do not invalidate a settled
        // shade again on every traversal, or this creates a redraw feedback loop.
        if (appliedShadeExpansion == shadeExpansion
                && appliedPanelWidth == panel.getWidth()
                && appliedPagerHeight == pager.getHeight()
                && appliedSlotTop == slot.getTop() && appliedSliderTop == slider.getTop()
                && !panel.isLayoutRequested() && !quick.isLayoutRequested()
                && panel.getVisibility() == View.VISIBLE && panel.getAlpha() == revealAlpha
                && panel.getTranslationY() == -dp(panel.getContext(), 48)
                && (scrollParent == null || scrollParent.getTranslationY() == 0f
                    && scrollParent.getVisibility() == View.VISIBLE && scrollParent.getAlpha() == 1f)
                && slider.getVisibility() == View.VISIBLE && slider.getAlpha() == 1f && slider.getScaleY() == 1f
                && quick.getVisibility() == View.VISIBLE && quick.getAlpha() == revealAlpha
                && row.getVisibility() == (shadeExpansion >= 0.55f ? View.INVISIBLE : View.VISIBLE)
                && row.getAlpha() == rowAlpha && pager.getAlpha() == expandedAlpha
                && quick.getBackground() == null && row.getBackground() == null) return;
        // Cancel the stock scroll-container slide, which otherwise moves the two
        // rows through one another after tile sizes and panel offsets were changed.
        if (panel.getParent() instanceof View) {
            View scroll = (View) panel.getParent();
            if (scroll.getTranslationY() != 0f) scroll.setTranslationY(0f);
            if (scroll.getAlpha() != 1f) scroll.setAlpha(1f);
            if (scroll.getVisibility() != View.VISIBLE) scroll.setVisibility(View.VISIBLE);
            if (scroll instanceof ViewGroup) {
                ((ViewGroup) scroll).setClipChildren(false);
                ((ViewGroup) scroll).setClipToPadding(false);
            }
        }
        if (panel.getVisibility() != View.VISIBLE) panel.setVisibility(View.VISIBLE);
        if (panel.getAlpha() != revealAlpha) panel.setAlpha(revealAlpha);
        if (panel.getTranslationY() != -dp(panel.getContext(), 48)) panel.setTranslationY(-dp(panel.getContext(), 48));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        if (quick.getVisibility() != View.VISIBLE) quick.setVisibility(View.VISIBLE);
        if (quick.getAlpha() != revealAlpha) quick.setAlpha(revealAlpha);
        if (quick.getBackground() != null) quick.setBackground(null);
        if (row.getBackground() != null) row.setBackground(null);
        if (row.getVisibility() != (shadeExpansion >= 0.55f ? View.INVISIBLE : View.VISIBLE)) row.setVisibility(shadeExpansion >= 0.55f ? View.INVISIBLE : View.VISIBLE);
        if (row.getAlpha() != rowAlpha) row.setAlpha(rowAlpha);
        if (pager.getAlpha() != expandedAlpha) pager.setAlpha(expandedAlpha);
        View header = expandedHeader.get();
        if (header != null) header.setAlpha(expandedAlpha);
        View footer = expandedFooter.get();
        if (footer != null) footer.setAlpha(expandedAlpha);
        // Recover untranslated positions without temporarily moving the controls.
        slot.getLocationInWindow(motionLocation);
        int compactTop = motionLocation[1];
        slider.getLocationInWindow(motionLocation);
        float sliderTranslation = Math.round((compactTop - motionLocation[1]
                + slider.getTranslationY()) * (1f - p));
        if (slider.getTranslationY() != sliderTranslation) slider.setTranslationY(sliderTranslation);
        if (slider.getVisibility() != View.VISIBLE) slider.setVisibility(View.VISIBLE);
        if (slider.getAlpha() != 1f) slider.setAlpha(1f);
        if (slider.getScaleY() != 1f) slider.setScaleY(1f);
        row.getLocationInWindow(motionLocation);
        int compactRowTop = motionLocation[1];
        pager.getLocationInWindow(motionLocation);
        float pagerTranslation = Math.round((compactRowTop - motionLocation[1]
                + pager.getTranslationY()) * (1f - p));
        if (pager.getTranslationY() != pagerTranslation) pager.setTranslationY(pagerTranslation);
        // Reveal rows only in space already opened above the moving slider.
        // This also prevents labels from being painted underneath brightness.
        int visibleBottom = Math.max(0, Math.min(pager.getHeight(),
                Math.round(slider.getY() - pager.getY() - dp(panel.getContext(), 6))));
        if (shadeExpansion >= 1f) pager.setClipBounds(null);
        else {
            motionPagerClip.set(0, 0, pager.getWidth(), visibleBottom);
            if (!pager.getClipBounds(appliedPagerClip) || !motionPagerClip.equals(appliedPagerClip)) {
                pager.setClipBounds(motionPagerClip);
            }
        }
        appliedShadeExpansion = shadeExpansion;
        appliedPanelWidth = panel.getWidth();
        appliedPagerHeight = pager.getHeight();
        appliedSlotTop = slot.getTop();
        appliedSliderTop = slider.getTop();
        Drawable surface = panel.getBackground();
        if (surface instanceof QsPanelBackground) ((QsPanelBackground) surface).updateGeometry(p);
        // Property setters and the background invalidate only what actually changed.
        // Media geometry is cached independently for this frame.
    }

    private static View childWithId(ViewGroup parent, String entryName) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getId() == View.NO_ID) continue;
            try {
                if (entryName.equals(child.getResources().getResourceEntryName(child.getId()))) {
                    return child;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static View findDescendant(ViewGroup parent, String entryName) {
        View direct = childWithId(parent, entryName);
        if (direct != null) return direct;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof ViewGroup) {
                View found = findDescendant((ViewGroup) child, entryName);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static final class QsPanelBackground extends Drawable {
        private final View panel;
        private final View lastChild;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF area = new RectF();
        private float top, bottom;
        private boolean initialized;

        QsPanelBackground(View panel, View lastChild) {
            this.panel = panel;
            this.lastChild = lastChild;
            paint.setColor(SHADE_CARD_COLOR);
        }

        void updateGeometry(float progress) {
            updateGeometry(progress, true);
        }

        private void updateGeometry(float progress, boolean invalidate) {
            View pager = expandedPager.get();
            if (pager == null || pager.getHeight() == 0 || lastChild.getHeight() == 0) return;
            // Both edges use actual translated child positions in this panel's
            // coordinates. Do not interpolate a second, independent window offset.
            float nextTop = pager.getY() - dp(panel.getContext(), 10) * progress;
            float nextBottom = Math.max(nextTop, bottomEdge(progress));
            if (initialized && top == nextTop && bottom == nextBottom) return;
            top = nextTop;
            bottom = nextBottom;
            initialized = true;
            // Child RenderNode translations do not invalidate the parent's cached
            // background display list. Refresh it only when its own edges change.
            if (invalidate) invalidateSelf();
        }

        float bottomEdge(float progress) {
            return lastChild.getY() + lastChild.getHeight()
                    + dp(panel.getContext(), 4) + dp(panel.getContext(), 10) * progress;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!initialized) updateGeometry(smooth(shadeExpansion), false);
            if (!initialized) return;
            Rect bounds = getBounds();
            area.set(bounds.left, top, bounds.right, bottom);
            float radius = dp(panel.getContext(), SHADE_CORNER_RADIUS_DP);
            canvas.drawRoundRect(area, radius, radius, paint);
        }

        @Override public void setAlpha(int alpha) { if (paint.getAlpha() != alpha) { paint.setAlpha(alpha); invalidateSelf(); } }
        @Override public void setColorFilter(ColorFilter filter) { if (paint.getColorFilter() != filter) { paint.setColorFilter(filter); invalidateSelf(); } }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final WeakHashMap<View, MediaBindings> mediaBindings = new WeakHashMap<>();
    private static final ColorStateList WHITE_ICONS = ThemePalette.WHITE;

    private static void styleMedia(View root) {
        applyCardBackground(root, SHADE_CARD_COLOR, SHADE_CORNER_RADIUS_DP);
        if (root.getBackgroundTintList() != null) root.setBackgroundTintList(null);
        MediaBindings bindings = mediaBindings.get(root);
        if (bindings == null || !bindings.valid()) {
            bindings = new MediaBindings(root);
            mediaBindings.put(root, bindings);
        }
        bindings.apply();
    }

    private static final class MediaElement {
        final WeakReference<View> view;
        final String name;
        final int children;
        MediaElement(View view) {
            this.view = new WeakReference<>(view);
            String entry = "";
            if (view.getId() != View.NO_ID) {
                try { entry = view.getResources().getResourceEntryName(view.getId()); }
                catch (android.content.res.Resources.NotFoundException ignored) { }
            }
            name = entry;
            children = view instanceof ViewGroup ? ((ViewGroup) view).getChildCount() : -1;
        }

        void apply(View child) {
            if (child instanceof TextView) {
                TextView label = (TextView) child;
                int color = name.equals("header_title") || name.equals("media_seamless_text")
                        ? Color.WHITE : ThemePalette.SECONDARY;
                if (label.getCurrentTextColor() != color) label.setTextColor(color);
            } else if (child instanceof ImageButton || child instanceof ImageView && name.equals("media_seamless_image")) {
                ImageView icon = (ImageView) child;
                if (!WHITE_ICONS.equals(icon.getImageTintList())) icon.setImageTintList(WHITE_ICONS);
            } else if (child instanceof SeekBar && name.equals("media_progress_bar")) {
                SeekBar seek = (SeekBar) child;
                Drawable progress = seek.getProgressDrawable();
                if (progress instanceof LayerDrawable) {
                    LayerDrawable layers = (LayerDrawable) progress;
                    Drawable track = layers.findDrawableByLayerId(android.R.id.background);
                    Drawable fill = layers.findDrawableByLayerId(android.R.id.progress);
                    if (track != null) track.setTint(ThemePalette.PROGRESS_TRACK);
                    if (fill != null) fill.setTint(ThemePalette.PROGRESS_FILL);
                }
                if (seek.getThumb() != null) seek.getThumb().setTint(ThemePalette.ACCENT);
            }
            if (name.equals("media_seamless_layout")) {
                applyCardBackground(child, ThemePalette.ICON_SURFACE, SHADE_CORNER_RADIUS_DP);
                if (child.getBackgroundTintList() != null) child.setBackgroundTintList(null);
            }
        }
    }

    private static final class MediaBindings {
        final ArrayList<MediaElement> elements = new ArrayList<>();
        MediaBindings(View root) {
            if (root instanceof ViewGroup) collect((ViewGroup) root);
        }

        private void collect(ViewGroup group) {
            // Also track groups to notice hierarchy replacements and different transport buttons.
            elements.add(new MediaElement(group));
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup) collect((ViewGroup) child);
                else elements.add(new MediaElement(child));
            }
        }

        boolean valid() {
            for (MediaElement element : elements) {
                View view = element.view.get();
                if (view == null || !view.isAttachedToWindow()) return false;
                if (element.children >= 0 && ((ViewGroup) view).getChildCount() != element.children) return false;
            }
            return true;
        }

        void apply() {
            for (MediaElement element : elements) {
                View view = element.view.get();
                if (view != null) element.apply(view);
            }
        }
    }

    private static final class BrightnessBarDrawable extends Drawable {
        private final int height;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF area = new RectF();

        BrightnessBarDrawable(int height) {
            this.height = height;
            track.setColor(ThemePalette.ICON_SURFACE);
            fill.setColor(ThemePalette.PROGRESS_FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float radius = Math.min(height, bounds.height()) / 2f;
            area.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
            canvas.drawRoundRect(area, radius, radius, track);
            float width = bounds.width() * getLevel() / 10000f;
            if (width > 0) {
                area.right = Math.min(bounds.right, bounds.left + Math.max(width, radius * 2));
                canvas.drawRoundRect(area, radius, radius, fill);
            }
        }

        @Override
        protected boolean onLevelChange(int level) {
            invalidateSelf();
            return true;
        }

        @Override
        public int getIntrinsicHeight() { return height; }

        @Override
        public void setAlpha(int alpha) {
            if (track.getAlpha() == alpha && fill.getAlpha() == alpha) return;
            track.setAlpha(alpha);
            fill.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            if (track.getColorFilter() == filter && fill.getColorFilter() == filter) return;
            track.setColorFilter(filter);
            fill.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
