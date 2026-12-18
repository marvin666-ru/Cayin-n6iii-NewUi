package dev.hificontrol.n6launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.util.Log;

/** Prepare the music screen while the display is off, including when playback is paused. */
final class MusicLockWake extends BroadcastReceiver {
    private static final String START_FROM_BACKGROUND = "android.permission.START_ACTIVITIES_FROM_BACKGROUND";
    private static boolean registered;
    private static boolean armed;

    static boolean isArmed() { return armed; }
    static void disarm() { armed = false; }

    static void register(Context context) {
        if (registered) return;
        Context app = context.getApplicationContext();
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_SCREEN_ON);
        app.registerReceiver(new MusicLockWake(), events);
        registered = true;
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!MusicLockActivity.enabled(context)) {
            disarm();
            return;
        }
        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
            // Arm the custom screen even when Android's keyguard is disabled.
            armed = true;
        } else if (!Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
            return;
        }
        if (!armed || !MusicLockActivity.canShow(context)) return;
        if (context.checkSelfPermission(START_FROM_BACKGROUND) != PackageManager.PERMISSION_GRANTED) {
            Log.w("HiFiMusicLock", "Missing permission to launch the lock screen from the background");
            return;
        }

        // Retry on wake if the screen-off launch did not become visible; singleTop reuses the foreground instance.
        Intent lockScreen = new Intent(context, MusicLockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try { context.startActivity(lockScreen); }
        catch (SecurityException e) { Log.w("HiFiMusicLock", "Lock screen launch denied", e); }
    }
}
