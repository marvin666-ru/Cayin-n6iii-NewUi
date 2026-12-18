package dev.hificontrol.n6launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.NotificationListenerService.RankingMap;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

/** Notification previews which delegate opening to the lock screen. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class LockNotificationsView extends ScrollView {
    record OpenTarget(String key, long postTime, String packageName, PendingIntent intent, boolean autoCancel) { }
    private record Row(OpenTarget target, boolean clearable, String app, String title, String detail) { }
    private record Card(Row row, View view) { }
    private record ScrollAnchor(String key, int viewportOffset) { }

    private final Palette palette;
    private final LinearLayout cards;
    private final Consumer<OpenTarget> onOpen;
    private final HashMap<String, Card> rendered = new HashMap<>();
    private List<Row> visible = List.of();
    private ScrollAnchor scrollAnchor;
    private boolean horizontalGesture;

    LockNotificationsView(Context context, Palette palette,
                          Consumer<OpenTarget> onOpen) {
        super(context);
        this.palette = palette;
        this.onOpen = onOpen;
        setClipToPadding(false);
        setPadding(0, dp(8), 0, dp(6));
        cards = new LinearLayout(context);
        cards.setOrientation(LinearLayout.VERTICAL);
        addView(cards, new LayoutParams(-1, -2));
    }

    boolean isHorizontalGesture() { return horizontalGesture; }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) horizontalGesture = false;
        return super.dispatchTouchEvent(event);
    }

    void refresh() {
        List<Row> next = readRows();
        if (visible.equals(next)) return;
        HashSet<String> nextKeys = new HashSet<>();
        for (Row row : next) nextKeys.add(row.target().key());
        if (scrollAnchor == null || !nextKeys.contains(scrollAnchor.key())) {
            scrollAnchor = findScrollAnchor(nextKeys);
        }
        rendered.entrySet().removeIf(entry -> {
            if (nextKeys.contains(entry.getKey())) return false;
            cards.removeView(entry.getValue().view());
            return true;
        });

        for (int i = 0; i < next.size(); i++) {
            Row row = next.get(i);
            String key = row.target().key();
            Card card = rendered.get(key);
            if (card == null || !card.row().equals(row)) {
                if (card != null) cards.removeView(card.view());
                card = new Card(row, createCard(row));
                rendered.put(key, card);
                cards.addView(card.view(), i);
            } else if (cards.getChildAt(i) != card.view()) {
                cards.removeView(card.view());
                cards.addView(card.view(), i);
            }
        }
        visible = next;
    }

    private ScrollAnchor findScrollAnchor(HashSet<String> nextKeys) {
        if (getScrollY() == 0) return null;
        for (Row row : visible) {
            String key = row.target().key();
            View card = rendered.get(key).view();
            if (cards.getTop() + card.getBottom() > getScrollY() && nextKeys.contains(key)) {
                return new ScrollAnchor(key, cards.getTop() + card.getTop() - getScrollY());
            }
        }
        return null;
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (scrollAnchor == null) return;
        Card anchor = rendered.get(scrollAnchor.key());
        if (anchor != null) {
            scrollTo(0, cards.getTop() + anchor.view().getTop() - scrollAnchor.viewportOffset());
        }
        scrollAnchor = null;
    }

    private List<Row> readRows() {
        Context context = getContext();
        ExternalMediaListener listener = ExternalMediaListener.connected();
        if (listener == null || Settings.Secure.getInt(context.getContentResolver(),
                "lock_screen_show_notifications", 1) == 0) return List.of();

        StatusBarNotification[] active;
        RankingMap rankings;
        try {
            active = listener.getActiveNotifications();
            rankings = listener.getCurrentRanking();
        } catch (RuntimeException unavailable) {
            return List.of();
        }
        if (active == null || rankings == null) return List.of();
        ArrayList<Row> rows = new ArrayList<>();
        Ranking ranking = new Ranking();
        for (StatusBarNotification item : active) {
            boolean systemWide = item.getUid() == Process.SYSTEM_UID && item.getKey().startsWith("-1|");
            if (!Process.myUserHandle().equals(item.getUser()) && !systemWide) continue;
            Notification notification = item.getNotification();
            if ((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                    || Notification.CATEGORY_TRANSPORT.equals(notification.category)
                    || (notification.extras != null && notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
                    || notification.visibility == Notification.VISIBILITY_SECRET) continue;
            if (!rankings.getRanking(item.getKey(), ranking)
                    || ranking.getImportance() == NotificationManager.IMPORTANCE_NONE
                    || ranking.getLockscreenVisibilityOverride() == Notification.VISIBILITY_SECRET) continue;

            boolean requiresRedaction = notification.visibility != Notification.VISIBILITY_PUBLIC
                    || ranking.getLockscreenVisibilityOverride() == Notification.VISIBILITY_PRIVATE;
            Notification preview = requiresRedaction ? notification.publicVersion : notification;
            String title = preview == null ? "" : text(preview, Notification.EXTRA_TITLE);
            String detail = preview == null ? "" : text(preview, Notification.EXTRA_BIG_TEXT);
            if (detail.isEmpty() && preview != null) detail = text(preview, Notification.EXTRA_TEXT);
            String packageName = item.getPackageName();
            boolean autoCancel = item.isClearable() && (notification.flags & Notification.FLAG_AUTO_CANCEL) != 0;
            OpenTarget target = new OpenTarget(item.getKey(), item.getPostTime(), packageName,
                    notification.contentIntent, autoCancel);
            rows.add(new Row(target, item.isClearable(), appLabel(packageName), title, detail));
        }
        return rows;
    }

    private String appLabel(String name) {
        PackageManager manager = getContext().getPackageManager();
        try { return manager.getApplicationLabel(manager.getApplicationInfo(name, 0)).toString(); }
        catch (PackageManager.NameNotFoundException hidden) { return UiText.get(R.string.hifi_notification_1a3cc6); }
    }

    private static String text(Notification notification, String key) {
        if (notification.extras == null) return "";
        CharSequence value = notification.extras.getCharSequence(key);
        if (value == null) return "";
        return value.subSequence(0, Math.min(256, value.length())).toString().trim();
    }

    private View createCard(Row row) {
        LinearLayout card = new NotificationCard(row.target().key(), row.clearable());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(9), dp(13), dp(9));
        GradientDrawable background = new GradientDrawable();
        background.setColor(palette.panel);
        background.setCornerRadius(dp(12));
        card.setBackground(background);
        card.setClipToOutline(true);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(android.graphics.Color.WHITE);
        mask.setCornerRadius(dp(12));
        card.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((palette.accent & 0x00ffffff) | 0x22000000),
                null, mask));
        card.setFocusable(true);
        card.setOnClickListener(v -> onOpen.accept(row.target()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        card.setLayoutParams(params);
        if (row.title().isEmpty() && row.detail().isEmpty()) {
            addText(card, row.app(), 14, palette.text, 1);
        } else {
            addText(card, row.app(), 11, palette.muted, 1);
            if (!row.title().isEmpty()) addText(card, row.title(), 14, palette.text, 1);
            if (!row.detail().isEmpty()) addText(card, row.detail(), 12, palette.muted, 2);
        }
        return card;
    }

    private final class NotificationCard extends LinearLayout {
        private final String key;
        private final boolean clearable;
        private final int touchSlop;
        private float downX, downY;
        private boolean dragging, settling, ignoreGesture;

        NotificationCard(String key, boolean clearable) {
            super(LockNotificationsView.this.getContext());
            this.key = key;
            this.clearable = clearable;
            touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }

        // Native tap dispatch invokes the OnClickListener installed by notificationCard().
        @Override public boolean performClick() {
            return super.performClick();
        }

        // Only consumes swipes; normal taps pass to super.onTouchEvent(), which calls performClick().
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) ignoreGesture = settling;
            if (ignoreGesture || settling) return true;
            float dx = event.getRawX() - downX;
            float dy = event.getRawY() - downY;
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > 1.25f * Math.abs(dy)) {
                        dragging = true;
                        horizontalGesture = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        cancelPress(event);
                    }
                    if (dragging && !clearable) return true;
                    if (dragging) {
                        setTranslationX(dx);
                        setAlpha(1f - Math.min(.8f, Math.abs(dx) / getWidth()));
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        dragging = false;
                        if (!clearable) return true;
                        if (Math.abs(dx) >= getWidth() * .32f) dismiss(Math.signum(dx));
                        else slideBack();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    ignoreGesture = true;
                    if (dragging) {
                        dragging = false;
                        if (clearable) slideBack();
                    } else {
                        cancelPress(event);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        if (clearable) slideBack();
                        return true;
                    }
                    break;
                default:
                    break;
            }
            return super.onTouchEvent(event);
        }

        private void cancelPress(MotionEvent event) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (!clearable) return;
            info.setDismissable(true);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS);
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (clearable && action == AccessibilityNodeInfo.ACTION_DISMISS) {
                if (!settling) dismiss(1f);
                return true;
            }
            return super.performAccessibilityAction(action, arguments);
        }

        private void slideBack() {
            settling = true;
            animate().translationX(0f).alpha(1f).setDuration(150)
                    .withEndAction(() -> settling = false).start();
        }

        private void dismiss(float direction) {
            settling = true;
            animate().translationX(direction * getWidth()).alpha(0f).setDuration(150)
                    .withEndAction(this::dismissFromAndroid).start();
        }

        private void dismissFromAndroid() {
            ExternalMediaListener listener = ExternalMediaListener.connected();
            if (listener == null) {
                slideBack();
                return;
            }
            try {
                listener.cancelNotification(key);
            } catch (RuntimeException unavailable) {
                slideBack();
                return;
            }
            // Normally the listener removes the card from the list. Restore the row if dismissal was refused.
            postDelayed(() -> {
                refresh();
                if (isAttachedToWindow()) slideBack();
            }, 600);
        }
    }

    private void addText(LinearLayout card, String text, int size, int color, int lines) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setMaxLines(lines);
        label.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(label, new LinearLayout.LayoutParams(-1, -2));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
