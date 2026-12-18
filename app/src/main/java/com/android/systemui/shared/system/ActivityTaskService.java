package com.android.systemui.shared.system;

import android.app.IActivityTaskManager;
import android.os.ServiceManager;

/** Accesses the activity task binder on firmware without ActivityTaskManager.getService(). */
public final class ActivityTaskService {
    private ActivityTaskService() { }

    public static IActivityTaskManager getService() {
        return IActivityTaskManager.Stub.asInterface(ServiceManager.getService("activity_task"));
    }
}
