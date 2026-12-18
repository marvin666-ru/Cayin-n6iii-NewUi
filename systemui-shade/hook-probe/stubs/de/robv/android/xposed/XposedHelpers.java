package de.robv.android.xposed;

public final class XposedHelpers {
    public static XC_MethodHook.Unhook findAndHookConstructor(String name, ClassLoader loader, Object... args) {
        return null;
    }
    public static XC_MethodHook.Unhook findAndHookMethod(
            String name, ClassLoader loader, String method, Object... args) { return null; }
    public static Object getObjectField(Object object, String field) { return null; }
    public static int getIntField(Object object, String field) { return 0; }
    public static void setIntField(Object object, String field, int value) {}
    public static Object callMethod(Object object, String method, Object... args) { return null; }
    public static void setObjectField(Object object, String field, Object value) {}
}
