package dev.hificontrol.n6launcher;

import java.util.ArrayDeque;

/** UI-independent owner of destinations and return points; no Activity or View references. */
final class NavigationState {
    static final int HOME = 0, COLLECTION = 1, APPS = 3, QUICK = 4, LIBRARY = 5, AUDIO = 6, PEQ = 7, WIFI = 8, BLUETOOTH = 9, QUEUE = 10, APP_SETTINGS = 11, EXTERNAL_PLAYERS = 14;
    static final int DISPLAY = 15, STORAGE = 16, BATTERY = 17, PHONE_CONTROL = 18, WHEEL_LIGHT = 19, USB_STORAGE = 20;
    record ReturnPoint(int page, int scroll) { }
    private int page = COLLECTION;
    private ReturnPoint playerReturn = new ReturnPoint(COLLECTION, 0);
    private int menuDestination = -1;
    private final ArrayDeque<Integer> settingsParents = new ArrayDeque<>();

    int page() { return page; }
    void show(int target) { page = target; }
    void rememberPlayerReturn(int scroll) {
        if (page != HOME && page != QUEUE) playerReturn = new ReturnPoint(page, scroll);
    }
    ReturnPoint playerReturn() { return playerReturn; }
    void beginMenu(int target) { settingsParents.clear(); menuDestination = target; }
    boolean isMenuDestination() { return page == menuDestination; }
    void clearMenuDestination() { menuDestination = -1; }
    void pushSettingsParent() { settingsParents.push(page); }
    boolean hasSettingsParent() { return !settingsParents.isEmpty(); }
    int popSettingsParent() { return settingsParents.pop(); }
    void resetTransient() { settingsParents.clear(); menuDestination = -1; }
    static int entryPage(String target, boolean applications, boolean player) {
        if ("wifi".equals(target)) return WIFI;
        if ("bluetooth".equals(target)) return BLUETOOTH;
        if ("peq".equals(target)) return PEQ;
        return applications ? APPS : player ? HOME : COLLECTION;
    }
}
