package dev.hificontrol.n6launcher;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;

/** Shares Android's notification listener between media-session access and the lock screen. */
public final class ExternalMediaListener extends NotificationListenerService {
    private static final ArrayList<Runnable> observers = new ArrayList<>();
    private static ExternalMediaListener connected;

    static ExternalMediaListener connected() { return connected; }

    static void dismissAfterOpen(LockNotificationsView.OpenTarget target) {
        if (!target.autoCancel() || connected == null) return;
        ExternalMediaListener listener = connected;
        try {
            StatusBarNotification[] current = listener.getActiveNotifications(new String[]{target.key()});
            if (current == null) return;
            for (StatusBarNotification item : current) {
                if (item.getPostTime() == target.postTime() && item.isClearable()
                        && (item.getNotification().flags & Notification.FLAG_AUTO_CANCEL) != 0) {
                    listener.cancelNotification(item.getKey());
                    return;
                }
            }
        } catch (RuntimeException unavailable) {
            // The listener may disconnect while the destination is opening.
        }
    }

    static void observe(Runnable observer) { observers.add(observer); }

    static void removeObserver(Runnable observer) { observers.remove(observer); }

    private static void dispatchChanged() {
        for (Runnable observer : new ArrayList<>(observers)) observer.run();
    }

    @Override public void onListenerConnected() {
        connected = this;
        dispatchChanged();
    }

    @Override public void onListenerDisconnected() {
        if (connected != this) return;
        connected = null;
        dispatchChanged();
    }

    @Override public void onDestroy() {
        onListenerDisconnected();
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification notification) { dispatchChanged(); }

    @Override public void onNotificationRemoved(StatusBarNotification notification) { dispatchChanged(); }

    @Override public void onNotificationRankingUpdate(RankingMap ranking) { dispatchChanged(); }
}
