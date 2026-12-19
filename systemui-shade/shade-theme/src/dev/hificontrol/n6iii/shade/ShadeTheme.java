package dev.hificontrol.n6iii.shade;

import static de.robv.android.xposed.XposedHelpers.*;

import android.animation.Animator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.hificontrol.n6iii.shadeprobe.SettingsTheme;
import dev.hificontrol.n6iii.shadeprobe.VolumeTheme;

public final class ShadeTheme implements IXposedHookLoadPackage {
    static final int BACKGROUND = 0xff101012;
    static final int CARD = 0xff202024;
    static final int TRACK = 0xff303034;
    static final int ACTIVE = 0xff3d3634;
    static final int ACCENT = 0xffffc79f;
    static final int TEXT = 0xfff5f5f5;
    static final int MUTED = 0xffbdbdc2;
    static final int RADIUS = 12;
    private static final int COLUMNS = 5;
    private static final String QS = "com.android.systemui.qs.";
    private static final String MEDIA = "com.android.systemui.media.";
    private static final String ROW = "com.android.systemui.statusbar.notification.row.";
    private static final String STACK = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout";
    private static final String PANEL = "com.android.systemui.statusbar.phone.NotificationPanelViewController";
    private WeakReference<ShadeLayout> current = new WeakReference<>(null);
    private WeakReference<View> lastMediaFrame = new WeakReference<>(null);
    private boolean visible;
    private WeakReference<Object> panelController = new WeakReference<>(null);
    private WeakReference<Object> animator = new WeakReference<>(null);

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam pkg) {
        if ("com.android.settings".equals(pkg.packageName)) {
            install("Settings", () -> SettingsTheme.install(pkg.classLoader));
            return;
        }
        if (!"com.android.systemui".equals(pkg.packageName)) return;
        ClassLoader loader = pkg.classLoader;
        install("tiles", () -> tiles(loader));
        install("editor tile filter", () -> hideDarkThemeTile(loader));
        install("volume", () -> VolumeTheme.install(loader));
        install("layout", () -> layout(loader));
        install("brightness", () -> brightness(loader));
        install("media", () -> media(loader));
        install("notifications", () -> notifications(loader));
        install("heads-up status bar", () -> headsUpStatusBar(loader));
    }

    private void hideDarkThemeTile(ClassLoader loader) throws ClassNotFoundException {
        Class<?> state = Class.forName("com.android.systemui.plugins.qs.QSTile$State", false, loader);
        findAndHookMethod(QS + "customize.TileQueryHelper", loader, "addTile",
                String.class, CharSequence.class, state, boolean.class, before(hook -> {
                    if ("dark".equals(hook.args[0])) hook.setResult(null);
                }));
    }

    private void tiles(ClassLoader loader) throws ClassNotFoundException {
        String name = QS + "tileimpl.QSTileViewImpl";
        Class<?> icon = Class.forName("com.android.systemui.plugins.qs.QSIconView", false, loader);
        Class<?> state = Class.forName("com.android.systemui.plugins.qs.QSTile$State", false, loader);
        WeakHashMap<View, GradientDrawable> circles = new WeakHashMap<>();
        findAndHookConstructor(name, loader, Context.class, icon, boolean.class, after(hook -> {
            LinearLayout tile = (LinearLayout) hook.thisObject;
            if (tile.getChildCount() < 2) return;
            boolean editing = tile.getClass().getName().contains(".customize.");
            View glyph = tile.getChildAt(0);
            View labels = tile.getChildAt(1);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(editing ? Gravity.CENTER : Gravity.CENTER_HORIZONTAL);
            tile.setPadding(0, dp(tile, editing ? 3 : 5), 0, dp(tile, editing ? 3 : 2));
            tile.removeView(glyph);
            FrameLayout circle = new FrameLayout(tile.getContext());
            int size = dp(tile, 36);
            circle.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            int glyphSize = dp(tile, editing ? 25 : 22);
            circle.addView(glyph, new FrameLayout.LayoutParams(glyphSize, glyphSize, Gravity.CENTER));
            GradientDrawable fill = surface(tile, TRACK, 0);
            fill.setShape(GradientDrawable.OVAL);
            circle.setBackground(fill);
            tile.addView(circle, 0);
            circles.put(tile, fill);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(tile, editing ? 24 : 28));
            lp.topMargin = dp(tile, 3);
            labels.setLayoutParams(lp);
            labels.setPadding(0, 0, 0, 0);
            if (labels instanceof LinearLayout) ((LinearLayout) labels).setGravity(Gravity.CENTER_HORIZONTAL);
            TextView title = (TextView) getObjectField(tile, "label");
            title.setGravity(Gravity.CENTER);
            title.setTextSize(editing ? 9 : 10);
            title.setIncludeFontPadding(false);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            if (editing) styleEditorTile(tile, 1);
            else styleTile(tile, TEXT);
        }));
        findAndHookMethod(name, loader, "getBackgroundColorForState", int.class, before(hook -> {
            if (hook.thisObject.getClass().getName().contains(".customize.")) {
                hook.setResult((Integer) hook.args[0] == 2 ? ACTIVE : CARD);
            }
        }));
        findAndHookMethod(name, loader, "getLabelColorForState", int.class, before(hook -> {
            if (hook.thisObject.getClass().getName().contains(".customize.")) hook.setResult(TEXT);
        }));
        findAndHookMethod(name, loader, "handleStateChanged", state, after(hook -> {
            View tile = (View) hook.thisObject;
            GradientDrawable fill = circles.get(tile);
            int value = getIntField(hook.args[0], "state");
            boolean editing = tile.getClass().getName().contains(".customize.");
            if (fill == null) {
                if (editing) styleEditorTile(tile, value);
                return;
            }
            int color = value == 2 ? ACTIVE : TRACK;
            if (fill.getColor().getDefaultColor() != color) fill.setColor(color);
            if (editing) styleEditorTile(tile, value);
            else styleTile(tile, value == 0 ? MUTED : TEXT);
        }));
        findAndHookMethod(QS + "tileimpl.QSIconViewImpl", loader, "getIconColorForState",
                Context.class, int.class, before(hook -> {
                    int value = (Integer) hook.args[1];
                    hook.setResult(value == 2 ? ACCENT : value == 0 ? MUTED : TEXT);
                }));
    }

    private static void styleEditorTile(View tile, int state) {
        int color = state == 2 ? ACTIVE : CARD;
        Drawable current = tile.getBackground();
        if (!(current instanceof GradientDrawable)
                || ((GradientDrawable) current).getColor() == null
                || ((GradientDrawable) current).getColor().getDefaultColor() != color) {
            int left = tile.getPaddingLeft(), top = tile.getPaddingTop();
            int right = tile.getPaddingRight(), bottom = tile.getPaddingBottom();
            tile.setBackgroundTintList(null);
            tile.setBackground(surface(tile, color, RADIUS));
            tile.setPadding(left, top, right, bottom);
        }
        ColorStateList tint = tile.getBackgroundTintList();
        if (tint == null || tint.getDefaultColor() != color) {
            tile.setBackgroundTintList(ColorStateList.valueOf(color));
        }
        TextView label = (TextView) getObjectField(tile, "label");
        if (label.getCurrentTextColor() != TEXT) label.setTextColor(TEXT);
        ((View) getObjectField(tile, "secondaryLabel")).setVisibility(View.GONE);
        ((View) getObjectField(tile, "sideView")).setVisibility(View.GONE);
    }

    private static void styleTile(View tile, int color) {
        if (tile.getBackground() != null) tile.setBackground(null);
        TextView label = (TextView) getObjectField(tile, "label");
        if (label.getCurrentTextColor() != color) label.setTextColor(color);
        ((View) getObjectField(tile, "secondaryLabel")).setVisibility(View.GONE);
        ((View) getObjectField(tile, "sideView")).setVisibility(View.GONE);
    }

    private void layout(ClassLoader loader) {
        findAndHookMethod(QS + "QuickQSPanel", loader, "setMaxTiles", int.class,
                before(hook -> hook.args[0] = COLUMNS));
        findAndHookMethod(QS + "QuickQSPanel$QQSSideLabelTileLayout", loader, "onMeasure",
                int.class, int.class, before(hook -> {
                    setIntField(hook.thisObject, "mResourceColumns", COLUMNS);
                    callMethod(hook.thisObject, "setMaxColumns", COLUMNS);
                    setIntField(hook.thisObject, "mMaxCellHeight", dp((View) hook.thisObject, 76));
                }));
        findAndHookMethod(QS + "PagedTileLayout", loader, "setMaxColumns", int.class,
                before(hook -> hook.args[0] = COLUMNS));
        findAndHookMethod(QS + "PagedTileLayout", loader, "onMeasure", int.class, int.class,
                before(hook -> {
                    if (getIntField(hook.thisObject, "mMinRows") != 2) {
                        callMethod(hook.thisObject, "setMinRows", 2);
                    }
                }));
        findAndHookMethod(QS + "SideLabelTileLayout", loader, "updateMaxRows", int.class, int.class,
                before(hook -> {
                    if (hook.thisObject.getClass().getName().contains("QuickQSPanel")) return;
                    setIntField(hook.thisObject, "mMaxAllowedRows", 2);
                    setIntField(hook.thisObject, "mResourceColumns", COLUMNS);
                    setIntField(hook.thisObject, "mMaxCellHeight", dp((View) hook.thisObject, 76));
                }));
        findAndHookMethod(PANEL, loader, "onHeightUpdated", float.class, before(hook -> {
            float height = (Float) hook.args[0];
            if (panelController.get() != hook.thisObject) panelController = new WeakReference<>(hook.thisObject);
            visible = height > 0 && getIntField(hook.thisObject, "mBarState") == 0;
            ShadeLayout theme = current.get();
            if (theme != null) {
                theme.setOpen(visible);
                theme.setPanelHeight(height,
                        Boolean.TRUE.equals(getObjectField(hook.thisObject, "mClosing")),
                        Boolean.TRUE.equals(getObjectField(hook.thisObject, "mTracking")));
            }
        }));
        findAndHookMethod(PANEL, loader, "shouldQuickSettingsIntercept",
                float.class, float.class, float.class, after(hook -> {
                    // The native header bounds do not follow the translated tile row.
                    // Extend the hit area only once the native code detects a downward drag.
                    if (!visible || Boolean.TRUE.equals(hook.getResult()) || (Float) hook.args[2] <= 0f) return;
                    ShadeLayout theme = current.get();
                    if (theme != null && theme.isOnCompactTiles((View) getObjectField(hook.thisObject, "mView"),
                            (Float) hook.args[0], (Float) hook.args[1])
                            && !Boolean.TRUE.equals(getObjectField(hook.thisObject, "mKeyguardShowing"))
                            && !Boolean.TRUE.equals(getObjectField(hook.thisObject, "mCollapsedOnDown"))
                            && !Boolean.TRUE.equals(getObjectField(hook.thisObject, "mQsExpanded"))
                            && Boolean.TRUE.equals(callMethod(hook.thisObject, "isQsExpansionEnabled"))) {
                        hook.setResult(true);
                    }
                }));
        findAndHookMethod(PANEL, loader, "onExpandingFinished", after(hook -> {
            ShadeLayout theme = current.get();
            if (theme != null) theme.onPanelSettled();
        }));
        Runnable collapseFromEdge = () -> {
            Object controller = panelController.get();
            if (controller != null) callMethod(controller, "collapse", false, 1f);
        };
        findAndHookMethod("com.android.systemui.statusbar.phone.NotificationShadeWindowView",
                loader, "dispatchTouchEvent", MotionEvent.class, before(hook -> {
                    ShadeLayout theme = current.get();
                    if (theme == null) return;
                    View window = (View) hook.thisObject;
                    MotionEvent event = (MotionEvent) hook.args[0];
                    if (theme.dispatchCompactBrightnessTouch(window, event)
                            || theme.dispatchFullNotificationTouch(window, event, collapseFromEdge)) {
                        hook.setResult(true);
                    }
                }));
        findAndHookMethod(QS + "QSFragment", loader, "setQsExpansion", float.class, float.class,
                after(hook -> {
                    ViewGroup container = (ViewGroup) getObjectField(hook.thisObject, "mContainer");
                    if (container == null) return;
                    ShadeLayout theme = current.get();
                    if (theme == null || theme.container != container) {
                        theme = ShadeLayout.attach(container);
                        if (theme == null) return;
                        current = new WeakReference<>(theme);
                        theme.setMedia(lastMediaFrame.get());
                    }
                    theme.setOpen(visible);
                    theme.setExpansion((Float) hook.args[0]);
                }));
        findAndHookMethod(QS + "QSDetailClipper", loader, "animateCircularClip",
                int.class, int.class, boolean.class, Animator.AnimatorListener.class, before(hook -> {
                    ShadeLayout theme = current.get();
                    if (!visible || theme == null) return;
                    View detail = (View) getObjectField(hook.thisObject, "mDetail");
                    if (!theme.isEditorContent(detail)) return;
                    boolean opening = Boolean.TRUE.equals(hook.args[2]);
                    theme.cancelPendingEditorOpening();
                    callMethod(hook.thisObject, "cancelAnimator");
                    if (opening) callMethod(hook.thisObject, "showBackground");
                    Animator transition = theme.createEditorTransition(detail, opening,
                            (Animator.AnimatorListener) hook.args[3]);
                    if (!opening) transition.addListener((Animator.AnimatorListener)
                            getObjectField(hook.thisObject, "mGoneOnEnd"));
                    setObjectField(hook.thisObject, "mAnimator", transition);
                    if (opening) theme.startWhenEditorTilesReady(transition);
                    else theme.startEditorClosing(transition);
                    hook.setResult(null);
                }));
        findAndHookMethod(QS + "QSAnimator", loader, "setPosition", float.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (!visible || theme == null) return;
            if (animator.get() != hook.thisObject) {
                callMethod(hook.thisObject, "clearAnimationState");
                animator = new WeakReference<>(hook.thisObject);
            }
            hook.setResult(null);
        }));
        findAndHookMethod(QS + "QSContainerImpl", loader, "setFancyClipping",
                int.class, int.class, int.class, boolean.class, before(hook -> {
                    ShadeLayout theme = current.get();
                    if (!visible || theme == null) return;
                    if (theme.isEditing()) {
                        hook.args[3] = false;
                    } else if (Boolean.TRUE.equals(hook.args[3])) {
                        hook.args[0] = Math.max((Integer) hook.args[0], theme.clippingBottom());
                    }
                }));
        findAndHookMethod(QS + "QSContainerImpl", loader, "dispatchDraw", Canvas.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (theme == null || theme.container != hook.thisObject) return;
            if (theme.shouldSkipCompactControls()) {
                hook.setResult(null);
            } else {
                theme.drawSurface((Canvas) hook.args[0]);
            }
        }));
    }

    private void brightness(ClassLoader loader) {
        findAndHookMethod("com.android.systemui.settings.brightness.BrightnessSliderView", loader,
                "onFinishInflate", after(hook -> {
                    View view = (View) hook.thisObject;
                    SeekBar seek = (SeekBar) getObjectField(view, "mSlider");
                    int height = dp(view, 26);
                    seek.setProgressDrawable(new BrightnessTrack(height));
                    seek.setThumb(null);
                    seek.setPadding(dp(view, 14), 0, dp(view, 14), 0);
                    seek.setMinimumHeight(height);
                    ViewGroup.LayoutParams layout = seek.getLayoutParams();
                    layout.height = height;
                    seek.setLayoutParams(layout);
                }));
    }

    private void media(ClassLoader loader) throws ClassNotFoundException {
        Class<?> data = Class.forName(MEDIA + "MediaData", false, loader);
        findAndHookMethod(MEDIA + "MediaControlPanel", loader, "bindPlayer", data, String.class,
                after(hook -> {
                    Object holder = getObjectField(hook.thisObject, "mPlayerViewHolder");
                    if (holder == null) return;
                    View player = (View) callMethod(holder, "getPlayer");
                    player.setBackground(surface(player, CARD, RADIUS));
                    player.setBackgroundTintList(ColorStateList.valueOf(CARD));
                    stylePlayerContent(player);
                }));
        findAndHookMethod(MEDIA + "MediaHierarchyManager", loader, "updateHostAttachment", after(hook -> {
            Object carousel = getObjectField(hook.thisObject, "mediaCarouselController");
            View frame = (View) callMethod(carousel, "getMediaFrame");
            if (frame == lastMediaFrame.get()) return;
            lastMediaFrame = new WeakReference<>(frame);
            ShadeLayout theme = current.get();
            if (theme != null) theme.setMedia(frame);
        }));
        findAndHookMethod(MEDIA + "MediaHost", loader, "init", int.class, before(hook -> {
            if ((Integer) hook.args[0] == 0) callMethod(hook.thisObject, "setExpansion", 0f);
        }));
        findAndHookMethod(MEDIA + "MediaDataFilter", loader, "onSwipeToDismiss", after(hook -> {
            Map<?, ?> entries = (Map<?, ?>) getObjectField(hook.thisObject, "userEntries");
            for (Object key : new ArrayList<>(entries.keySet())) {
                if (key instanceof String) callMethod(hook.thisObject, "onMediaDataRemoved", key);
            }
        }));
    }

    private static void stylePlayerContent(View view) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(view.getId() == id(view, "media_artist") ? MUTED : TEXT);
        } else if (view instanceof ImageButton || view instanceof ImageView
                && view.getId() == id(view, "media_seamless_image")) {
            ((ImageView) view).setImageTintList(ColorStateList.valueOf(TEXT));
        }
        if (view.getId() == id(view, "media_seamless_layout")) {
            view.setBackgroundTintList(null);
            view.setBackground(surface(view, TRACK, RADIUS));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) stylePlayerContent(group.getChildAt(i));
        }
    }

    private void headsUpStatusBar(ClassLoader loader) {
        findAndHookMethod("com.android.systemui.statusbar.phone.HeadsUpAppearanceController",
                loader, "shouldBeVisible", before(hook -> {
                    // The real heads-up card is managed separately. The status-bar
                    // announcement occupies the same space as Cayin's audio indicators.
                    if (!visible) hook.setResult(false);
                }));
    }

    private void notifications(ClassLoader loader) throws ClassNotFoundException {
        String footer = ROW + "FooterView";
        XC_MethodHook styleFooter = after(hook -> {
            View view = (View) hook.thisObject;
            styleNotificationAction(find(view, "manage_text"));
            styleNotificationAction(find(view, "dismiss_text"));
        });
        findAndHookMethod(footer, loader, "onFinishInflate", styleFooter);
        findAndHookMethod(footer, loader, "onConfigurationChanged", Configuration.class, styleFooter);
        Class<?> row = Class.forName(ROW + "ExpandableNotificationRow", false, loader);
        WeakHashMap<View, WeakReference<Drawable>> styled = new WeakHashMap<>();
        findAndHookMethod(ROW + "NotificationBackgroundView", loader, "onDraw", Canvas.class,
                before(hook -> {
                    View view = (View) hook.thisObject;
                    if (!visible || !row.isInstance(view.getParent())) return;
                    Drawable nativeBackground = (Drawable) getObjectField(view, "mBackground");
                    if (nativeBackground == null) return;
                    WeakReference<Drawable> ref = styled.get(view);
                    if (ref != null && ref.get() == nativeBackground) return;
                    Drawable background = surface(view, CARD, RADIUS);
                    background.setAlpha(nativeBackground.getAlpha());
                    background.setCallback(view);
                    nativeBackground.setCallback(null);
                    setObjectField(view, "mBackground", background);
                    styled.put(view, new WeakReference<>(background));
                }));
        findAndHookMethod(STACK, loader, "onDraw", Canvas.class, before(hook -> {
            if (visible) hook.setResult(null);
        }));
        findAndHookMethod(STACK, loader, "setExpandedHeight", float.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (theme != null) hook.args[0] = theme.notificationExpandedHeight(
                    (View) hook.thisObject, (Float) hook.args[0]);
        }));
        findAndHookMethod(STACK, loader, "isScrollingEnabled", after(hook -> {
            ShadeLayout theme = current.get();
            if (visible && theme != null && theme.isFullNotificationList((View) hook.thisObject)) {
                hook.setResult(true);
            }
        }));
        findAndHookMethod(STACK, loader, "setShouldShowShelfOnly", boolean.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (visible && theme != null && theme.isFullEdgeClosing((View) hook.thisObject)) {
                hook.args[0] = false;
            }
        }));
        findAndHookMethod(STACK, loader, "setQsExpansionFraction", float.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (visible && theme != null && (theme.isFullEdgeClosing((View) hook.thisObject)
                    || theme.isFullNotificationList((View) hook.thisObject)
                    && (Float) hook.args[0] == 1f
                    && Float.valueOf(1f).equals(getObjectField(hook.thisObject, "mQsExpansionFraction")))) {
                // Repeated full-QS updates otherwise pull native scroll position back to zero.
                hook.setResult(null);
            }
        }));
        findAndHookMethod(STACK, loader, "getScrollRange", after(hook -> {
            ShadeLayout theme = current.get();
            if (visible && theme != null) {
                hook.setResult(theme.scrollRangeToNotificationFooter(
                        (View) hook.thisObject, (Integer) hook.getResult()));
            }
        }));
        findAndHookMethod(STACK, loader, "setTopPadding", int.class, boolean.class, before(hook -> {
            ShadeLayout theme = current.get();
            if (!visible || theme == null) return;
            // Native full QS reserves space for its unthemed tall media host.
            // The themed layout already positions the viewport below the actual card.
            hook.args[0] = Math.min((Integer) hook.args[0], dp((View) hook.thisObject, 180));
            hook.args[1] = false;
        }));
        findAndHookMethod(STACK, loader, "setQsExpanded", boolean.class, before(hook -> {
            if (visible) hook.args[0] = false;
        }));
        findAndHookMethod(STACK, loader, "setRoundedClippingBounds", int.class, int.class,
                int.class, int.class, int.class, int.class, before(hook -> {
                    // Rows move together with their viewport. Use the native clip only
                    // at the bottom, where notifications pass under navigation.
                    if (visible) {
                        hook.args[1] = 0;
                        int height = ((View) hook.thisObject).getHeight();
                        if (height > 0) hook.args[3] = height;
                    }
                }));
    }

    private static void styleNotificationAction(View button) {
        if (button == null) return;
        int left = button.getPaddingStart(), top = button.getPaddingTop();
        int right = button.getPaddingEnd(), bottom = button.getPaddingBottom();
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffc79f),
                surface(button, CARD, 24), null));
        button.setPaddingRelative(left, top, right, bottom);
        if (button instanceof TextView) ((TextView) button).setTextColor(TEXT);
    }

    static int dp(View view, float value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static int id(View root, String key) {
        return root.getResources().getIdentifier(key, "id", "com.android.systemui");
    }

    static View find(View root, String key) {
        int viewId = id(root, key);
        return viewId == 0 ? null : root.findViewById(viewId);
    }

    static GradientDrawable surface(View view, int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(view, radius));
        return result;
    }

    private interface Install { void run() throws Throwable; }
    private interface Action { void run(XC_MethodHook.MethodHookParam hook) throws Throwable; }

    private static void install(String name, Install hooks) {
        try { hooks.run(); }
        catch (Throwable error) { XposedBridge.log("Hi-Fi Shade " + name + ": " + error); }
    }

    private static XC_MethodHook before(Action action) {
        return new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam hook) {
                install("callback", () -> action.run(hook));
            }
        };
    }

    private static XC_MethodHook after(Action action) {
        return new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam hook) {
                install("callback", () -> action.run(hook));
            }
        };
    }
}
