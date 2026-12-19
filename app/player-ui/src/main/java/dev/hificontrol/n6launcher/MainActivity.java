package dev.hificontrol.n6launcher;

import static dev.hificontrol.n6launcher.NavigationState.*;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public final class MainActivity extends Activity {
    final NavigationState navigation = new NavigationState();
    private static final int HEADER_BUTTON_SIZE_DP = 48;
    private static final int MENU_ICON_SIZE_DP = 22;
    static final int HEADER_ROW_HEIGHT_DP = 48;
    private static final int CAYIN_CONTENT_STATUS_BAR_DP = 48;
    static final int PICK_FOLDER = 101, PICK_LYRICS_FOLDER = 106;

    static final int LIBRARY_PERMISSION = 102, BLUETOOTH_PERMISSION = 103, WIFI_SCAN_PERMISSION = 104, DISCOVERABLE_PERMISSION = 105;

    public static final String EXTRA_START_PAGE = "dev.hificontrol.n6launcher.START_PAGE";
    public static final String START_APPS = "apps";
    static final String START_PLAYER = "player";
    static final String START_WIFI = "wifi", START_BLUETOOTH = "bluetooth", START_PEQ = "peq";
    ArtworkLoader artworkLoader;
    Runnable collectionArtworkReady;
    final ArrayList<ArtworkRequest> deferredArtwork = new ArrayList<>();
    private boolean artworkPassScheduled;
    private final Runnable artworkPass = () -> {
        artworkPassScheduled = false;
        loadVisibleArtwork();
    };
    DeviceSettingsController deviceSettings;
    final Handler uiHandler = new Handler(Looper.getMainLooper());
    boolean activityVisible;

    SharedPreferences prefs;
    SavedMusicRepository savedMusic;

    final Palette palette = Palette.GRAPHITE;

    int fullStatusInset;

    Palette playerPalette;
    private final ArtworkColors.Cache artworkColors = new ArtworkColors.Cache();
    private ArtworkColors activeArtworkColors;

    private final BroadcastReceiver deviceStorageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            libraryScreen.scheduleAutomaticLibraryRefresh();
            if (navigation.page() == STORAGE || navigation.page() == USB_STORAGE) renderPreservingScroll();
            else settingsScreen.refreshStorageSummary();
        }
    };

    private float gestureX, gestureY;
    private int screenGesture;
    private boolean gestureCaptured;
    private boolean artBackdropVisible;
    private View playerBackdrop;
    LinearLayout root, content;
    private SettingsUi settingsUi;
    ScrollView scrollView;
    View artworkViewport;

    FrameLayout shell;

    private boolean openedFromLauncherApps;

    MediaLibraryCoordinator libraryCoordinator;

    private final BroadcastReceiver remoteSavedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            savedMusic.refresh();
        }
    };

    // Per-Activity controllers: shared window/lifecycle remain here; no static Activity owners.
    final SettingsScreenController settingsScreen = new SettingsScreenController(this);
    final NetworkSettingsController networkScreen = new NetworkSettingsController(this, settingsScreen::refreshQuickControls, settingsScreen::phoneStatus);
    final LibraryScreenController libraryScreen = new LibraryScreenController(this);
    final SavedMusicScreenController savedScreen = new SavedMusicScreenController(this);
    final PlaybackScreenController playbackScreen = new PlaybackScreenController(this);
    final QueueScreenController queueScreen = new QueueScreenController(this, playbackScreen);
    final ShellScreenController shellScreen = new ShellScreenController(this);
    final MenuSheetUi menuUi = new MenuSheetUi(this);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        excludeShellTaskFromRecents();
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        deviceSettings = new DeviceSettingsController(this, uiHandler);
        if (!prefs.contains(LibraryScreenController.LIBRARY_SCAN_SETUP)) {
            int initialScanState = prefs.getAll().isEmpty() ? LibraryScreenController.SCAN_OFFER_PENDING : LibraryScreenController.SCAN_ENABLED;
            prefs.edit().putInt(LibraryScreenController.LIBRARY_SCAN_SETUP, initialScanState).apply();
        }
        if (settingsScreen.hasWheelIndicator()) MusicLockWake.register(this);
        shellScreen.preferredMiniPlayer = prefs.getString(ShellScreenController.MINI_PLAYER_SOURCE, "");
        shellScreen.updatePreferredMiniPlayerLabel();
        playbackScreen.externalMedia = new ExternalMediaSessions(this, uiHandler, playbackScreen::selectPlaybackSource);
        savedMusic = new SavedMusicRepository(this, uiHandler, savedScreen::savedMusicChanged,
                error -> message(UiText.get(R.string.hifi_could_not_save_changes_9225d5)));
        playbackScreen.remainingTime = prefs.getBoolean("remaining_time", false);
        shellScreen.collectionMode = Math.max(0, Math.min(2, prefs.getInt("collection_mode", 1)));
        artworkLoader = new ArtworkLoader(this, uiHandler, (image, bitmap) -> {
            if (bitmap != null) displayCover(image, bitmap);
            else if (image.getDrawable() == null) notifyCoverReady(image, null);
        }, () -> {
            scheduleVisibleArtwork();
            if (activityVisible && collectionArtworkReady != null) collectionArtworkReady.run();
        }, () -> { if (shellScreen.collectionSliderDragging) scheduleVisibleArtwork(); });
        libraryCoordinator = new MediaLibraryCoordinator(this, uiHandler);
        String saved = prefs.getString("tree", null);
        if (saved != null) {
            libraryScreen.treeUri = Uri.parse(saved);
            libraryScreen.currentFolder = DocumentsContract.buildDocumentUriUsingTree(libraryScreen.treeUri,
                    DocumentsContract.getTreeDocumentId(libraryScreen.treeUri));
        }
        registerInternalReceiver(remoteSavedReceiver, new IntentFilter(RemoteLibrary.SAVED_CHANGED));
        IntentFilter bluetoothEvents = new IntentFilter();
        bluetoothEvents.addAction(BluetoothDevice.ACTION_FOUND);
        bluetoothEvents.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        bluetoothEvents.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        bluetoothEvents.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        registerReceiver(networkScreen.bluetoothReceiver, bluetoothEvents);
        IntentFilter wifiEvents = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        wifiEvents.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        registerReceiver(networkScreen.quickWifiReceiver, wifiEvents);
        Intent currentBattery = registerReceiver(settingsScreen.deviceBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        settingsScreen.batteryStatus = new DeviceStatus.Battery(currentBattery);
        IntentFilter storageEvents = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        storageEvents.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        storageEvents.addAction(Intent.ACTION_MEDIA_REMOVED);
        storageEvents.addAction(Intent.ACTION_MEDIA_EJECT);
        storageEvents.addDataScheme("file");
        registerReceiver(deviceStorageReceiver, storageEvents);
        getContentResolver().registerContentObserver(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, libraryScreen.mediaLibraryObserver);
        if (settingsScreen.hasWheelIndicator()) {
            registerReceiver(settingsScreen.wheelWakeReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
            settingsScreen.restoreWheelIndicator();
        }
        getContentResolver().registerContentObserver(CayinPeq.enabledUri(), false, settingsScreen.quickPeqObserver);
        String startPage = getIntent().getStringExtra(EXTRA_START_PAGE);
        openedFromLauncherApps = START_APPS.equals(startPage);
        playbackScreen.localPlayerScreen = START_PLAYER.equals(startPage);
        navigation.show(Intent.ACTION_APPLICATION_PREFERENCES.equals(getIntent().getAction())
                ? QUICK : pageForIntent(startPage));
        libraryScreen.loadLibrary();
        render();
    }

    // Export flags exist from API 33; the guarded Android 12 branch must use the older overload.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerInternalReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
    }

    private void excludeShellTaskFromRecents() {
        // A task created by an older APK keeps its original base-intent flags.
        // Update only this Activity's task; do not remove/finish the home task.
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (manager == null) return;
        try {
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                if (task.getTaskInfo().taskId == getTaskId()) {
                    task.setExcludeFromRecents(true);
                    break;
                }
            }
        } catch (SecurityException error) {
            android.util.Log.w("HiFiControl", "Could not exclude shell task from recents", error);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        activityVisible = true;
        libraryScreen.offerFirstLibraryScan();
        if (!libraryScreen.scanRunning && (!libraryScreen.libraryLoaded || (!libraryScreen.usingLocalLibrary() && libraryScreen.libraryIndex.songs.isEmpty()))) {
            libraryScreen.loadLibrary();
        }
        settingsScreen.scheduleVolumeRefresh();
        settingsScreen.refreshQuickControls();
        scheduleVisibleArtwork();
        shellScreen.updatePreferredMiniPlayerLabel();
        if (navigation.page() == EXTERNAL_PLAYERS) shellScreen.showExternalPlayersAfterResume();
        if (navigation.page() == QUICK) {
            settingsScreen.refreshStorageSummary();
            networkScreen.refreshNetworkSummary();
            settingsScreen.refreshUsbStorageStatus();
        } else if (navigation.page() == USB_STORAGE) {
            settingsScreen.refreshUsbStorageStatus();
            settingsScreen.refreshUsbControlStatus();
        }
        else if (navigation.page() == STORAGE) renderPreservingScroll();
        else if (navigation.page() == BLUETOOTH) {
            networkScreen.refreshBluetoothDevices();
            networkScreen.loadBluetoothMode();
        }
        playbackScreen.externalMedia.refresh();
    }

    @Override protected void onPause() {
        activityVisible = false;
        shellScreen.collectionSliderDragging = false;
        cancelArtworkPass();
        uiHandler.removeCallbacks(playbackScreen.externalProgress);
        uiHandler.removeCallbacks(settingsScreen.volumeRefresh);
        uiHandler.removeCallbacks(settingsScreen.hideCompactVolume);
        if (settingsScreen.compactVolumePopup != null) settingsScreen.compactVolumePopup.dismiss();
        playbackScreen.stopHeldSeek();
        super.onPause();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (playbackScreen.selectedOutputRemote && playbackScreen.playerBinder != null) {
                    int current = Math.max(0, playbackScreen.remoteOutputVolume);
                    int next = Math.max(0, Math.min(100, current +
                            (key == KeyEvent.KEYCODE_VOLUME_UP ? 2 : -2)));
                    playbackScreen.remoteOutputVolume = next;
                    playbackScreen.playerBinder.setOutputVolume(next);
                } else {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            key == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
                    settingsScreen.updateVolumeControls();
                }
                settingsScreen.showCompactVolume();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter playbackEvents = new IntentFilter(PlayerService.STATE);
        playbackEvents.addAction(PlayerService.PROGRESS);
        registerInternalReceiver(playbackScreen.playerReceiver, playbackEvents);
        playbackScreen.bindingStarted = bindService(new Intent(this, PlayerService.class), playbackScreen.playerConnection, BIND_AUTO_CREATE);
    }

    @Override protected void onStop() {
        playbackScreen.externalMedia.stop();
        if (playbackScreen.bindingStarted) {
            unbindService(playbackScreen.playerConnection);
            playbackScreen.bindingStarted = false;
            playbackScreen.playerBinder = null;
        }
        unregisterReceiver(playbackScreen.playerReceiver);
        playbackScreen.playbackStateVersion = -1;
        super.onStop();
    }

    @Override public void onDestroy() {
        libraryScreen.closeScanDialogs();
        libraryScreen.cancelMediaCacheFill();
        uiHandler.removeCallbacks(playbackScreen.finishLocalStart);
        uiHandler.removeCallbacks(playbackScreen.externalProgress);
        unregisterReceiver(remoteSavedReceiver);
        unregisterReceiver(networkScreen.bluetoothReceiver);
        unregisterReceiver(networkScreen.quickWifiReceiver);
        unregisterReceiver(settingsScreen.deviceBatteryReceiver);
        unregisterReceiver(deviceStorageReceiver);
        uiHandler.removeCallbacks(libraryScreen.automaticLibraryRefresh);
        getContentResolver().unregisterContentObserver(libraryScreen.mediaLibraryObserver);
        if (settingsScreen.hasWheelIndicator()) unregisterReceiver(settingsScreen.wheelWakeReceiver);
        getContentResolver().unregisterContentObserver(settingsScreen.quickPeqObserver);
        artworkLoader.close();
        libraryCoordinator.close();
        networkScreen.close();
        deviceSettings.close();
        uiHandler.removeCallbacksAndMessages(null);
        savedMusic.close();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (shellScreen.menuOverlay != null) {
            shellScreen.closeMainMenu();
            return;
        }
        if (navigation.page() == LIBRARY && (libraryScreen.selectingTracks || savedScreen.editingSaved)) {
            libraryScreen.leaveLibraryEdit();
            renderPreservingScroll();
            return;
        }
        if (navigation.page() == QUEUE && queueScreen.editingQueue) {
            queueScreen.toggleQueueEditing();
            return;
        }
        if (navigation.page() == APPS && shellScreen.editingApps) {
            shellScreen.editingApps = false;
            render();
            return;
        }
        if (navigation.page() == LIBRARY && libraryScreen.librarySearchOpen) {
            libraryScreen.closeLibrarySearch();
            render();
            ScrollView restored = scrollView;
            if (restored != null) restored.post(() -> restored.scrollTo(0, libraryScreen.librarySearchOriginY));
            return;
        }
        if (navigation.page() == LIBRARY && !libraryScreen.trackLocationHistory.isEmpty()) {
            libraryScreen.trackLocationHistory.pop().restore();
            return;
        }
        if (navigation.page() == APPS && openedFromLauncherApps) {
            finish();
            return;
        }
        if (navigation.hasSettingsParent()) {
            int parent = navigation.popSettingsParent();
            navigation.show(parent);
            render();
        } else if (navigation.isMenuDestination()) {
            navigation.clearMenuDestination();
            openPage(COLLECTION);
            shellScreen.showMainMenu();
        } else if (navigation.page() == QUEUE) {
            navigation.show(HOME);
            render();
        } else if (navigation.page() == APP_SETTINGS) {
            navigation.show(APPS);
            render();
        } else if (navigation.page() == HOME) {
            playbackScreen.closePlayer();
        } else if (navigation.page() == AUDIO && playbackScreen.audioOpenedFromPlayer) {
            playbackScreen.audioOpenedFromPlayer = false;
            navigation.show(HOME);
            render();
        } else if (navigation.page() == AUDIO || navigation.page() == WIFI || navigation.page() == BLUETOOTH || navigation.page() == PEQ
                || navigation.page() == BATTERY || navigation.page() == STORAGE || navigation.page() == USB_STORAGE
                || navigation.page() == DISPLAY || navigation.page() == PHONE_CONTROL || navigation.page() == WHEEL_LIGHT) {
            navigation.show(QUICK);
            render();
        } else if (navigation.page() == LIBRARY && libraryScreen.libraryMode == LibraryScreenController.LIBRARY_PLAYLISTS
                && savedScreen.selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            savedScreen.selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
            render();
        } else if (navigation.page() == LIBRARY && libraryScreen.selectedGroup != null) {
            libraryScreen.expandedArtistAlbums.clear();
            libraryScreen.selectedGroup = null;
            if (libraryScreen.librarySearchReturn != null) {
                libraryScreen.restoreLibrarySearch();
                return;
            }
            if (libraryScreen.groupOpenedFromCollection) {
                libraryScreen.groupOpenedFromCollection = false;
                openPage(COLLECTION);
                return;
            }
            libraryScreen.libraryShown = libraryScreen.libraryMode == 1 ? 24 : 30;
            render();
        } else if (navigation.page() == LIBRARY && libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FOLDERS && !libraryScreen.folderStack.isEmpty()) {
            LibraryScreenController.FolderPosition parent = libraryScreen.folderStack.pop();
            libraryScreen.currentFolder = parent.uri;
            libraryScreen.subfolderName = parent.name;
            libraryScreen.filesShown = parent.visible;
            libraryScreen.pendingFolderScroll = parent;
            render();
        } else if (navigation.page() == LIBRARY && (libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES || libraryScreen.libraryMode == LibraryScreenController.LIBRARY_PLAYLISTS)) {
            libraryScreen.openLibrary(LibraryScreenController.LIBRARY_MY);
        } else if (navigation.page() == LIBRARY && libraryScreen.libraryMode >= 0) {
            openPage(COLLECTION);
        } else if (navigation.page() == LIBRARY) {
            navigation.show(COLLECTION);
            render();
        } else if (navigation.page() != COLLECTION) {
            navigation.show(COLLECTION);
            render();
        } else {
            // HOME is the root of this shell. Finishing it reveals Quickstep's
            // internal launcher surface instead of keeping the Hi-Fi UI visible.
            return;
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String startPage = intent.getStringExtra(EXTRA_START_PAGE);
        openedFromLauncherApps = START_APPS.equals(startPage);
        playbackScreen.localPlayerScreen = START_PLAYER.equals(startPage);
        int targetPage = Intent.ACTION_APPLICATION_PREFERENCES.equals(intent.getAction())
                ? QUICK : pageForIntent(startPage);
        navigation.resetTransient();
        libraryScreen.leaveLibraryEdit();
        queueScreen.editingQueue = shellScreen.editingApps = false;
        shellScreen.closeMainMenu();
        libraryScreen.closeLibrarySearch();
        libraryScreen.librarySearchReturn = null;
        libraryScreen.clearTrackLocation();
        if (navigation.page() != targetPage) {
            navigation.show(targetPage);
            render();
        }
    }

    private int pageForIntent(String startPage) {
        return NavigationState.entryPage(startPage, openedFromLauncherApps, playbackScreen.localPlayerScreen);
    }

    void render() {
        if (navigation.page() == QUEUE && queueScreen.queueList != null) {
            queueScreen.queueScrollPosition = queueScreen.queueList.getFirstVisiblePosition();
            queueScreen.queueScrollOffset = queueScreen.queueList.scrollOffset();
        }
        collectionArtworkReady = null;
        if (artworkLoader != null) artworkLoader.prepare(java.util.Collections.emptyList(), java.util.Collections.emptyList());
        boolean reopenMenu = navigation.page() == COLLECTION && shellScreen.menuOverlay != null;
        shellScreen.menuOverlay = null;
        shellScreen.collectionMenuButton = null;
        settingsUi = null;
        libraryScreen.selectedTrackCount = null;
        libraryScreen.folderContent = null;
        playbackScreen.miniPlayerArea = null;
        playbackScreen.miniDock = null;
        shellScreen.collectionStage = null;
        shellScreen.collectionCarousel = null;
        playbackScreen.playerQueueButton = null;
        queueScreen.queueEditButton = null;
        playbackScreen.playerSourceTitle = null;
        shellScreen.collectionSelector = null;
        settingsScreen.quickWifi = settingsScreen.quickBluetooth = settingsScreen.quickPeq = settingsScreen.drawerPeq = settingsScreen.drawerDac = settingsScreen.quickAudio = null;
        settingsScreen.storageSummary = settingsScreen.batterySummary = null;
        settingsScreen.batteryContent = null;
        settingsScreen.wheelSummary = settingsScreen.wheelModeView = null;
        shellScreen.collectionSliderDragging = false;
        queueScreen.queueList = null;
        queueScreen.queueHeader = null;
        cancelArtworkPass();
        uiHandler.removeCallbacks(settingsScreen.volumeRefresh);
        uiHandler.removeCallbacks(playbackScreen.externalProgress);
        shellScreen.externalPlayerList = null;
        uiHandler.removeCallbacks(settingsScreen.hideCompactVolume);
        if (settingsScreen.compactVolumePopup != null) settingsScreen.compactVolumePopup.dismiss();
        deferredArtwork.clear();
        libraryScreen.trackResultsContainer = null;
        uiHandler.removeCallbacks(libraryScreen.refreshLibrarySearch);
        libraryScreen.librarySearchResults = null;
        libraryScreen.librarySearchInput = null;
        libraryScreen.libraryGroupsContainer = null;
        libraryScreen.libraryGroupKeys = Collections.emptyList();
        playbackScreen.queuePositionView = null;
        Window window = getWindow();
        window.getDecorView().setSystemUiVisibility(0);
        window.setDecorFitsSystemWindows(false);
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setStatusBarContrastEnforced(false);
        window.setNavigationBarContrastEnforced(false);
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setNavigationBarColor(palette.background);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        shell = new FrameLayout(this);
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            int keyboard = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom;
            fullStatusInset = bars.top;
            int cutout = insets.getInsets(android.view.WindowInsets.Type.displayCutout()).top;
            // Cayin keeps a 48dp status-bar window at native density even when Android changes the UI density.
            int contentTop = "N6iii".equals(Build.DEVICE)
                    ? Math.max(cutout, Math.min(fullStatusInset, dp(CAYIN_CONTENT_STATUS_BAR_DP))) : fullStatusInset;
            view.setPadding(bars.left, contentTop, bars.right, Math.max(bars.bottom, keyboard));
            if (shellScreen.menuOverlay != null) shellScreen.updateMenuTopInset();

            if (view == shell && playbackScreen.miniPlayerArea != null && scrollView != null) {
                boolean show = keyboard <= bars.bottom;
                playbackScreen.miniPlayerArea.setVisibility(show ? View.VISIBLE : View.GONE);
                scrollView.setPadding(0, 0, 0, show ? dp(playbackScreen.miniPlayerSpace()) : 0);
            }
            return insets;
        });
        playerBackdrop = null;
        if (navigation.page() == HOME) {
            shell.setClipToPadding(false);
            playerBackdrop = new View(this);
            shell.addView(playerBackdrop, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));
            root.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> layoutPlayerBackdrop());
        }
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));
        activeArtworkColors = null;
        artBackdropVisible = false;
        playerPalette = palette;
        shell.setBackgroundColor(palette.background);
        if (navigation.page() == QUEUE) shell.setBackgroundColor(palette.background);
        else if (navigation.page() == COLLECTION) applyArtworkColors(null);
        setContentView(shell);
        playbackScreen.titleView = playbackScreen.artistView = playbackScreen.albumView = playbackScreen.miniTitle = playbackScreen.timeView = playbackScreen.durationView = playbackScreen.qualityView = playbackScreen.hiResBadge = null;
        savedScreen.favoriteButton = null;
        playbackScreen.playButton = playbackScreen.miniPreviousButton = playbackScreen.miniPlayButton = playbackScreen.miniNextButton = playbackScreen.externalPrevious = playbackScreen.externalNext = null;
        playbackScreen.externalSource = null;
        playbackScreen.scrubbing = false;
        playbackScreen.miniArtist = null;
        playbackScreen.miniArtwork = null;
        playbackScreen.miniShowsExternalArtwork = false;
        playbackScreen.miniProgress = null;
        playbackScreen.repeatButton = playbackScreen.shuffleButton = null;
        playbackScreen.stopHeldSeek();
        playbackScreen.progressView = null;
        playbackScreen.artworkView = null;
        settingsScreen.volumeView = null;
        settingsScreen.volumeValueView = null;
        if (navigation.page() == QUEUE) {
            scrollView = null;
            queueScreen.showQueue();
            playbackScreen.updatePlaybackViews();
            return;
        }
        scrollView = new ScrollView(this);
        artworkViewport = scrollView;
        scrollView.setFillViewport(true);
        root.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(navigation.page() == HOME || navigation.page() == APPS || hasBackHeader() ? 0
                : (navigation.page() == LIBRARY && libraryScreen.libraryMode == -1) ? 4 : navigation.page() == COLLECTION ? 6 : 18),
                dp(20), dp(16));
        scrollView.addView(content);
        if (navigation.page() == HOME) {
            if (playbackScreen.localPlayerScreen || !shellScreen.hasExternalMiniPlayer()) playbackScreen.showHome();
            else playbackScreen.showExternalPlayer();
        }
        else if (navigation.page() == COLLECTION) shellScreen.showCollection();
        else if (navigation.page() == APPS) shellScreen.showApps();
        else if (navigation.page() == APP_SETTINGS) shellScreen.showAppsSettings();
        else if (navigation.page() == EXTERNAL_PLAYERS) shellScreen.showExternalPlayers();
        else if (navigation.page() == QUICK) settingsScreen.showQuick();
        else if (navigation.page() == AUDIO) settingsScreen.showAudioSettings();
        else if (navigation.page() == PEQ) settingsScreen.showPeqSettings();
        else if (navigation.page() == WIFI) networkScreen.showWifi();
        else if (navigation.page() == BLUETOOTH) networkScreen.showBluetooth();
        else if (navigation.page() == PHONE_CONTROL) settingsScreen.showPhoneControl();
        else if (navigation.page() == DISPLAY) settingsScreen.showDisplaySettings();
        else if (navigation.page() == STORAGE) settingsScreen.showStorageSettings();
        else if (navigation.page() == USB_STORAGE) settingsScreen.showUsbStorageSettings();
        else if (navigation.page() == BATTERY) settingsScreen.showBatterySettings();
        else if (navigation.page() == WHEEL_LIGHT) settingsScreen.showWheelLight();
        else libraryScreen.showLibrary();
        if (navigation.page() == COLLECTION || navigation.page() == LIBRARY) playbackScreen.showMiniPlayer();
        playbackScreen.updatePlaybackViews();
        playbackScreen.scheduleExternalProgress();
        settingsScreen.scheduleVolumeRefresh();
        scrollView.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            scheduleVisibleArtwork();
            if (y > oldY) {
                libraryScreen.maybeLoadMoreTracks();
                libraryScreen.maybeLoadMoreLibraryGroups();
            }
        });
        scrollView.post(this::scheduleVisibleArtwork);
        libraryScreen.restorePendingFolderScroll();
        if (reopenMenu) shellScreen.showMainMenu();
    }

    void openPage(int target) {
        if (navigation.page() == LIBRARY && target != HOME && target != LIBRARY) libraryScreen.leaveLibraryEdit();
        if (target != APPS) shellScreen.editingApps = false;
        navigation.show(target);
        render();
    }

    void renderPreservingScroll() {
        int position = scrollView == null ? 0 : scrollView.getScrollY();
        render();
        ScrollView view = scrollView;
        if (view != null) view.post(() -> view.scrollTo(0, position));
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            gestureCaptured = false;
            screenGesture = 0;
            gestureX = event.getRawX();
            gestureY = event.getRawY();
            if (shellScreen.menuOverlay == null && gestureY >= fullStatusInset) {
                if (navigation.page() == HOME && contains(playbackScreen.artworkView, gestureX, gestureY)) screenGesture = 1;
                if (navigation.page() == COLLECTION && !shellScreen.collectionSliderDragging
                        && gestureX >= shell.getWidth() - dp(26)
                        && !contains(playbackScreen.miniPlayerArea, gestureX, gestureY)) screenGesture = 2;
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL) {
            screenGesture = 0;
            if (gestureCaptured) return true;
        }
        if (screenGesture != 0 && action == MotionEvent.ACTION_MOVE && !gestureCaptured) {
            float dx = event.getRawX() - gestureX;
            float dy = event.getRawY() - gestureY;
            float expected = screenGesture == 1 ? dy : -dx;
            float other = screenGesture == 1 ? Math.abs(dx) : Math.abs(dy);
            if (expected > dp(16) && expected > other * 1.4f) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                gestureCaptured = true;
            } else if (other > dp(24) && other > expected) {
                screenGesture = 0;
            }
        }
        if (!gestureCaptured) {
            boolean handled = super.dispatchTouchEvent(event);
            // The outer margin has no child touch target. Retain its DOWN so
            // a swipe starting at the physical edge still reaches this Activity.
            return handled || screenGesture == 2;
        }
        if (action == MotionEvent.ACTION_UP) {
            gestureCaptured = false;
            float dx = event.getRawX() - gestureX;
            float dy = event.getRawY() - gestureY;
            if (screenGesture == 1 && dy > dp(56) && dy > Math.abs(dx)) playbackScreen.closePlayer();
            if (screenGesture == 2 && dx < -dp(46) && -dx > Math.abs(dy)) libraryScreen.openLibrary(0);
            screenGesture = 0;
        }
        return true;
    }

    private boolean contains(View view, float x, float y) {
        if (view == null || !view.isShown()) return false;
        android.graphics.Rect bounds = new android.graphics.Rect();
        return view.getGlobalVisibleRect(bounds) && bounds.contains((int) x, (int) y);
    }

    void applyArtworkColors(Bitmap art) {
        boolean hasArtwork = art != null && !art.isRecycled();
        ArtworkColors colors = artworkColors.get(art);
        if (colors == activeArtworkColors && hasArtwork == artBackdropVisible) return;
        activeArtworkColors = colors;
        artBackdropVisible = hasArtwork;
        if (navigation.page() == COLLECTION) {
            if (shellScreen.collectionStage != null) shellScreen.collectionStage.setBackground(null);
        } else if (navigation.page() == HOME && playerBackdrop != null) {
            playerBackdrop.setBackground(null);
        } else if (hasArtwork) shell.setBackground(colors.background());
        else shell.setBackgroundColor(palette.background);
        if (navigation.page() == COLLECTION && playbackScreen.miniDock != null) playbackScreen.styleMiniDock();
        if (navigation.page() != HOME) return;
        playerPalette = palette;
        if (playbackScreen.qualityView != null) playbackScreen.qualityView.setTextColor(palette.muted);
        if (playbackScreen.artistView != null) playbackScreen.artistView.setTextColor(palette.text);
        if (playbackScreen.progressView != null) tintSlider(playbackScreen.progressView, playerPalette);
        PlaybackDeck.styleModeButton(playbackScreen.repeatButton, playerPalette, playbackScreen.repeatMode != PlayerService.MODE_NORMAL);
        PlaybackDeck.styleModeButton(playbackScreen.shuffleButton, playerPalette, playbackScreen.shuffleEnabled);
    }

    private void layoutPlayerBackdrop() {
        if (playerBackdrop == null || playbackScreen.progressView == null) return;
        android.graphics.Rect timeline = new android.graphics.Rect();
        playbackScreen.progressView.getDrawingRect(timeline);
        shell.offsetDescendantRectToMyCoords(playbackScreen.progressView, timeline);
        playerBackdrop.setTranslationY(-shell.getPaddingTop());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) playerBackdrop.getLayoutParams();
        int height = Math.max(0, timeline.top);
        if (params.height != height) {
            params.height = height;
            playerBackdrop.setLayoutParams(params);
        }
    }

    TextView headerButton(LinearLayout parent, String symbol, String label, Runnable action) {
        TextView button = text(symbol, 22, Palette.ICON, false);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(label);
        parent.addView(button, new LinearLayout.LayoutParams(dp(48), dp(48)));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    String artworkKey(String albumKey, LibraryStore.Song song) {
        return albumKey + "|" + song.uri + "|" + song.modified;
    }

    void requestAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image, LibraryScreenController.CoverLoad load) {
        image.setTag(R.id.hifi_artwork_key, key);
        Bitmap cached = artworkLoader.full(key);
        if (cached != null) {
            displayCover(image, cached);
            return;
        }
        Bitmap thumbnail = artworkLoader.preview(key);
        if (thumbnail != null) {
            displayCover(image, thumbnail);
            if (load != LibraryScreenController.CoverLoad.FULL) return;
        }
        if (artworkLoader.missing(key)) {
            notifyCoverReady(image, null);
            return;
        }
        if (load == LibraryScreenController.CoverLoad.CACHED) return;
        deferredArtwork.add(new ArtworkRequest(key, song, albumArtUri, image, load));
    }

    void displayCover(ImageView image, Bitmap bitmap) {
        AlbumArtwork.show(image, bitmap);
        notifyCoverReady(image, bitmap);
    }

    @SuppressWarnings("unchecked")
    private void notifyCoverReady(ImageView image, Bitmap bitmap) {
        if (image.getTag() != null) {
            ((java.util.function.Consumer<Bitmap>) image.getTag()).accept(bitmap);
        }
    }

    void scheduleVisibleArtwork() {
        if (!activityVisible || root == null || deferredArtwork.isEmpty() || artworkPassScheduled) return;
        artworkPassScheduled = true;
        root.postOnAnimation(artworkPass);
    }

    private void cancelArtworkPass() {
        if (root != null) root.removeCallbacks(artworkPass);
        artworkPassScheduled = false;
    }

    private void loadVisibleArtwork() {
        if (artworkViewport == null || artworkViewport.getHeight() == 0 || deferredArtwork.isEmpty()) return;
        int[] position = new int[2];
        artworkViewport.getLocationOnScreen(position);
        int height = artworkViewport.getHeight();
        int margin = height / 4;
        int top = position[1] - margin;
        int bottom = position[1] + height + margin;
        for (int i = 0; i < deferredArtwork.size();) {
            ArtworkRequest request = deferredArtwork.get(i);
            if (!Objects.equals(request.image.getTag(R.id.hifi_artwork_key), request.key)
                    || !request.image.isAttachedToWindow()) { deferredArtwork.remove(i); continue; }
            if (request.image.getHeight() == 0) { i++; continue; }
            request.image.getLocationOnScreen(position);
            if (position[1] + request.image.getHeight() < top || position[1] > bottom) { i++; continue; }
            if (request.load == LibraryScreenController.CoverLoad.PREVIEW) {
                if (!showOrLoadPreview(request)) { i++; continue; }
                deferredArtwork.remove(i);
            } else {
                deferredArtwork.remove(i);
                startAlbumArtwork(request.key, request.song, request.albumArtUri, request.image);
            }
        }
    }

    private boolean showOrLoadPreview(ArtworkRequest request) {
        if (artworkLoader == null) return false;
        return artworkLoader.request(artworkLoader.source(request.key, request.song, request.albumArtUri), bitmap -> {
            if (isDestroyed() || isFinishing()) return;
            if (request.image.isAttachedToWindow()
                    && Objects.equals(request.image.getTag(R.id.hifi_artwork_key), request.key)) {
                if (bitmap != null) displayCover(request.image, bitmap);
                else notifyCoverReady(request.image, null);
            }
            scheduleVisibleArtwork();
        }, () -> request.image.isAttachedToWindow()
                && Objects.equals(request.image.getTag(R.id.hifi_artwork_key), request.key));
    }

    private List<LibraryStore.Song> collectionArtworkSongs(int section, int index) {
        int count = section == 0 ? libraryScreen.libraryIndex.titleSortedSongs.size()
                : section == 2 ? libraryScreen.libraryIndex.artistKeys.size() : libraryScreen.libraryIndex.albumKeys.size();
        if (index < 0 || index >= count) return java.util.Collections.emptyList();
        if (section == 2) {
            List<LibraryStore.Song> songs = libraryScreen.libraryIndex.artistCovers.get(libraryScreen.libraryIndex.artistKeys.get(index));
            return songs.subList(0, Math.min(4, songs.size()));
        }
        return java.util.Collections.singletonList(shellScreen.carouselSong(section, index));
    }

    private void addCollectionSources(List<CoverPreviewLoader.Source> list, HashSet<String> seen,
                                      int section, int index) {
        for (LibraryStore.Song song : collectionArtworkSongs(section, index)) {
            String album = LibraryIndex.albumKey(song);
            List<LibraryStore.Song> songs = libraryScreen.libraryIndex.albums.get(album);
            LibraryStore.Song source = songs == null || songs.isEmpty() ? song : songs.get(0);
            String key = artworkKey(album, source);
            if (seen.add(key)) list.add(artworkLoader.source(key, source, libraryScreen.libraryIndex.albumArtUris.get(album)));
        }
    }

    boolean collectionArtworkReady(int section, int index) {
        for (LibraryStore.Song song : collectionArtworkSongs(section, index)) {
            String album = LibraryIndex.albumKey(song);
            List<LibraryStore.Song> songs = libraryScreen.libraryIndex.albums.get(album);
            LibraryStore.Song source = songs == null || songs.isEmpty() ? song : songs.get(0);
            String key = artworkKey(album, source);
            if (artworkLoader.preview(key) == null && artworkLoader.full(key) == null
                    && !artworkLoader.missing(key)) return false;
        }
        return true;
    }

    void prepareCollectionArtwork(int section, int index, int direction) {
        if (artworkLoader == null || navigation.page() != COLLECTION || !activityVisible) return;
        ArrayList<CoverPreviewLoader.Source> targets = new ArrayList<>(), nearby = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        addCollectionSources(targets, seen, section, index);
        int forward = direction == 0 ? 1 : direction;
        addCollectionSources(nearby, seen, section, index + forward);
        addCollectionSources(nearby, seen, section, index - forward);
        addCollectionSources(nearby, seen, section, index + 2 * forward);
        artworkLoader.prepare(targets, nearby);
    }

    private void startAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image) {
        artworkLoader.load(key, song, albumArtUri, image);
    }

    static final class ArtworkRequest {
        final String key;
        final LibraryStore.Song song;
        final Uri albumArtUri;
        final ImageView image;
        final LibraryScreenController.CoverLoad load;
        ArtworkRequest(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image, LibraryScreenController.CoverLoad load) {
            this.key = key;
            this.song = song;
            this.albumArtUri = albumArtUri;
            this.image = image;
            this.load = load;
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == LIBRARY_PERMISSION) {
            boolean showScan = libraryScreen.openScanAfterAccess;
            libraryScreen.openScanAfterAccess = false;
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (showScan) libraryScreen.openLibraryScanDialog(true);
                else libraryScreen.loadLibrary();
            }
            render();
        } else if (requestCode == BLUETOOTH_PERMISSION) {
            if (networkScreen.hasBluetoothPermission()) networkScreen.refreshBluetoothDevices();
            if (playbackScreen.playerBinder != null) playbackScreen.playerBinder.refreshBluetoothRemote();
            if (navigation.page() == BLUETOOTH) render();
        } else if (requestCode == DISCOVERABLE_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                networkScreen.requestBluetoothDiscoverable(20);
            } else message(UiText.get(R.string.hifi_bluetooth_visibility_requires_nearby_devices_permission_f91cac));
        } else if (requestCode == WIFI_SCAN_PERMISSION && navigation.page() == WIFI) {
            networkScreen.loadWifiNetworks(true);
        }
    }

    void attachReorder(LinearLayout row, int index, java.util.function.BiConsumer<Integer, Integer> move) {
        TextView handle = text("≡", 23, Palette.ICON, false);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription(UiText.get(R.string.hifi_move_af45ec));
        row.addView(handle, new LinearLayout.LayoutParams(dp(38), dp(46)));
        attachReorderTarget(row, handle, index, move);
    }

    void attachReorderTarget(View target, View handle, int index,
                                     java.util.function.BiConsumer<Integer, Integer> move) {
        handle.setOnLongClickListener(v -> target.startDragAndDrop(null, new View.DragShadowBuilder(target), index, 0));
        target.setOnDragListener((v, event) -> {
            if (!(event.getLocalState() instanceof Integer from)) return false;
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_ENTERED) v.setAlpha(.68f);
            if (event.getAction() == android.view.DragEvent.ACTION_DRAG_EXITED
                    || event.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED) v.setAlpha(1f);
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                v.setAlpha(1f);
                if (!from.equals(index)) move.accept(from, index);
            }
            return true;
        });
    }

    private SettingsUi settingsUi() {
        if (settingsUi == null) settingsUi = new SettingsUi(this, palette, content);
        return settingsUi;
    }

    LinearLayout settingsGroup(String title) { return settingsUi().group(title); }

    TextView settingsRow(LinearLayout group, String title, String value, int icon, Runnable open) {
        return settingsUi().row(group, title, value, icon, open);
    }

    void tintSlider(SeekBar slider) {
        tintSlider(slider, palette);
    }

    void tintSlider(SeekBar slider, Palette colors) {
        android.content.res.ColorStateList accent = android.content.res.ColorStateList.valueOf(colors.accent);
        slider.setProgressTintList(accent);
        slider.setThumbTintList(accent);
    }

    Drawable dividerBackground() {
        android.graphics.drawable.LayerDrawable line = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{new ColorDrawable(palette.line)});
        line.setLayerHeight(0, dp(1));
        line.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
        return line;
    }

    void deviceRow(String title, String detail, Runnable onClick) {
        deviceRow(content, title, detail, onClick);
    }

    void deviceRow(LinearLayout parent, String title, String detail, Runnable onClick) {
        deviceRow(parent, title, detail, null, null, onClick);
    }

    void deviceRow(LinearLayout parent, String title, String detail, Drawable icon, View trailing,
                           Runnable onClick) {
        settingsUi().deviceRow(parent, title, detail, icon, trailing, onClick, isSettingsPage());
    }

    void openDeviceSettings(String action) {
        try {
            startActivity(new Intent(action).setPackage("com.android.settings"));
        } catch (Exception e) {
            message(UiText.get(R.string.hifi_could_not_open_this_settings_section_f948a0));
        }
    }

    void openExternalMediaSettings() {
        ComponentName component = new ComponentName(this, ExternalMediaListener.class);
        Intent settings = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .setPackage("com.android.settings")
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString());
        try {
            startActivity(settings);
        } catch (android.content.ActivityNotFoundException ignored) {
            openDeviceSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        }
    }

    private boolean isSettingsPage() {
        return navigation.page() == QUICK || navigation.page() == DISPLAY || navigation.page() == STORAGE || navigation.page() == BATTERY || navigation.page() == PHONE_CONTROL
                || navigation.page() == WHEEL_LIGHT || navigation.page() == USB_STORAGE || navigation.page() == APP_SETTINGS || navigation.page() == EXTERNAL_PLAYERS
                || navigation.page() == AUDIO || navigation.page() == PEQ || navigation.page() == WIFI || navigation.page() == BLUETOOTH;
    }

    private boolean hasBackHeader() {
        return isSettingsPage() || (navigation.page() == LIBRARY && libraryScreen.libraryMode >= 0);
    }

    boolean isSettingsMenu() {
        return isSettingsPage() || shellScreen.menuOverlay != null;
    }

    void backHeader(String heading) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), 0, dp(20), 0);
        boolean libraryHeader = navigation.page() == LIBRARY;
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, libraryHeader ? dp(HEADER_ROW_HEIGHT_DP) : -2);
        rowLp.topMargin = 0;
        rowLp.bottomMargin = dp(libraryHeader ? 4 : 10);
        root.addView(row, 0, rowLp);
        boolean settings = isSettingsPage();
        addHeaderIcon(row, LibraryIconView.CHEVRON_LEFT, UiText.get(R.string.hifi_back_1a9fb1), this::onBackPressed);
        TextView title = text(heading, 20, palette.text, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1);
        titleLp.leftMargin = dp(6);
        titleLp.rightMargin = dp(6);
        title.setGravity(Gravity.CENTER);
        row.addView(title, titleLp);
        if (libraryHeader) {
            View search = addHeaderIcon(row, libraryScreen.librarySearchOpen ? LibraryIconView.CLOSE : LibraryIconView.SEARCH,
                    libraryScreen.librarySearchOpen ? UiText.get(R.string.hifi_close_search_28b28d) : UiText.get(R.string.hifi_search_library_d844f2), libraryScreen::toggleLibrarySearch);
            search.setSelected(libraryScreen.librarySearchOpen);
        } else {
            row.addView(new View(this), new LinearLayout.LayoutParams(dp(HEADER_BUTTON_SIZE_DP), dp(HEADER_BUTTON_SIZE_DP)));
        }
    }

    View addHeaderIcon(LinearLayout header, int kind, String label, Runnable action) {
        return addHeaderIcon(header, kind, label, false, action);
    }

    private LibraryIconView menuIcon(int kind) {
        LibraryIconView icon = new LibraryIconView(this, kind, Palette.ICON, true);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    LinearLayout.LayoutParams menuIconSize() {
        return new LinearLayout.LayoutParams(dp(MENU_ICON_SIZE_DP), dp(MENU_ICON_SIZE_DP));
    }

    View addHeaderIcon(LinearLayout header, int kind, String label, boolean outlined, Runnable action) {
        FrameLayout button = new FrameLayout(this);
        LibraryIconView icon = outlined ? menuIcon(kind) : new LibraryIconView(this, kind, Palette.ICON);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = dp(outlined ? MENU_ICON_SIZE_DP : 24);
        button.addView(icon, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        addHeaderAction(header, button, label, action);
        return button;
    }

    private void addHeaderAction(LinearLayout header, View button, String label, Runnable action) {
        button.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        header.addView(button, new LinearLayout.LayoutParams(dp(HEADER_BUTTON_SIZE_DP), dp(HEADER_BUTTON_SIZE_DP)));
        button.setContentDescription(label);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
    }

    TextView action(LinearLayout parent, String label, Runnable onClick, boolean accent, int widthDp, int topDp) {
        TextView button = text(label, widthDp > 0 && widthDp < 70 ? 18 : 13,
                accent ? palette.background : palette.text, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(accent ? palette.accent : palette.panel, accent ? 23 : 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(widthDp < 0 ? -1 : dp(widthDp), dp(widthDp > 0 && widthDp < 70 ? widthDp : 48));
        lp.topMargin = dp(topDp);
        lp.rightMargin = dp(6);
        parent.addView(button, lp);
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    TextView addText(LinearLayout parent, String value, int sp, int color, boolean bold, int topDp, int bottomDp) {
        TextView view = text(value, sp, color, bold);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        parent.addView(view, lp);
        return view;
    }

    void setTextIfChanged(TextView view, String value) {
        value = UiText.metadataLabel(value);
        if (view != null && !value.contentEquals(view.getText())) view.setText(value);
    }

    TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(UiText.metadataLabel(value));
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_LYRICS_FOLDER) {
            playbackScreen.onLyricsFolderResult(resultCode == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if (requestCode == PICK_FOLDER) {
            libraryScreen.openScanAfterAccess = false;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            libraryScreen.treeUri = data.getData();
            try { getContentResolver().takePersistableUriPermission(libraryScreen.treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (Exception e) { message(UiText.get(R.string.hifi_folder_access_was_not_saved_deade4)); }
            prefs.edit().putString("tree", libraryScreen.treeUri.toString()).apply();
            libraryScreen.currentFolder = DocumentsContract.buildDocumentUriUsingTree(libraryScreen.treeUri,
                    DocumentsContract.getTreeDocumentId(libraryScreen.treeUri));
            libraryScreen.folderStack.clear();
            libraryScreen.subfolderName = "";
            libraryScreen.filesShown = 100;
            libraryScreen.openLibrary(LibraryScreenController.LIBRARY_FOLDERS);
            if (libraryScreen.hasFolderAccess()) libraryScreen.openLibraryScanDialog(false);
        }
    }

    void message(String value) { android.widget.Toast.makeText(this, value, android.widget.Toast.LENGTH_SHORT).show(); }

}
