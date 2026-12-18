package com.android.systemui.shared;

import android.annotation.SuppressLint;
import android.os.Build;

import app.lawnchair.compatlib.ActivityManagerCompat;
import app.lawnchair.compatlib.QuickstepCompatFactory;
import app.lawnchair.compatlib.twelve.QuickstepCompatFactoryVS;

public class QuickstepCompat {

    private static final QuickstepCompatFactory sFactory;
    private static final ActivityManagerCompat sActivityManagerCompat;

    @SuppressLint("AnnotateVersionCheck")
    public static final boolean ATLEAST_S = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;

    static {
        // Product minSdk is 31: only the Android 12 factory is part of this launcher.
        sFactory = new QuickstepCompatFactoryVS();
        sActivityManagerCompat = sFactory.getActivityManagerCompat();
    }

    public static QuickstepCompatFactory getFactory() {
        return sFactory;
    }

    public static ActivityManagerCompat getActivityManagerCompat() {
        return sActivityManagerCompat;
    }
}
