package dev.hificontrol.n6iii.shade;

import static dev.hificontrol.n6iii.shade.ShadeTheme.*;
import static de.robv.android.xposed.XposedHelpers.*;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.PropertyValuesHolder;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.RectF;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.SystemClock;
import android.graphics.drawable.Drawable;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toolbar;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.IdentityHashMap;
import java.util.Map;

/** Positions the native slider and cards from one set of window coordinates. */
final class ShadeLayout implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    final ViewGroup container;
    private final View root, quick, compactRow, slider, pager, panel, scrollHost, stack, spacer, editor;
    private final View nativeDate, duplicateClock, statusIcons, editorContent, editorList;
    private final TextClock date;
    private final View footerActions;
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF surfaceBounds = new RectF();
    private final Rect viewport = new Rect();
    private final Rect oldClip = new Rect();
    private final Matrix windowTransform = new Matrix();
    private final float[] position = new float[2];
    private final ColorDrawable backdrop = new ColorDrawable(BACKGROUND);
    private final View[] shadeScrims;
    private final float[] shadeScrimAlphas = new float[3];
    private final Runnable restoreClosingBackdrop = this::restoreBackdropAlpha;
    private boolean backdropFading;
    private boolean holdBackdropThroughClose;
    private Drawable originalBackdrop;
    private WeakReference<View> mediaFrame = new WeakReference<>(null);
    private WeakReference<ViewGroup> mediaContent = new WeakReference<>(null);
    private float expansion;
    private float panelHeight, shadeCloseStart;
    private float closingExpansion, closingInitialOffset;
    private float edgeDragOffset;
    private boolean upwardSwipeCanClose, draggingShadeFromEdge;
    private ValueAnimator edgeDragReturn;
    private boolean compactOpeningSettled;
    private float lastStackExpandedHeight = Float.NaN;
    private int lastMediaHeight;
    private final Map<View, Rect> shadeClipBeforeClose = new IdentityHashMap<>();
    private boolean open;
    private long compactClosedUntil;
    private boolean applied;
    private float nativeStackY, lastStackY;
    private float notificationAnchor = Float.NaN;
    private boolean holdingNotificationAnchor;
    private ValueAnimator notificationAnchorRecovery;
    private float moveMediaY, lastMediaY;
    private int notificationMargin = -1;
    private int notificationViewportEnd;
    private boolean dispatchingBrightnessTouch;
    private boolean dispatchingNotificationTouch;
    private boolean draggingNotifications;
    private float touchDownX, touchDownY;
    private int touchDownScroll;
    private final int touchSlop;
    private final int[] touchLocation = new int[2];
    private int visibilityBeforeEditor = -1;
    private Animator pendingEditorOpening;
    private Animator closingEditor;
    private final Runnable editorOpeningTimeout = this::startPendingEditorOpening;

    static ShadeLayout attach(ViewGroup container) {
        View quick = find(container, "quick_qs_panel");
        View slider = find(container, "brightness_slider");
        View pager = find(container, "qs_pager");
        View stack = find(container.getRootView(), "notification_stack_scroller");
        if (!(quick instanceof LinearLayout) || ((LinearLayout) quick).getChildCount() == 0
                || slider == null || pager == null || stack == null
                || !(slider.getParent() instanceof LinearLayout)
                || slider.getParent() != pager.getParent()) return null;
        return new ShadeLayout(container, (LinearLayout) quick, slider, pager, stack);
    }

    private ShadeLayout(ViewGroup container, LinearLayout quick, View slider, View pager, View stack) {
        this.container = container;
        this.touchSlop = ViewConfiguration.get(container.getContext()).getScaledTouchSlop();
        this.root = container.getRootView();
        this.shadeScrims = new View[] {
                find(root, "scrim_behind"), find(root, "scrim_notifications"), find(root, "scrim_in_front")
        };
        this.quick = quick;
        this.compactRow = quick.getChildAt(0);
        this.slider = slider;
        this.pager = pager;
        this.stack = stack;
        this.editor = find(container, "qs_customize");
        this.editorContent = editor == null ? null : find(editor, "customize_container");
        this.editorList = editor == null ? null : editor.findViewById(android.R.id.list);
        nativeDate = find(container, "date_container");
        View statusRow = find(container, "quick_qs_status_icons");
        duplicateClock = statusRow == null ? null : find(statusRow, "clock");
        statusIcons = statusRow == null ? null : find(statusRow, "rightLayout");
        if (statusIcons != null) {
            for (View view = statusIcons; view != container && view.getParent() instanceof ViewGroup; ) {
                ViewGroup parent = (ViewGroup) view.getParent();
                parent.setClipChildren(false);
                parent.setClipToPadding(false);
                view = parent;
            }
        }
        addStatusTime(statusIcons);
        footerActions = attachFooterActions();
        date = new TextClock(container.getContext());
        String dateFormat = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEE d MMMM");
        date.setFormat12Hour(dateFormat);
        date.setFormat24Hour(dateFormat);
        date.setTextColor(TEXT);
        date.setTextSize(15);
        date.setIncludeFontPadding(false);
        date.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        date.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams dateParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(container, 24), Gravity.TOP | Gravity.START);
        dateParams.setMarginStart(dp(container, 32));
        container.addView(date, dateParams);
        LinearLayout panel = (LinearLayout) slider.getParent();
        this.panel = panel;
        this.scrollHost = (View) panel.getParent();
        spacer = new View(container.getContext());
        quick.addView(spacer, 1, new LinearLayout.LayoutParams(-1, dp(quick, 46)));

        ViewGroup.LayoutParams nativeParams = slider.getLayoutParams();
        panel.removeView(slider);
        panel.addView(slider, panel.indexOfChild(pager) + 1, nativeParams);
        if (nativeParams instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) nativeParams;
            margins.topMargin = dp(slider, 8);
            margins.bottomMargin = dp(slider, 6);
        }

        quick.setBackground(null);
        compactRow.setBackground(null);
        panel.setBackground(null);
        quick.setClipChildren(false);
        quick.setClipToPadding(false);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        if (scrollHost instanceof ViewGroup) {
            ((ViewGroup) scrollHost).setClipChildren(false);
            ((ViewGroup) scrollHost).setClipToPadding(false);
        }
        surface.setColor(CARD);
        root.getViewTreeObserver().addOnPreDrawListener(this);
        container.addOnAttachStateChangeListener(this);
    }

    private void addStatusTime(View icons) {
        if (!(icons instanceof ViewGroup)) return;
        View child = ((ViewGroup) icons).getChildAt(0);
        if (!(child instanceof LinearLayout)) return;
        LinearLayout line = (LinearLayout) child;
        TextClock clock = new TextClock(container.getContext());
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(TEXT);
        clock.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        clock.setTextSize(14);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setIncludeFontPadding(false);
        LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        dimensions.setMarginStart(dp(container, 4));
        line.addView(clock, dimensions);
    }

    void setOpen(boolean value) {
        if (open == value) return;
        open = value;
        if (open) {
            root.removeCallbacks(restoreClosingBackdrop);
            restoreBackdropAlpha();
            compactOpeningSettled = false;
            compactClosedUntil = 0;
            prepareNotificationViewport();
        } else {
            restoreNotificationMargin();
            if (backdropFading) {
                setClosingBackdropAlpha(0f);
                holdBackdropThroughClose = true;
                root.postDelayed(restoreClosingBackdrop, 320);
            }
            if (shadeCloseStart > 0f || expansion <= .02f) compactClosedUntil = SystemClock.uptimeMillis() + 280;
            resetShadeClose();
            endEditing();
            restore();
        }
        container.invalidate();
    }

    boolean shouldSkipCompactControls() {
        return !open && SystemClock.uptimeMillis() < compactClosedUntil
                || open && !applied && !isEditing()
                || isBodyClosing()
                && surfaceBounds.bottom <= y(root) + dp(root, 32) - y(container);
    }

    boolean isCompact() {
        return expansion <= .02f;
    }

    boolean isOnCompactTiles(View panelView, float x, float y) {
        if (!open || !applied || !isCompact() || isBodyClosing() || isEditing()
                || !compactRow.isShown()) return false;
        panelView.getLocationOnScreen(touchLocation);
        float screenX = x + touchLocation[0];
        float screenY = y + touchLocation[1];
        compactRow.getLocationOnScreen(touchLocation);
        return screenX >= touchLocation[0] && screenX < touchLocation[0] + compactRow.getWidth()
                && screenY >= touchLocation[1] && screenY < touchLocation[1] + compactRow.getHeight();
    }

    void onPanelSettled() {
        if (open && shadeCloseStart == 0f) compactOpeningSettled = true;
    }

    void setPanelHeight(float height, boolean closing, boolean tracking) {
        if (!open || shadeCloseStart > 0f && height > shadeCloseStart) {
            resetShadeClose();
        } else if (shadeCloseStart == 0f && height < panelHeight - .5f
                && (closing || isCompact() && compactOpeningSettled && tracking)) {
            shadeCloseStart = panelHeight;
            closingExpansion = expansion;
            closingInitialOffset = 0f;
        }
        if (shadeCloseStart > 0f && panelHeight != height) container.invalidate();
        panelHeight = height;
    }

    float notificationExpandedHeight(View view, float height) {
        if (view != stack) return height;
        if (isBodyClosing() && !Float.isNaN(lastStackExpandedHeight)) {
            return lastStackExpandedHeight;
        }
        lastStackExpandedHeight = height;
        return height;
    }

    private void resetShadeClose() {
        shadeCloseStart = 0f;
        closingInitialOffset = 0f;
        closingExpansion = 0f;
        edgeDragOffset = 0f;
        if (edgeDragReturn != null) {
            edgeDragReturn.cancel();
            edgeDragReturn = null;
        }
        for (Map.Entry<View, Rect> entry : shadeClipBeforeClose.entrySet()) {
            entry.getKey().setClipBounds(entry.getValue());
        }
        shadeClipBeforeClose.clear();
    }

    void setExpansion(float value) {
        float next = Math.max(0, Math.min(1, value));
        if (expansion == next) return;
        expansion = next;
        if (open) container.invalidate();
    }

    void setMedia(View frame) {
        if (mediaFrame.get() == frame) return;
        restoreMedia();
        mediaFrame = new WeakReference<>(frame);
        View content = frame == null ? null : find(frame, "media_carousel");
        mediaContent = new WeakReference<>(content instanceof ViewGroup ? (ViewGroup) content : null);
    }

    @Override public boolean onPreDraw() {
        if (open && isEditing()) {
            prepareEditor();
            if (pendingEditorOpening != null && hasLaidOutTile(editorList)) {
                startPendingEditorOpening();
            }
            return true;
        }
        endEditing();
        if (!open) {
            restore();
            return true;
        }
        if (slider.getHeight() == 0 || spacer.getHeight() == 0) return true;
        if (!applied) {
            applied = true;
            originalBackdrop = root.getBackground();
            root.setBackground(backdrop);
        }

        float layoutExpansion = shadeCloseStart > 0f ? closingExpansion : expansion;
        float progress = layoutExpansion * layoutExpansion * (3f - 2f * layoutExpansion);
        scrollHost.setVisibility(View.VISIBLE);
        scrollHost.setTranslationY(0);
        scrollHost.setAlpha(1);
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(1);
        quick.setVisibility(View.VISIBLE);
        quick.setAlpha(1);
        slider.setVisibility(View.VISIBLE);
        slider.setAlpha(1);

        if (nativeDate != null) nativeDate.setAlpha(0f);
        if (duplicateClock != null) duplicateClock.setAlpha(0f);
        float statusOrigin = y(root);
        if (statusIcons != null && statusIcons.getHeight() > 0) {
            View percent = find(statusIcons, "battery_percentage_view");
            if (percent instanceof TextView) {
                TextView battery = (TextView) percent;
                if (battery.getTypeface() == null || !battery.getTypeface().isBold()) {
                    battery.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    battery.setTextSize(14);
                }
            }
            float nativeTop = y(statusIcons) - statusIcons.getTranslationY();
            float targetTop = statusOrigin + dp(container, 24) - statusIcons.getHeight() / 2f;
            statusIcons.setTranslationY(targetTop - nativeTop);
        }

        float compactRowTop = y(compactRow) - compactRow.getTranslationY();
        float closeOffset = edgeDragOffset;
        if (shadeCloseStart > 0f) {
            float heightFraction = Math.max(0f, Math.min(1f, panelHeight / shadeCloseStart));
            closeOffset = (shadeCloseStart + closingInitialOffset) * heightFraction - shadeCloseStart;
        }
        float notificationOpacity = 1f;
        if (closeOffset < 0f) {
            float distance = -closeOffset / Math.max(1f, root.getHeight() * .82f);
            // Finish fading the notifications before revealing the underlying app.
            notificationOpacity = closingOpacity(distance / .56f);
            setClosingBackdropAlpha(closingOpacity((distance - .56f) / .44f));
        } else if (backdropFading && !holdBackdropThroughClose) {
            restoreBackdropAlpha();
        }
        float compactAnchor = statusOrigin + dp(container, 74) + closeOffset;
        float controlsTop = compactAnchor + dp(container, 14) * progress;
        float compactOffset = compactAnchor - compactRowTop;
        float pagerTop = y(pager) - pager.getTranslationY();
        float pagerOffset = controlsTop - pagerTop;
        pager.setTranslationY(pagerOffset);
        float controlsSurfaceTop = controlsTop - dp(container, 6);
        float statusBottom = statusOrigin + dp(container, 32);
        float footerCenter = (statusBottom + controlsSurfaceTop + closeOffset) / 2f;
        float compactDateCenter = compactAnchor - dp(container, 25);
        float dateCenter = compactDateCenter + (footerCenter - compactDateCenter) * progress;
        float nativeDateTop = y(date) - date.getTranslationY();
        date.setTranslationY(dateCenter - nativeDateTop - date.getHeight() / 2f);
        date.setVisibility(View.VISIBLE);
        placeFooter(footerCenter, progress);
        if (closeOffset < 0f && footerActions != null && footerActions.getVisibility() == View.VISIBLE) {
            clipToStatusBar(footerActions, statusBottom);
        }


        float compactTop = y(spacer) + dp(slider, 3) + compactOffset;
        float fullTop = y(slider) - slider.getTranslationY();
        // The slider also clips the second row. Follow the gesture directly so
        // the row starts to uncover as soon as the shade expands.
        float brightnessTop = compactTop + (fullTop + pagerOffset - compactTop) * layoutExpansion;
        slider.setTranslationY(brightnessTop - fullTop);
        compactRow.setTranslationY(controlsTop - compactRowTop);
        if (closeOffset < 0f) {
            clipToStatusBar(compactRow, statusBottom);
            clipToStatusBar(pager, statusBottom);
            clipToStatusBar(slider, statusBottom);
            clipToStatusBar(date, statusBottom);
        }
        float fade = Math.min(1f, layoutExpansion / .45f);
        compactRow.setAlpha(1f - fade);
        pager.setAlpha(fade);
        boolean compactRowOffScreen = closeOffset < 0f && y(compactRow) + compactRow.getHeight() <= statusBottom;
        compactRow.setVisibility(fade == 1f || compactRowOffScreen ? View.INVISIBLE : View.VISIBLE);
        if (compactRowOffScreen) quick.setVisibility(View.INVISIBLE);
        pager.setVisibility(fade == 0f ? View.INVISIBLE : View.VISIBLE);
        if (layoutExpansion < 1f) {
            viewport.set(0, 0, pager.getWidth(), Math.max(0,
                    Math.min(pager.getHeight(), Math.round(brightnessTop - controlsTop - dp(pager, 4)))));
            if (!pager.getClipBounds(oldClip) || !viewport.equals(oldClip)) pager.setClipBounds(viewport);
        } else if (!isBodyClosing() && pager.getClipBounds(oldClip)) pager.setClipBounds(null);

        float bottom = brightnessTop + slider.getHeight() + dp(slider, 3);
        float containerTop = y(container);
        float left = dp(container, 16);
        float top = controlsSurfaceTop - containerTop;
        float right = container.getWidth() - left;
        float panelBottom = bottom - containerTop;
        if (surfaceBounds.left != left || surfaceBounds.top != top
                || surfaceBounds.right != right || surfaceBounds.bottom != panelBottom) {
            surfaceBounds.set(left, top, right, panelBottom);
            container.invalidate();
        }

        float nextTop = bottom + dp(container, 4);
        View frame = displayedMedia();
        if (frame != null && frame.isAttachedToWindow() && frame.getVisibility() == View.VISIBLE
                && frame.getHeight() > 0 && frame.getAlpha() > 0f
                && frame.getWindowToken() != null && frame.getWindowToken().equals(container.getWindowToken())) {
            float translation = frame.getTranslationY();
            float base = translation == lastMediaY ? translation - moveMediaY : translation;
            moveMediaY = nextTop - (y(frame) - translation + base);
            lastMediaY = base + moveMediaY;
            frame.setTranslationY(lastMediaY);
            lastMediaHeight = frame.getHeight();
            if (closeOffset < 0f) clipToStatusBar(frame, statusBottom);
            nextTop += lastMediaHeight + dp(container, 4);
        } else {
            restoreMedia();
            if (closeOffset < 0f && lastMediaHeight > 0) {
                nextTop += lastMediaHeight + dp(container, 4);
            } else {
                lastMediaHeight = 0;
            }
        }
        if (stack.getVisibility() != View.VISIBLE) stack.setVisibility(View.VISIBLE);
        if (stack.getAlpha() != notificationOpacity) stack.setAlpha(notificationOpacity);
        placeNotifications(nextTop, closeOffset);
        return true;
    }

    private View attachFooterActions() {
        View found = find(container, "qs_footer_actions_container");
        if (!(found instanceof LinearLayout) || !(found.getParent() instanceof ViewGroup)) return null;

        LinearLayout actions = (LinearLayout) found;
        int size = dp(container, 38);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(0, 0, 0, 0);
        for (int i = 0; i < actions.getChildCount(); i++) {
            View button = actions.getChildAt(i);
            if (button.getClass() == View.class) {
                button.setVisibility(View.GONE);
                continue;
            }
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(size, size);
            buttonParams.setMarginStart(dp(container, 5));
            button.setLayoutParams(buttonParams);
            button.setPadding(0, 0, 0, 0);
            button.setBackgroundTintList(null);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffc79f),
                    surface(button, CARD, 10), null));
            View icon = button instanceof ImageView ? button : find(button, "settings_button");
            if (icon instanceof ImageView) {
                ImageView image = (ImageView) icon;
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageTintList(ColorStateList.valueOf(TEXT));
                int padding = dp(container, 7);
                image.setPadding(padding, padding, padding, padding);
                if (image != button) {
                    image.setBackground(null);
                    FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(size, size, Gravity.CENTER);
                    image.setLayoutParams(iconParams);
                }
            }
        }

        ((ViewGroup) actions.getParent()).removeView(actions);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, size, Gravity.TOP | Gravity.END);
        params.setMarginEnd(dp(container, 16));
        actions.setElevation(dp(container, 8));
        actions.setVisibility(View.INVISIBLE);
        container.addView(actions, params);
        return actions;
    }

    private void placeFooter(float center, float progress) {
        if (footerActions == null) return;
        float fade = Math.max(0, Math.min(1, (expansion - .72f) / .26f));
        footerActions.setVisibility(fade == 0 ? View.INVISIBLE : View.VISIBLE);
        footerActions.setAlpha(fade);
        float targetScale = .82f + .18f * progress;
        float nativeCenter = y(footerActions) - footerActions.getTranslationY()
                + footerActions.getPivotY() * footerActions.getScaleY();
        footerActions.setPivotX(footerActions.getWidth());
        footerActions.setPivotY(footerActions.getHeight() / 2f);
        footerActions.setScaleX(targetScale);
        footerActions.setScaleY(targetScale);
        footerActions.setTranslationY(center - nativeCenter);
    }

    private void prepareNotificationViewport() {
        if (!(stack.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) stack.getLayoutParams();
        if (params.bottomMargin <= 0) return;
        notificationMargin = params.bottomMargin;
        params.bottomMargin = 0;
        // Layout once for the opening instead of scheduling another pass from pre-draw.
        stack.requestLayout();
    }

    private void restoreNotificationMargin() {
        int original = notificationMargin;
        notificationMargin = -1;
        if (original < 0 || !(stack.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) stack.getLayoutParams();
        if (params.bottomMargin == 0) {
            params.bottomMargin = original;
            stack.requestLayout();
        }
    }

    private void placeNotifications(float top, float closeOffset) {
        View first = (View) callMethod(stack, "getFirstChildWithBackground");
        boolean hasRows = first != null && first.getVisibility() != View.GONE;
        float anchor;
        if (hasRows) {
            int scroll = getIntField(stack, "mOwnScrollY");
            updateNotificationAnchor(first.getY() + Math.max(0, scroll));
            anchor = notificationAnchor;
        } else {
            notificationViewportEnd = 0;
            resetNotificationAnchor();
            View empty = (View) getObjectField(stack, "mEmptyShadeView");
            if (empty == null || empty.getParent() != stack || empty.getVisibility() != View.VISIBLE) return;
            // Anchor the native empty message below the controls (and media, if present).
            anchor = empty.getY();
        }
        float translation = stack.getTranslationY();
        if (translation != lastStackY) nativeStackY = translation;
        float origin = y(stack) - translation;
        // Keep the first row's rounded top intact at rest. Positive scroll moves
        // the list within the same viewport and never changes the card above it.
        lastStackY = top - origin - anchor;
        stack.setTranslationY(lastStackY);
        WindowInsets insets = root.getRootWindowInsets();
        int navBottom = insets == null ? 0 :
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        int end = Math.round(y(root) + root.getHeight() - navBottom + closeOffset - y(stack));
        float contentTop = isBodyClosing() ? Math.max(y(root) + dp(root, 32), top) : top;
        int start = Math.max(0, Math.round(contentTop - y(stack)));
        int clipEnd = Math.max(start, Math.min(stack.getHeight(), end));
        if (hasRows) notificationViewportEnd = clipEnd;
        viewport.set(0, start, stack.getWidth(), clipEnd);
        if (!stack.getClipBounds(oldClip) || !viewport.equals(oldClip)) stack.setClipBounds(viewport);
    }

    boolean isFullNotificationList(View scroller) {
        return open && scroller == stack && expansion >= .995f && !isEditing();
    }

    boolean isFullEdgeClosing(View scroller) {
        return scroller == stack && (draggingShadeFromEdge || shadeCloseStart > 0f && closingExpansion > .99f);
    }

    private boolean isBodyClosing() {
        return shadeCloseStart > 0f || edgeDragOffset < 0f;
    }

    boolean dispatchCompactBrightnessTouch(View window, MotionEvent event) {
        if (window != root) return false;
        int action = event.getActionMasked();
        boolean available = open && applied && isCompact() && !isBodyClosing() && !isEditing()
                && slider.isShown();
        if (action == MotionEvent.ACTION_DOWN) {
            dispatchingBrightnessTouch = false;
            if (!available) return false;
            slider.getLocationOnScreen(touchLocation);
            float x = event.getRawX() - touchLocation[0];
            float y = event.getRawY() - touchLocation[1];
            if (x < 0 || x >= slider.getWidth() || y < 0 || y >= slider.getHeight()) return false;
            // The translated slider can sit outside its parent's native touch area.
            dispatchingBrightnessTouch = dispatchToView(slider, event, action);
            return dispatchingBrightnessTouch;
        }
        if (!dispatchingBrightnessTouch) return false;
        dispatchToView(slider, event, available ? action : MotionEvent.ACTION_CANCEL);
        if (!available || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dispatchingBrightnessTouch = false;
        }
        return true;
    }

    boolean dispatchFullNotificationTouch(View window, MotionEvent event, Runnable closePanel) {
        if (window != root) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            boolean fromBottomEdge = isAtBottomOfFullShade(event.getY());
            boolean withinList = isWithinFullNotificationList(event.getX(), event.getY());
            dispatchingNotificationTouch = fromBottomEdge || withinList;
            draggingNotifications = false;
            draggingShadeFromEdge = false;
            if (edgeDragReturn != null) {
                edgeDragReturn.cancel();
                edgeDragReturn = null;
                edgeDragOffset = 0f;
            }
            if (!dispatchingNotificationTouch) return false;
            touchDownX = event.getRawX();
            touchDownY = event.getRawY();
            touchDownScroll = Math.max(0, getIntField(stack, "mOwnScrollY"));
            int scrollLimit = (Integer) callMethod(stack, "getScrollRange");
            upwardSwipeCanClose = fromBottomEdge || withinList && scrollLimit - touchDownScroll <= touchSlop;
        }
        if (!dispatchingNotificationTouch) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = event.getRawX() - touchDownX;
            float dy = touchDownY - event.getRawY();
            if (!draggingNotifications && Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx)) {
                dispatchToView(stack, event, MotionEvent.ACTION_CANCEL);
                draggingNotifications = true;
                draggingShadeFromEdge = upwardSwipeCanClose && dy > 0;
            }
            if (draggingShadeFromEdge) {
                edgeDragOffset = -Math.max(0f, Math.min(panelHeight, dy));
                container.invalidate();
                return true;
            }
            if (draggingNotifications) {
                int limit = (Integer) callMethod(stack, "getScrollRange");
                int target = Math.max(0, Math.min(limit, touchDownScroll + Math.round(dy)));
                callMethod(stack, "setOwnScrollY", target);
                stack.invalidate();
                return true;
            }
        }
        if (!draggingNotifications) dispatchToView(stack, event, action);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean finishEdgeDrag = draggingShadeFromEdge;
            dispatchingNotificationTouch = false;
            draggingNotifications = false;
            draggingShadeFromEdge = false;
            if (finishEdgeDrag) {
                if (action == MotionEvent.ACTION_UP && -edgeDragOffset >= dp(root, 96)) {
                    shadeCloseStart = panelHeight;
                    closingExpansion = expansion;
                    closingInitialOffset = edgeDragOffset;
                    edgeDragOffset = 0f;
                    closePanel.run();
                } else {
                    animateEdgeDragReturn();
                }
            }
        }
        return true;
    }

    private boolean isAtBottomOfFullShade(float localY) {
        if (!isFullNotificationList(stack)) return false;
        WindowInsets insets = root.getRootWindowInsets();
        if (insets == null) return false;
        int navigationTop = root.getHeight()
                - insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        return localY >= navigationTop - dp(root, 28) && localY < navigationTop;
    }

    private void animateEdgeDragReturn() {
        edgeDragReturn = ValueAnimator.ofFloat(edgeDragOffset, 0f);
        edgeDragReturn.setDuration(170L);
        edgeDragReturn.setInterpolator(new DecelerateInterpolator());
        edgeDragReturn.addUpdateListener(animation -> {
            edgeDragOffset = (Float) animation.getAnimatedValue();
            if (edgeDragOffset == 0f) resetShadeClose();
            container.invalidate();
        });
        edgeDragReturn.start();
    }

    private boolean dispatchToView(View view, MotionEvent event, int action) {
        view.getLocationOnScreen(touchLocation);
        MotionEvent local = MotionEvent.obtain(event);
        local.offsetLocation(event.getRawX() - touchLocation[0] - event.getX(),
                event.getRawY() - touchLocation[1] - event.getY());
        if (action != event.getActionMasked()) local.setAction(action);
        try {
            return view.dispatchTouchEvent(local);
        } finally {
            local.recycle();
        }
    }

    private boolean isWithinFullNotificationList(float x, float y) {
        if (!isFullNotificationList(stack) || notificationViewportEnd <= 0) return false;
        float stackTop = y(stack) - y(root);
        return x >= dp(root, 16) && x <= root.getWidth() - dp(root, 16)
                && y >= stackTop + viewport.top && y < stackTop + notificationViewportEnd;
    }

    int scrollRangeToNotificationFooter(View scroller, int nativeRange) {
        if (!open || isEditing() || scroller != stack || notificationViewportEnd <= 0) return nativeRange;
        View manage = find(stack, "manage_text");
        if (manage == null || manage.getVisibility() != View.VISIBLE || manage.getHeight() == 0) return nativeRange;
        int scroll = Math.max(0, getIntField(stack, "mOwnScrollY"));
        float footerBottom = y(manage) + manage.getHeight() - y(stack);
        int range = (int) Math.ceil(scroll + footerBottom + dp(stack, 6) - notificationViewportEnd);
        return Math.max(nativeRange, range);
    }

    private void updateNotificationAnchor(float target) {
        Object swipe = getObjectField(stack, "mSwipeHelper");
        Map<?, ?> dismissals = (Map<?, ?>) getObjectField(swipe, "mDismissPendingMap");
        boolean swiping = (Boolean) callMethod(swipe, "isSwiping") || !dismissals.isEmpty();
        if (Float.isNaN(notificationAnchor)) notificationAnchor = target;

        if (swiping) {
            if (notificationAnchorRecovery != null) notificationAnchorRecovery.cancel();
            notificationAnchorRecovery = null;
            holdingNotificationAnchor = true;
            return;
        }

        if (holdingNotificationAnchor) {
            Object animator = getObjectField(stack, "mStateAnimator");
            if ((Boolean) callMethod(animator, "isRunning")) return;
            holdingNotificationAnchor = false;
            if (Math.abs(notificationAnchor - target) > 1f) {
                notificationAnchorRecovery = ValueAnimator.ofFloat(notificationAnchor, target);
                notificationAnchorRecovery.setDuration(140L);
                notificationAnchorRecovery.setInterpolator(new DecelerateInterpolator());
                notificationAnchorRecovery.addUpdateListener(animation -> {
                    notificationAnchor = (Float) animation.getAnimatedValue();
                    stack.invalidate();
                });
                notificationAnchorRecovery.start();
                return;
            }
        }
        if (notificationAnchorRecovery != null && notificationAnchorRecovery.isRunning()) return;
        notificationAnchorRecovery = null;
        notificationAnchor = target;
    }

    private void resetNotificationAnchor() {
        if (notificationAnchorRecovery != null) notificationAnchorRecovery.cancel();
        notificationAnchorRecovery = null;
        notificationAnchor = Float.NaN;
        holdingNotificationAnchor = false;
    }

    private View displayedMedia() {
        ViewGroup content = mediaContent.get();
        return content != null && content.getChildCount() != 0 ? mediaFrame.get() : null;
    }

    int clippingBottom() {
        float edge = surfaceBounds.bottom;
        View frame = displayedMedia();
        if (frame != null && frame.isShown() && frame.getHeight() > 0 && frame.getAlpha() > 0) {
            edge = Math.max(edge, y(frame) + frame.getHeight() - y(container));
        }
        return Math.round(edge + dp(container, 4));
    }

    void drawSurface(Canvas canvas) {
        if (!open || !applied || isEditing() || surfaceBounds.isEmpty()) return;
        float radius = dp(container, RADIUS);
        int save = canvas.save();
        if (isBodyClosing()) {
            canvas.clipRect(0f, y(root) + dp(root, 32) - y(container),
                    container.getWidth(), container.getHeight());
        }
        canvas.drawRoundRect(surfaceBounds, radius, radius, surface);
        canvas.restoreToCount(save);
    }

    private void clipToStatusBar(View view, float boundary) {
        if (!shadeClipBeforeClose.containsKey(view)) {
            shadeClipBeforeClose.put(view, view.getClipBounds());
        }
        Rect original = shadeClipBeforeClose.get(view);
        int top = Math.max(0, Math.min(view.getHeight(), (int) Math.ceil(boundary - y(view))));
        viewport.set(0, top, view.getWidth(), view.getHeight());
        if (original != null && !viewport.intersect(original)) viewport.setEmpty();
        if (!view.getClipBounds(oldClip) || !viewport.equals(oldClip)) view.setClipBounds(viewport);
    }

    private float y(View view) {
        windowTransform.reset();
        view.transformMatrixToGlobal(windowTransform);
        position[0] = 0;
        position[1] = 0;
        windowTransform.mapPoints(position);
        return position[1];
    }

    private void restoreMedia() {
        View frame = mediaFrame.get();
        if (frame != null && moveMediaY != 0 && frame.getTranslationY() == lastMediaY) {
            frame.setTranslationY(lastMediaY - moveMediaY);
        }
        moveMediaY = 0;
    }

    private static float closingOpacity(float progress) {
        float fraction = Math.max(0f, Math.min(1f, progress));
        return 1f - fraction * fraction * (3f - 2f * fraction);
    }

    private void setClosingBackdropAlpha(float fraction) {
        if (!backdropFading) {
            for (int i = 0; i < shadeScrims.length; i++) {
                View scrim = shadeScrims[i];
                shadeScrimAlphas[i] = scrim == null ? 1f : scrim.getAlpha();
            }
            backdropFading = true;
        }
        backdrop.setAlpha(Math.round(255f * fraction));
        for (int i = 0; i < shadeScrims.length; i++) {
            View scrim = shadeScrims[i];
            if (scrim != null) scrim.setAlpha(shadeScrimAlphas[i] * fraction);
        }
    }

    private void restoreBackdropAlpha() {
        if (backdropFading) {
            backdrop.setAlpha(255);
            for (int i = 0; i < shadeScrims.length; i++) {
                View scrim = shadeScrims[i];
                if (scrim != null) scrim.setAlpha(shadeScrimAlphas[i]);
            }
            backdropFading = false;
        }
        if (holdBackdropThroughClose) {
            if (stack.getAlpha() == 0f) stack.setAlpha(1f);
            if (root.getBackground() == backdrop) root.setBackground(originalBackdrop);
            originalBackdrop = null;
            holdBackdropThroughClose = false;
        }
    }

    private void restore() {
        if (!applied) return;
        applied = false;
        resetShadeClose();
        notificationViewportEnd = 0;
        dispatchingNotificationTouch = false;
        draggingNotifications = false;
        draggingShadeFromEdge = false;
        resetNotificationAnchor();
        if (!holdBackdropThroughClose) {
            restoreBackdropAlpha();
            if (root.getBackground() == backdrop) root.setBackground(originalBackdrop);
            originalBackdrop = null;
        }
        restoreMedia();
        if (stack.getTranslationY() == lastStackY) stack.setTranslationY(nativeStackY);
        stack.setClipBounds(null);
        float stackAlpha = holdBackdropThroughClose ? 0f : 1f;
        if (stack.getAlpha() != stackAlpha) stack.setAlpha(stackAlpha);
        date.setVisibility(View.INVISIBLE);
        if (nativeDate != null) nativeDate.setAlpha(1f);
        if (duplicateClock != null) duplicateClock.setAlpha(1f);
        if (statusIcons != null) statusIcons.setTranslationY(0);
        if (footerActions != null) {
            footerActions.setVisibility(View.INVISIBLE);
            footerActions.setTranslationY(0);
            footerActions.setScaleX(1f);
            footerActions.setScaleY(1f);
        }
        compactRow.setTranslationY(0);
        compactRow.setAlpha(1);
        compactRow.setVisibility(View.VISIBLE);
        slider.setTranslationY(0);
        pager.setTranslationY(0);
        pager.setVisibility(View.VISIBLE);
        pager.setAlpha(1);
        pager.setClipBounds(null);
        surfaceBounds.setEmpty();
    }

    boolean isEditorContent(View detail) {
        return editorContent != null && (detail == editorContent || detail == editor);
    }

    Animator createEditorTransition(View detail, boolean opening, Animator.AnimatorListener callback) {
        int offset = dp(container, 8);
        if (opening) {
            detail.setVisibility(View.VISIBLE);
            editorContent.setAlpha(0f);
            editorContent.setTranslationY(offset);
        }
        ObjectAnimator transition = ObjectAnimator.ofPropertyValuesHolder(editorContent,
                PropertyValuesHolder.ofFloat(View.ALPHA, opening ? 1f : 0f),
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, opening ? 0f : offset));
        transition.setDuration(190L);
        transition.setInterpolator(opening ? new DecelerateInterpolator() : new AccelerateInterpolator());
        if (callback != null) transition.addListener(callback);
        return transition;
    }

    void startEditorClosing(Animator transition) {
        closingEditor = transition;
        transition.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator ended) {
                if (closingEditor != ended) return;
                closingEditor = null;
                container.invalidate();
            }
        });
        transition.start();
    }

    void cancelPendingEditorOpening() {
        if (pendingEditorOpening == null) return;
        pendingEditorOpening = null;
        editorContent.removeCallbacks(editorOpeningTimeout);
    }

    void startWhenEditorTilesReady(Animator transition) {
        pendingEditorOpening = transition;
        editorContent.removeCallbacks(editorOpeningTimeout);
        // An empty or unavailable tile list must not leave the editor transparent.
        editorContent.postDelayed(editorOpeningTimeout, 400);
    }

    private boolean hasLaidOutTile(View view) {
        if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) return false;
        if (view.getClass().getName().endsWith(".CustomizeTileView")) {
            return view.getWidth() > 0 && view.getHeight() > 0;
        }
        ViewGroup children = (ViewGroup) view;
        for (int i = 0; i < children.getChildCount(); i++) {
            if (hasLaidOutTile(children.getChildAt(i))) return true;
        }
        return false;
    }

    private void startPendingEditorOpening() {
        Animator transition = pendingEditorOpening;
        pendingEditorOpening = null;
        editorContent.removeCallbacks(editorOpeningTimeout);
        if (transition != null && open && isEditing()) transition.start();
    }

    private void prepareEditor() {
        if (visibilityBeforeEditor >= 0) return;
        // Keep the laid-out shade ready below the editor for the reverse transition.
        visibilityBeforeEditor = stack.getVisibility();
        stack.setVisibility(View.INVISIBLE);
        date.setVisibility(View.INVISIBLE);
        if (footerActions != null) footerActions.setVisibility(View.INVISIBLE);
        callMethod(container, "setFancyClipping", 0, 0, 0, false);
        styleEditor();
    }

    private void styleEditor() {
        editor.setBackgroundColor(BACKGROUND);
        if (editorContent != null) editorContent.setBackgroundColor(BACKGROUND);
        styleEditorChrome(editor);
    }

    private void styleEditorChrome(View view) {
        if (view instanceof Toolbar) {
            Toolbar bar = (Toolbar) view;
            bar.setBackgroundColor(BACKGROUND);
            bar.setTitleTextColor(TEXT);
            if (bar.getNavigationIcon() != null) bar.getNavigationIcon().mutate().setTint(TEXT);
            if (bar.getOverflowIcon() != null) bar.getOverflowIcon().mutate().setTint(TEXT);
        } else if (view instanceof TextView) {
            ((TextView) view).setTextColor(MUTED);
        }
        if (view instanceof ViewGroup && !view.getClass().getName().contains("RecyclerView")) {
            ViewGroup children = (ViewGroup) view;
            for (int i = 0; i < children.getChildCount(); i++) styleEditorChrome(children.getChildAt(i));
        }
    }

    boolean isEditing() {
        return closingEditor != null || editor != null && editor.isShown();
    }

    private void endEditing() {
        if (visibilityBeforeEditor < 0 && pendingEditorOpening == null) return;
        cancelPendingEditorOpening();
        if (editorContent != null) {
            editorContent.animate().cancel();
            editorContent.setAlpha(1f);
            editorContent.setTranslationY(0);
        }
        if (visibilityBeforeEditor >= 0) {
            stack.setVisibility(visibilityBeforeEditor);
            visibilityBeforeEditor = -1;
        }
    }

    @Override public void onViewAttachedToWindow(View view) { }

    @Override public void onViewDetachedFromWindow(View view) {
        restoreNotificationMargin();
        root.removeCallbacks(restoreClosingBackdrop);
        restoreBackdropAlpha();
        endEditing();
        restore();
        ViewTreeObserver tree = root.getViewTreeObserver();
        if (tree.isAlive()) tree.removeOnPreDrawListener(this);
        container.removeOnAttachStateChangeListener(this);
    }
}
