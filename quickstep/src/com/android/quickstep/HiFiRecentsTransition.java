package com.android.quickstep;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import java.util.HashMap;
import java.util.Map;
import dev.hificontrol.n6launcher.MainActivity;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceControl;

import com.android.launcher3.LauncherAnimationRunner;
import com.android.launcher3.anim.Interpolators;
import com.android.quickstep.fallback.RecentsState;
import com.android.systemui.shared.system.ActivityCompat;
import com.android.systemui.shared.system.RemoteAnimationAdapterCompat;
import com.android.systemui.shared.system.RemoteAnimationDefinitionCompat;
import com.android.systemui.shared.system.RemoteAnimationTargetCompat;
import com.android.systemui.shared.system.WindowManagerWrapper;

/** Activity-owned window transitions between Hi-Fi overview and home, including the Home key. */
public final class HiFiRecentsTransition implements LauncherAnimationRunner.RemoteAnimationFactory {
    private static final int DURATION = 260;
    private final Activity activity;
    private AnimatorSet running;
    private int generation;

    public static void install(Application app) {
        if (!"dev.hificontrol.n6launcher".equals(app.getPackageName()) || app.checkSelfPermission(
                "android.permission.CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS")
                != PackageManager.PERMISSION_GRANTED) return;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private final Map<Activity, HiFiRecentsTransition> transitions = new HashMap<>();
            @Override public void onActivityCreated(Activity activity, Bundle state) {
                if (activity instanceof MainActivity) {
                    transitions.put(activity, new HiFiRecentsTransition(activity));
                }
            }
            @Override public void onActivityDestroyed(Activity activity) {
                HiFiRecentsTransition transition = transitions.remove(activity);
                if (transition != null) transition.close();
            }
            @Override public void onActivityStarted(Activity activity) { }
            @Override public void onActivityResumed(Activity activity) { }
            @Override public void onActivityPaused(Activity activity) { }
            @Override public void onActivityStopped(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
        });
    }

    private HiFiRecentsTransition(Activity activity) {
        this.activity = activity;
        LauncherAnimationRunner runner = new LauncherAnimationRunner(
                new Handler(Looper.getMainLooper()), this, true);
        RemoteAnimationAdapterCompat adapter = new RemoteAnimationAdapterCompat(runner, DURATION, 0);
        RemoteAnimationDefinitionCompat definition = new RemoteAnimationDefinitionCompat();
        // Register on HOME and filter on RECENTS: other apps keep their own transitions.
        for (int transition : new int[] {WindowManagerWrapper.TRANSIT_TASK_TO_FRONT,
                WindowManagerWrapper.TRANSIT_TASK_TO_BACK, WindowManagerWrapper.TRANSIT_TASK_OPEN,
                WindowManagerWrapper.TRANSIT_TASK_CLOSE, WindowManagerWrapper.TRANSIT_ACTIVITY_CLOSE,
                WindowManagerWrapper.TRANSIT_WALLPAPER_OPEN}) {
            definition.addRemoteAnimation(transition,
                    RemoteAnimationTargetCompat.ACTIVITY_TYPE_RECENTS, adapter);
        }
        new ActivityCompat(activity).registerRemoteAnimations(definition);
    }

    @Override public void onCreateAnimation(int transit, RemoteAnimationTargetCompat[] apps,
            RemoteAnimationTargetCompat[] wallpapers, RemoteAnimationTargetCompat[] nonApps,
            LauncherAnimationRunner.AnimationResult result) {
        onAnimationCancelled();
        RemoteAnimationTargetCompat overview = null;
        for (RemoteAnimationTargetCompat app : apps) {
            if (app.activityType == RemoteAnimationTargetCompat.ACTIVITY_TYPE_RECENTS) {
                overview = app;
                break;
            }
        }
        if (overview == null) {
            result.setAnimation(null, activity);
            return;
        }
        final RemoteAnimationTargetCompat target = overview;
        final boolean opening = target.mode == RemoteAnimationTargetCompat.MODE_OPENING;
        final int token = ++generation;
        final int height = Math.max(1, target.screenSpaceBounds.height());
        SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
        // Keep overview above home while it slides; status/navigation bars are separate targets.
        transaction.setLayer(target.leash.getSurfaceControl(), 1000000);
        for (RemoteAnimationTargetCompat app : apps) {
            if (app.leash.getSurfaceControl().isValid()) {
                transaction.show(app.leash.getSurfaceControl()).setAlpha(app.leash.getSurfaceControl(), 1);
            }
        }
        transaction.setPosition(target.leash.getSurfaceControl(), target.position.x,
                target.position.y + (opening ? height : 0)).apply();
        ValueAnimator position = ValueAnimator.ofFloat(0, 1);
        position.setDuration(DURATION);
        position.setInterpolator(Interpolators.FAST_OUT_SLOW_IN);
        position.addUpdateListener(value -> {
            if (!target.leash.getSurfaceControl().isValid()) return;
            float progress = (Float) value.getAnimatedValue();
            transaction.setPosition(target.leash.getSurfaceControl(), target.position.x,
                    target.position.y + height * (opening ? 1 - progress : progress)).apply();
        });
        AnimatorSet animation = new AnimatorSet();
        animation.play(position);
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) { transaction.close(); }
        });
        running = animation;
        result.setAnimation(animation, activity, () -> {
            if (generation != token) return;
            running = null;
            RecentsActivity recents = RecentsActivity.ACTIVITY_TRACKER.getCreatedActivity();
            if (recents != null) {
                recents.getStateManager().goToState(opening ? RecentsState.DEFAULT : RecentsState.HOME, false);
            }
        }, false);
    }

    @Override public void onAnimationCancelled() {
        generation++;
        if (running != null) {
            running.cancel();
            running = null;
        }
    }

    void close() {
        onAnimationCancelled();
        new ActivityCompat(activity).unregisterRemoteAnimations();
    }
}
