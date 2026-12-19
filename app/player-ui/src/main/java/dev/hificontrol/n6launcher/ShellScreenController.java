package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.service.media.MediaBrowserService;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Per-Activity collection, drawer and application screens. */
final class ShellScreenController {
    private final MainActivity host;
    ShellScreenController(MainActivity host) {
        this.host = host;
    }

    static final String MINI_PLAYER_SOURCE = "mini_player_source";

    LinearLayout collectionStage;

    View collectionCarousel;

    private static final String APP_ORDER = "app_order";

    private static final String PLAY_STORE_PIN = "play_store_pinned";

    private static final String PINNED_APP = "pinned_app";

    private static final String PLAY_STORE = "com.android.vending";

    boolean editingApps;

    PlaybackSourcesContent externalPlayerList;

    private List<ResolveInfo> externalLauncherApps = Collections.emptyList();

    private final Set<String> declaredPlayerPackages = new HashSet<>();

    private final LinkedHashMap<String, String> displayedExternalPlayers = new LinkedHashMap<>();

    String preferredMiniPlayer;

    String preferredMiniPlayerLabel;

    private String displayedMiniPlayer;

    FrameLayout menuOverlay;
    View collectionMenuButton;

    private String featuredAlbum, featuredArtist, featuredTrackUri;

    String followedTrackUri = "";

    java.util.function.IntConsumer collectionSelector;

    int collectionMode = 1;

    boolean collectionSliderDragging;

    void showMainMenu() {
        if (menuOverlay != null) return;
        if (collectionMenuButton != null) {
            collectionMenuButton.cancelPendingInputEvents();
            collectionMenuButton.setPressed(false);
            collectionMenuButton.jumpDrawablesToCurrentState();
            collectionMenuButton.setVisibility(View.INVISIBLE);
        }
        FrameLayout overlay = new FrameLayout(host);
        menuOverlay = overlay;
        host.shell.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        updateMenuTopInset();
        host.root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        View shade = new View(host);
        shade.setBackgroundColor(0x99000000);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shade.setOnClickListener(v -> closeMainMenu());
        overlay.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        SideMenuContent drawer = new SideMenuContent(host, host.palette,
                () -> openMenuPage(QUICK), this::closeMainMenu);
        int available = host.shell.getWidth() > 0 ? host.shell.getWidth() : host.getResources().getDisplayMetrics().widthPixels;
        int drawerWidth = Math.min(host.dp(320), Math.round(available * 0.78f));
        overlay.addView(drawer, new FrameLayout.LayoutParams(drawerWidth, -1, Gravity.START));

        LinearLayout music = drawer.section(UiText.get(R.string.hifi_music_a17b24));
        drawer.item(music, UiText.get(R.string.hifi_apps_39c4b4), "", LibraryIconView.APPS, false, () -> openMenuPage(APPS));
        drawer.item(music, UiText.get(R.string.hifi_output_75cd24), host.playbackScreen.selectedOutputName, LibraryIconView.OUTPUT, true,
                () -> { closeMainMenu(); host.playbackScreen.showOutputPicker(); });
        if (host.playbackScreen.selectedOutputRemote)
            drawer.item(music, UiText.get(R.string.hifi_output_volume_e3cb3d), host.playbackScreen.remoteOutputVolume < 0 ? "" : host.playbackScreen.remoteOutputVolume + " / 100",
                    LibraryIconView.VOLUME, false, () -> { closeMainMenu(); host.settingsScreen.showCompactVolume(); });
        drawer.item(music, UiText.get(R.string.hifi_scan_library_e78e7a), "", LibraryIconView.LIBRARY,
                false, host.libraryScreen::openLibraryScanDialog);

        LinearLayout sound = drawer.section(UiText.get(R.string.hifi_sound_and_connections_5dfc41));
        host.settingsScreen.drawerPeq = drawer.item(sound, UiText.get(R.string.hifi_equalizer_352978), host.settingsScreen.peqStatus(), LibraryIconView.EQUALIZER,
                false, () -> openMenuPage(PEQ));
        host.settingsScreen.drawerDac = drawer.item(sound, UiText.get(R.string.hifi_dac_mode_4c955c), host.settingsScreen.dacLabel(), LibraryIconView.DAC, false, host.settingsScreen::chooseDacMode);
        drawer.item(sound, UiText.get(R.string.hifi_phone_control_d29960), host.settingsScreen.phoneStatus(), LibraryIconView.PHONE,
                false, () -> openMenuPage(PHONE_CONTROL));
    }

    void updateMenuTopInset() {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) menuOverlay.getLayoutParams();
        int offset = Math.max(0, host.fullStatusInset - host.shell.getPaddingTop());
        if (params.topMargin == offset) return;
        params.topMargin = offset;
        menuOverlay.setLayoutParams(params);
    }

    void closeMainMenu() {
        if (menuOverlay == null) return;
        host.shell.removeView(menuOverlay);
        menuOverlay = null;
        if (collectionMenuButton != null) collectionMenuButton.setVisibility(View.VISIBLE);
        host.settingsScreen.drawerPeq = host.settingsScreen.drawerDac = null;
        host.root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private void openMenuPage(int target) {
        closeMainMenu();
        host.navigation.beginMenu(target);
        host.playbackScreen.audioOpenedFromPlayer = false;
        host.openPage(target);
        if (target == QUICK) {
            host.networkScreen.refreshNetworkSummary();
            host.settingsScreen.refreshUsbStorageStatus();
        }
    }

    void openSettingsPage(int target) {
        host.navigation.pushSettingsParent();
        host.openPage(target);
        if (target == USB_STORAGE) {
            host.settingsScreen.refreshUsbStorageStatus();
            host.settingsScreen.refreshUsbControlStatus();
        }
        if (target == WIFI && host.networkScreen.isWifiEnabled()) host.networkScreen.loadWifiNetworks(true);
        if (target == BLUETOOTH) {
            host.networkScreen.refreshBluetoothDevices();
            host.networkScreen.loadBluetoothMode();
        }
    }

    void showCollection() {
        CollectionChrome.Header header = CollectionChrome.header(host, host.palette,
                this::showMainMenu, () -> host.libraryScreen.openLibrary(0));
        collectionMenuButton = header.menuButton();
        host.root.addView(header.view(), 0, new LinearLayout.LayoutParams(-1, host.dp(MainActivity.HEADER_ROW_HEIGHT_DP)));
        LinearLayout tabs = CollectionChrome.tabs(host, host.palette, collectionMode, mode -> {
            collectionMode = mode;
            host.prefs.edit().putInt("collection_mode", mode).apply();
            host.render();
        });
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, host.dp(44));
        tabsParams.setMargins(-host.dp(5), 0, -host.dp(5), host.dp(8));
        host.content.addView(tabs, tabsParams);
        if (host.libraryScreen.libraryIndex.songs.isEmpty()) {
            host.addText(host.content, host.libraryScreen.libraryLoading ? UiText.get(R.string.hifi_loading_music_fb4dc8) : UiText.get(R.string.hifi_your_collection_is_empty_0b50f5),
                    16, host.palette.muted, false, 24, 8);
            if (!host.libraryScreen.libraryLoading) host.action(host.content, UiText.get(R.string.hifi_add_music_304859), () -> host.libraryScreen.openLibrary(LibraryScreenController.LIBRARY_FOLDERS), true, -1, 0);
        } else {
            showCollectionCarousel();
        }
    }

    void followTrackAlbum() {
        if (host.playbackScreen.trackUri.isEmpty() || host.playbackScreen.trackUri.equals(followedTrackUri)) return;
        LibraryStore.Song song = host.libraryScreen.libraryIndex.trackByUri.get(host.playbackScreen.trackUri);
        String album = song != null ? LibraryIndex.albumKey(song) : host.playbackScreen.trackAlbum + "\u001f" + host.playbackScreen.trackArtist;
        if (!host.libraryScreen.libraryIndex.albums.containsKey(album)) return;

        followedTrackUri = host.playbackScreen.trackUri;
        if (collectionSliderDragging) return;
        featuredAlbum = album;
        featuredArtist = song != null ? song.artist : host.playbackScreen.trackArtist;
        if (song != null) featuredTrackUri = host.playbackScreen.trackUri;
        if (collectionSelector != null) {
            collectionSelector.accept(currentCarouselIndex(collectionMode));
        }
    }

    private int currentCarouselIndex(int mode) {
        if (mode == 0) {
            LibraryStore.Song track = host.libraryScreen.libraryIndex.trackByUri.get(featuredTrackUri);
            return track == null ? -1 : host.libraryScreen.libraryIndex.titleSortedSongs.indexOf(track);
        }
        if (mode == 2) return host.libraryScreen.libraryIndex.artistKeys.indexOf(featuredArtist);
        return host.libraryScreen.libraryIndex.albumKeys.indexOf(featuredAlbum);
    }

    LibraryStore.Song carouselSong(int mode, int index) {
        if (mode == 0) return host.libraryScreen.libraryIndex.titleSortedSongs.get(index);
        if (mode == 2) {
            String artist = host.libraryScreen.libraryIndex.artistKeys.get(index);
            return host.libraryScreen.libraryIndex.artistCovers.get(artist).get(0);
        }
        return host.libraryScreen.libraryIndex.albums.get(host.libraryScreen.libraryIndex.albumKeys.get(index)).get(0);
    }

    private void showCollectionCarousel() {
        int mode = collectionMode;
        LinearLayout collectionRoot = host.root;
        CollectionCarouselContent carousel = new CollectionCarouselContent(host, host.content,
                host.libraryScreen.libraryIndex, mode, host.palette,
                null,
                host.palette.accent, host.uiHandler, new CollectionCarouselContent.Actions() {
                    @Override public void addCover(FrameLayout parent, int section, int index,
                                                   int size, int offset, float alpha,
                                                   CollectionCarouselContent.CoverQuality quality,
                                                   java.util.function.Consumer<Bitmap> ready) {
                        LibraryScreenController.CoverLoad load = quality == CollectionCarouselContent.CoverQuality.CACHED
                                ? LibraryScreenController.CoverLoad.CACHED : quality == CollectionCarouselContent.CoverQuality.PREVIEW
                                ? LibraryScreenController.CoverLoad.PREVIEW : LibraryScreenController.CoverLoad.FULL;
                        addCarouselCover(parent, section, index, size, offset, alpha, load, ready);
                    }
                    @Override public void selected(int index) {
                        LibraryStore.Song song = carouselSong(mode, index);
                        if (mode == 0) featuredTrackUri = song.uri.toString();
                        else if (mode == 2) featuredArtist = host.libraryScreen.libraryIndex.artistKeys.get(index);
                        else featuredAlbum = host.libraryScreen.libraryIndex.albumKeys.get(index);
                    }
                    @Override public void open(int index) {
                        if (mode == 0) {
                            host.playbackScreen.playSongs(host.libraryScreen.libraryIndex.titleSortedSongs, index, 0);
                        } else {
                            host.libraryScreen.selectedGroup = mode == 2 ? featuredArtist : featuredAlbum;
                            host.libraryScreen.expandedArtistAlbums.clear();
                            host.libraryScreen.libraryMode = mode;
                            host.libraryScreen.libraryShown = 30;
                            host.libraryScreen.groupOpenedFromCollection = true;
                            host.openPage(LIBRARY);
                        }
                    }
                    @Override public void applyColors(Bitmap bitmap) { host.applyArtworkColors(bitmap); }
                    @Override public int accent() { return host.palette.accent; }
                    @Override public void scheduleArtwork() { host.scheduleVisibleArtwork(); }
                    @Override public void prepareCovers(int section, int index, int direction) {
                        host.prepareCollectionArtwork(section, index, direction);
                    }
                    @Override public boolean coverReady(int section, int index) {
                        return host.collectionArtworkReady(section, index);
                    }
                    @Override public boolean isActive() {
                        return host.navigation.page() == COLLECTION && host.root == collectionRoot;
                    }
                    @Override public boolean isForeground() { return host.activityVisible; }
                    @Override public void dragging(boolean value) { collectionSliderDragging = value; }
                });
        host.collectionArtworkReady = carousel::artworkReady;
        collectionStage = carousel.stage;
        collectionCarousel = carousel.carousel;
        collectionSelector = carousel::select;
        carousel.select(Math.max(0, currentCarouselIndex(mode)));
    }

    private void addCarouselCover(FrameLayout carousel, int mode, int index, int size, int offset, float alpha,
                                  LibraryScreenController.CoverLoad load, java.util.function.Consumer<Bitmap> artworkReady) {
        LibraryStore.Song song = carouselSong(mode, index);
        FrameLayout cover = mode == 2
                ? host.libraryScreen.artistCollage(host.libraryScreen.libraryIndex.artistCovers.get(host.libraryScreen.libraryIndex.artistKeys.get(index)), size, load, artworkReady)
                : host.libraryScreen.albumCover(LibraryIndex.albumKey(song), song, load, artworkReady);
        cover.setTranslationX(offset);
        cover.setAlpha(alpha);
        if (alpha == 1f) {
            cover.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            cover.setElevation(host.dp(5));
        }
        carousel.addView(cover, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
    }

    void showApps() {
        AppsHeaderContent header = new AppsHeaderContent(host, host.palette, editingApps,
                host::onBackPressed, () -> {
                    if (editingApps) {
                        editingApps = false;
                        host.renderPreservingScroll();
                    } else showAppsOptions();
                });
        host.root.addView(header, 0, new LinearLayout.LayoutParams(-1, host.dp(MainActivity.HEADER_ROW_HEIGHT_DP)));
        PackageManager pm = host.getPackageManager();
        ArrayList<ResolveInfo> apps = new ArrayList<>();
        ResolveInfo pinned = null;
        List<String> order = Arrays.asList(host.prefs.getString(APP_ORDER, "").split(","));
        for (ResolveInfo app : launcherApps(pm)) {
            if (app.activityInfo.packageName.equals(host.getPackageName()) || !host.prefs.getBoolean(appVisibilityKey(app), true)) continue;
            if (isPinnedApp(app) && pinned == null) pinned = app;
            // A pinned shortcut is a quick entry; the complete grid keeps its stable order.
            apps.add(app);
        }
        apps.sort(Comparator.comparingInt(app -> {
            int position = order.indexOf(appKey(app));
            return position < 0 ? Integer.MAX_VALUE : position;
        }));
        AppsGridContent grid = new AppsGridContent(host, host.palette, pm, apps, pinned,
                editingApps, this::launchApp, this::showAppActions,
                (tile, index, entries) -> host.attachReorderTarget(tile, tile, index, (from, to) -> {
                    if (from < 0 || from >= entries.size() || to < 0 || to >= entries.size()) return;
                    entries.add(to, entries.remove((int) from));
                    ArrayList<String> keys = new ArrayList<>();
                    for (ResolveInfo entry : entries) keys.add(appKey(entry));
                    host.prefs.edit().putString(APP_ORDER, android.text.TextUtils.join(",", keys)).apply();
                    host.renderPreservingScroll();
                }));
        host.content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private String appKey(ResolveInfo app) {
        return app.activityInfo.packageName + "/" + app.activityInfo.name;
    }

    private void showAppsOptions() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_apps_39c4b4));
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_change_order_93f7d7), () -> {
            dialog.dismiss();
            editingApps = true;
            host.renderPreservingScroll();
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_configure_app_list_5ccd94), () -> {
            dialog.dismiss();
            host.openPage(APP_SETTINGS);
        });
        List<ResolveInfo> available = launcherApps(host.getPackageManager());
        ResolveInfo pinned = available.stream().filter(this::isPinnedApp).findFirst().orElse(null);
        if (pinned != null) host.menuUi.menuAction(body, UiText.get(R.string.hifi_unpin_fa230b) + pinned.loadLabel(host.getPackageManager()), () -> {
            setPinnedApp(null);
            dialog.dismiss();
            host.renderPreservingScroll();
        });
        ResolveInfo store = available.stream()
                .filter(app -> PLAY_STORE.equals(app.activityInfo.packageName)).findFirst().orElse(null);
        if (store != null && !isPinnedApp(store)) host.menuUi.menuAction(body, UiText.get(R.string.hifi_pin_play_store_6ff1c5), () -> {
            setPinnedApp(store);
            dialog.dismiss();
            host.renderPreservingScroll();
        });

        host.menuUi.showMenuSheet(dialog, body);
    }

    private boolean isPinnedApp(ResolveInfo app) {
        String key = host.prefs.getString(PINNED_APP, "");
        return key.isEmpty() ? host.prefs.getBoolean(PLAY_STORE_PIN, false)
                && PLAY_STORE.equals(app.activityInfo.packageName) : key.equals(appKey(app));
    }

    private void setPinnedApp(ResolveInfo app) {
        SharedPreferences.Editor change = host.prefs.edit().putBoolean(PLAY_STORE_PIN, false);
        if (app == null) change.remove(PINNED_APP);
        else change.putString(PINNED_APP, appKey(app));
        change.apply();
    }

    private void showAppActions(ResolveInfo app, PackageManager manager) {
        String packageName = app.activityInfo.packageName;
        Uri packageUri = Uri.fromParts("package", packageName, null);
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(app.loadLabel(manager).toString());
        boolean pinned = isPinnedApp(app);
        host.menuUi.menuAction(body, pinned ? UiText.get(R.string.hifi_unpin_9fb423) : UiText.get(R.string.hifi_pin_340e3c), () -> {
            setPinnedApp(pinned ? null : app);
            dialog.dismiss();
            host.renderPreservingScroll();
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_app_info_eca626), () -> {
            dialog.dismiss();
            openAppManagement(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
        });
        if ((app.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) {
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_uninstall_app_24f01b), () -> {
                dialog.dismiss();
                openAppManagement(new Intent(Intent.ACTION_DELETE, packageUri));
            });
        }

        host.menuUi.showMenuSheet(dialog, body);
    }

    private void openAppManagement(Intent intent) {
        try { host.startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            host.message(UiText.get(R.string.hifi_android_could_not_open_app_management_d2b840));
        }
    }

    void showExternalPlayers() {
        host.backHeader(UiText.get(R.string.hifi_playback_5c7cfc));
        LinearLayout playerOptions = host.settingsGroup(UiText.get(R.string.hifi_player_dff16f));
        host.settingsRow(playerOptions, UiText.get(R.string.hifi_playback_time_ec5d22), host.playbackScreen.remainingTime ? UiText.get(R.string.hifi_remaining_3ea454) : UiText.get(R.string.hifi_elapsed_10a391), -1, () ->
                host.menuUi.showMenuChoices(UiText.get(R.string.hifi_playback_time_ec5d22), new String[]{UiText.get(R.string.hifi_elapsed_10a391), UiText.get(R.string.hifi_remaining_3ea454)}, host.playbackScreen.remainingTime ? 1 : 0, choice -> {
                    host.playbackScreen.remainingTime = choice == 1;
                    host.prefs.edit().putBoolean("remaining_time", host.playbackScreen.remainingTime).apply();
                    host.renderPreservingScroll();
                }));
        if (!host.playbackScreen.externalMedia.hasAccess()) {
            host.content.addView(new PlaybackSourcesContent(host, host.palette, preferredMiniPlayer,
                    host.getPackageName(), this::chooseMiniPlayer), new LinearLayout.LayoutParams(-1, -2));
            host.addText(host.content, UiText.get(R.string.hifi_allow_hi_fi_control_to_access_android_notifications_d9f806)
                            + UiText.get(R.string.hifi_to_see_the_current_track_and_control_playback_from_the_launcher_675e96),
                    14, host.palette.muted, false, 0, 14);
            host.action(host.content, UiText.get(R.string.hifi_open_access_settings_bb773c), host::openExternalMediaSettings, true, -1, 0);
            return;
        }
        externalPlayerList = new PlaybackSourcesContent(host, host.palette, preferredMiniPlayer,
                host.getPackageName(), this::chooseMiniPlayer);
        host.content.addView(externalPlayerList, new LinearLayout.LayoutParams(-1, -2));
        host.deviceRow(UiText.get(R.string.hifi_notification_access_46aaf3), UiText.get(R.string.hifi_enabled_0b8162), host::openExternalMediaSettings);
        loadExternalPlayerApps();
    }

    void showExternalPlayersAfterResume() {
        if ((externalPlayerList != null) != host.playbackScreen.externalMedia.hasAccess()) host.render();
        else if (externalPlayerList != null) loadExternalPlayerApps();
    }

    private void loadExternalPlayerApps() {
        PackageManager pm = host.getPackageManager();
        externalLauncherApps = launcherApps(pm);
        declaredPlayerPackages.clear();
        Intent music = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC);
        for (ResolveInfo activity : pm.queryIntentActivities(music, 0)) {
            declaredPlayerPackages.add(activity.activityInfo.packageName);
        }
        for (String serviceAction : new String[]{MediaBrowserService.SERVICE_INTERFACE,
                "androidx.media3.session.MediaLibraryService", "androidx.media3.session.MediaSessionService"}) {
            for (ResolveInfo service : pm.queryIntentServices(new Intent(serviceAction), 0)) {
                declaredPlayerPackages.add(service.serviceInfo.packageName);
            }
        }
        displayedExternalPlayers.clear();
        refreshExternalPlayerRows(true);
    }

    void refreshExternalPlayerRows(boolean reload) {
        if (externalPlayerList == null) return;
        Set<String> sessions = host.playbackScreen.externalMedia.playerPackages();
        String current = host.playbackScreen.externalSession == null ? "" : host.playbackScreen.externalSession.controller.getPackageName();
        LinkedHashMap<String, String> rows = new LinkedHashMap<>();
        for (ResolveInfo app : externalLauncherApps) {
            String name = app.activityInfo.packageName;
            if (name.equals(host.getPackageName())) continue;
            if (declaredPlayerPackages.contains(name) || sessions.contains(name) || name.equals(preferredMiniPlayer)) {
                String status = name.equals(current) ? UiText.get(R.string.hifi_in_mini_player_e1a21e)
                        : name.equals(preferredMiniPlayer) ? UiText.get(R.string.hifi_waiting_for_playback_19f47a)
                        : sessions.contains(name) ? UiText.get(R.string.hifi_media_session_active_c6f14b) : UiText.get(R.string.hifi_installed_0a7f05);
                rows.putIfAbsent(name, status);
            }
        }
        if (!reload && preferredMiniPlayer.equals(displayedMiniPlayer) && displayedExternalPlayers.equals(rows)) return;
        displayedMiniPlayer = preferredMiniPlayer;
        displayedExternalPlayers.clear();
        displayedExternalPlayers.putAll(rows);
        externalPlayerList.showApps(externalLauncherApps, rows, host.getPackageManager(), this::launchApp);
    }

    private void chooseMiniPlayer(String packageName) {
        if (packageName.equals(preferredMiniPlayer)) return;
        preferredMiniPlayer = packageName;
        host.prefs.edit().putString(MINI_PLAYER_SOURCE, packageName).apply();
        updatePreferredMiniPlayerLabel();
        if (externalPlayerList == null) host.render();
        host.playbackScreen.selectPlaybackSource();
    }

    boolean hasPinnedExternalPlayer() {
        return !preferredMiniPlayer.isEmpty() && !host.getPackageName().equals(preferredMiniPlayer);
    }

    boolean hasExternalMiniPlayer() {
        return host.playbackScreen.externalSession != null || hasPinnedExternalPlayer();
    }

    void updatePreferredMiniPlayerLabel() {
        if (!hasPinnedExternalPlayer()) return;
        PackageManager pm = host.getPackageManager();
        try {
            preferredMiniPlayerLabel = pm.getApplicationInfo(preferredMiniPlayer, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            preferredMiniPlayer = "";
            host.prefs.edit().remove(MINI_PLAYER_SOURCE).apply();
        }
    }

    private void launchApp(ResolveInfo app) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { host.startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            host.message(UiText.get(R.string.hifi_could_not_open_app_61f147));
        }
    }

    private List<ResolveInfo> launcherApps(PackageManager pm) {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(launcher, 0);
        Collections.sort(apps, Comparator.comparing(a -> a.loadLabel(pm).toString().toLowerCase(Locale.ROOT)));
        return apps;
    }

    private String appVisibilityKey(ResolveInfo app) {
        return "app_visible:" + appKey(app);
    }

    void showAppsSettings() {
        host.backHeader(UiText.get(R.string.hifi_visible_apps_a8fec8));
        AppVisibilityContent apps = new AppVisibilityContent(host, host.palette,
                launcherApps(host.getPackageManager()), host.getPackageManager(),
                app -> host.prefs.getBoolean(appVisibilityKey(app), true),
                (app, visible) -> host.prefs.edit().putBoolean(appVisibilityKey(app), visible).apply(),
                () -> host.openDeviceSettings(Settings.ACTION_APPLICATION_SETTINGS));
        host.content.addView(apps, new LinearLayout.LayoutParams(-1, -2));
    }

    void addAppsShortcut(FrameLayout area, int bottomMargin) {
        LinearLayout shortcut = host.row();
        shortcut.setGravity(Gravity.CENTER);
        shortcut.setPadding(host.dp(10), 0, host.dp(10), 0);
        GradientDrawable pill = host.rounded(host.palette.panel, 7);
        pill.setStroke(host.dp(1), host.palette.line);
        shortcut.setBackground(pill);
        shortcut.setContentDescription(UiText.get(R.string.hifi_apps_39c4b4));
        shortcut.setFocusable(true);
        shortcut.setOnClickListener(v -> host.openPage(APPS));
        LibraryIconView icon = new LibraryIconView(host, LibraryIconView.APPS, Palette.ICON);
        shortcut.addView(icon, new LinearLayout.LayoutParams(host.dp(20), host.dp(20)));
        TextView label = host.text(UiText.get(R.string.hifi_apps_39c4b4), 12, host.palette.text, true);
        label.setPadding(host.dp(5), 0, 0, 0);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shortcut.addView(label);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, host.dp(44),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = host.dp(bottomMargin);
        area.addView(shortcut, params);
    }
}
