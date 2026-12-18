package dev.hificontrol.n6launcher;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.service.media.MediaBrowserService;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.IBinder;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

public final class MainActivity extends Activity {
    private static final int HEADER_BUTTON_SIZE_DP = 48;
    private static final int MENU_ICON_SIZE_DP = 22;
    private static final int HEADER_ROW_HEIGHT_DP = 48;
    private static final int CAYIN_CONTENT_STATUS_BAR_DP = 48;
    private static final int PICK_FOLDER = 101;
    private static final int ALBUM_ARTWORK_WORKERS = 4;
    private static final int PREVIEW_COVER_EDGE = CoverDecoder.PREVIEW_EDGE;
    private static final int PREVIEW_COVER_CACHE_BYTES = 24 * 1024 * 1024;
    private static final String MINI_PLAYER_SOURCE = "mini_player_source";
    private static final int LIBRARY_PERMISSION = 102, BLUETOOTH_PERMISSION = 103, WIFI_SCAN_PERMISSION = 104, DISCOVERABLE_PERMISSION = 105;
    private static final int HOME = 0, COLLECTION = 1, APPS = 3, QUICK = 4, LIBRARY = 5, AUDIO = 6, PEQ = 7, WIFI = 8, BLUETOOTH = 9, QUEUE = 10, APP_SETTINGS = 11, EXTERNAL_PLAYERS = 14;
    private static final int DISPLAY = 15, STORAGE = 16, BATTERY = 17, PHONE_CONTROL = 18, WHEEL_LIGHT = 19, USB_STORAGE = 20;
    private static final String DAC_KEY = "vendor.audio.hiby.hw.R2R_mode";
    private static final String GAIN_KEY = "vendor.audio.hiby.hw.gain";
    private static final String[] DAC_VALUES = {"pcm", "dsd", "auto"};
    private static String[] dacLabels() { return new String[] {"R-2R", "1 Bit", UiText.get(R.string.hifi_auto_8dca2f)}; }
    private static final String[] GAIN_VALUES = {"low", "middle", "high"}, GAIN_LABELS = {"LdB", "MdB", "HdB"};
    private static final int LIBRARY_FOLDERS = 3, LIBRARY_FAVORITES = 4, LIBRARY_PLAYLISTS = 5, LIBRARY_HI_RES = 6, LIBRARY_MY = 7;
    private boolean libraryHiResOnly;
    private static final String LIBRARY_SCAN_SETUP = "library_scan_setup";
    private static final int SCAN_OFFER_PENDING = 0, SCAN_DEFERRED = 1, SCAN_ENABLED = 2;
    private static final int MEDIA_SCAN_WORKERS = 4;
    public static final String EXTRA_START_PAGE = "dev.hificontrol.n6launcher.START_PAGE";
    public static final String START_APPS = "apps";
    static final String START_PLAYER = "player";
    static final String START_WIFI = "wifi", START_BLUETOOTH = "bluetooth", START_PEQ = "peq";
    private final ExecutorService externalArtworkExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService albumArtworkExecutor = Executors.newFixedThreadPool(ALBUM_ARTWORK_WORKERS);
    private final LruCache<String, Bitmap> albumArtwork = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private final LruCache<String, Bitmap> previewArtwork = new LruCache<String, Bitmap>(PREVIEW_COVER_CACHE_BYTES) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private CoverPreviewLoader previewLoader;
    private Runnable collectionArtworkReady;
    private final HashMap<String, ArrayList<ImageView>> albumArtworkPending = new HashMap<>();
    private final HashSet<String> missingAlbumArtwork = new HashSet<>();
    private final ArrayList<ArtworkRequest> deferredArtwork = new ArrayList<>();
    private boolean artworkPassScheduled;
    private final Runnable artworkPass = () -> {
        artworkPassScheduled = false;
        loadVisibleArtwork();
    };
    private final ExecutorService libraryExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService qualityExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService mediaCacheExecutor = Executors.newFixedThreadPool(MEDIA_SCAN_WORKERS);
    private final ExecutorService helperExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean activityVisible;
    private final Runnable volumeRefresh = new Runnable() {
        @Override public void run() {
            if (!shouldRefreshVolume()) return;
            updateVolumeControls();
            uiHandler.postDelayed(this, 250);
        }
    };
    private final ArrayDeque<FolderPosition> folderStack = new ArrayDeque<>();
    private String subfolderName = "";
    private final ArrayList<FileEntry> entries = new ArrayList<>();
    private SharedPreferences prefs;
    private SavedMusicStore savedMusic;
    private long selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
    private ImageView favoriteButton;
    private String favoriteStateUri;
    private boolean currentFavorite;
    private final Palette palette = Palette.GRAPHITE;
    private FrameLayout miniPlayerArea;
    private int fullStatusInset;
    private View miniDock;
    private Palette playerPalette;
    private final ArtworkColors.Cache artworkColors = new ArtworkColors.Cache();
    private ArtworkColors activeArtworkColors;
    private LinearLayout collectionStage;
    private View collectionCarousel;
    private int libraryCategoryScrollX;
    private View playerQueueButton;
    private View queueEditButton;
    private TextView playerSourceTitle;
    private static String[] categoryNames() { return new String[] {UiText.get(R.string.hifi_tracks_042185), UiText.get(R.string.hifi_albums_90c141), UiText.get(R.string.hifi_artists_edcf9d), UiText.get(R.string.hifi_folders_3005c1), UiText.get(R.string.hifi_favorites_e4c1d0), UiText.get(R.string.hifi_playlists_2efea0), "Hi-Res", UiText.get(R.string.hifi_my_music_2a3b5f)}; }
    private static final String CATEGORY_ORDER = "library_category_order";
    private static final String LIBRARY_SORT = "library_sort";
    private static final String APP_ORDER = "app_order";
    private static final String PLAY_STORE_PIN = "play_store_pinned";
    private static final String PINNED_APP = "pinned_app";
    private static final String PLAY_STORE = "com.android.vending";
    private final LinkedHashMap<String, SavedMusicStore.Track> chosenTracks = new LinkedHashMap<>();
    private boolean selectingTracks, editingQueue, editingSaved, editingApps;
    private TextView selectedTrackCount;
    private TextView quickWifi, quickBluetooth, quickPeq, drawerPeq, drawerDac, quickAudio;
    private TextView wheelSummary, wheelModeView;
    private int wheelSystemMode = WheelIndicator.UNKNOWN;
    private boolean wheelBusy, wheelReading;
    private final BroadcastReceiver wheelWakeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (prefs.getInt(WheelIndicator.MODE_KEY, WheelIndicator.UNKNOWN) == WheelIndicator.FIXED)
                restoreWheelIndicator();
        }
    };
    private TextView storageSummary, usbStorageSummary, batterySummary;
    private String usbStorageState = "unknown", usbStorageError = "";
    private boolean usbStorageBusy, usbStorageChecking;
    private String usbMode = "unknown", usbPort = "unknown", usbControlError = "";
    private boolean usbDebugEnabled, usbControlBusy, usbControlChecking;
    private BatterySettingsContent batteryContent;
    private DeviceStatus.Battery batteryStatus = new DeviceStatus.Battery(null);
    private final BroadcastReceiver deviceBatteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            batteryStatus = new DeviceStatus.Battery(intent);
            refreshBatteryViews();
        }
    };
    private final BroadcastReceiver deviceStorageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            scheduleAutomaticLibraryRefresh();
            if (page == STORAGE || page == USB_STORAGE) renderPreservingScroll();
            else refreshStorageSummary();
        }
    };
    private boolean automaticLibraryReloadPending;
    private final Runnable automaticLibraryRefresh = () -> {
        if (isFinishing() || isDestroyed() || usingLocalLibrary() || !hasLibraryPermission()) return;
        if (this.libraryLoading) automaticLibraryReloadPending = true;
        else loadLibrary();
    };
    private final android.database.ContentObserver mediaLibraryObserver = new android.database.ContentObserver(uiHandler) {
        @Override public void onChange(boolean selfChange) { scheduleAutomaticLibraryRefresh(); }
    };

    private void scheduleAutomaticLibraryRefresh() {
        if (usingLocalLibrary()) return;
        uiHandler.removeCallbacks(automaticLibraryRefresh);
        uiHandler.postDelayed(automaticLibraryRefresh, 750);
    }
    private final android.database.ContentObserver quickPeqObserver = new android.database.ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { refreshQuickControls(); }
    };
    private final BroadcastReceiver quickWifiReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            refreshQuickControls();
            if (page == QUICK && WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(intent.getAction()))
                refreshNetworkSummary();
        }
    };
    private int trackBitrate;
    private float gestureX, gestureY;
    private int screenGesture;
    private boolean gestureCaptured;
    private boolean artBackdropVisible;
    private View playerBackdrop;
    private LinearLayout root, content;
    private SettingsUi settingsUi;
    private ScrollView scrollView;
    private View artworkViewport;
    private TextView titleView, artistView, albumView, miniTitle, timeView, durationView, qualityView, hiResBadge;
    private TextView volumeValueView;
    private SeekBar volumeView;
    private PopupWindow compactVolumePopup;
    private TextView compactVolumeLabel;
    private SeekBar compactVolumeSlider;
    private final Runnable hideCompactVolume = () -> {
        if (compactVolumePopup != null) compactVolumePopup.dismiss();
    };
    private TransportButton playButton, miniPreviousButton, miniPlayButton, miniNextButton;
    private ExternalMediaSessions externalMedia;
    private PlaybackSourcesContent externalPlayerList;
    private List<ResolveInfo> externalLauncherApps = Collections.emptyList();
    private final Set<String> declaredPlayerPackages = new HashSet<>();
    private final LinkedHashMap<String, String> displayedExternalPlayers = new LinkedHashMap<>();
    private ExternalMediaSessions.Session externalSession;
    private String preferredMiniPlayer;
    private String preferredMiniPlayerLabel;
    private String displayedMiniPlayer;
    private boolean localPlayerScreen;
    private TextView externalSource;
    private Uri externalArtworkUri;
    private Bitmap externalArtwork;
    private TransportButton externalPrevious, externalNext;
    private final Runnable externalProgress = new Runnable() {
        @Override public void run() {
            if (!shouldRefreshExternalProgress()) return;
            updateExternalProgress();
            uiHandler.postDelayed(this, 500);
        }
    };
    private boolean localStarting;
    private final Runnable finishLocalStart = () -> {
        localStarting = false;
        selectPlaybackSource();
    };
    private PlayerSideButton repeatButton, shuffleButton;
    private SeekBar progressView;
    private RecordArtwork artworkView;
    private Uri treeUri, currentFolder;
    private Bitmap artBitmap;
    private int page = COLLECTION;
    private int playerReturnPage = COLLECTION;
    private int playerReturnScroll;
    private int menuDestination = -1;
    private final java.util.ArrayDeque<Integer> settingsParents = new java.util.ArrayDeque<>();
    private FrameLayout shell, menuOverlay;
    private String featuredAlbum, featuredArtist, featuredTrackUri;
    private String followedTrackUri = "";
    private java.util.function.IntConsumer collectionSelector;
    private int collectionMode = 1;
    private boolean collectionSliderDragging;
    private boolean groupOpenedFromCollection;
    private final HashSet<String> expandedArtistAlbums = new HashSet<>();
    private ImageView miniArtwork;
    private boolean miniShowsExternalArtwork;
    private TextView miniArtist;
    private android.widget.ProgressBar miniProgress;
    private boolean openedFromLauncherApps;
    private boolean audioOpenedFromPlayer;
    private int filesShown = 100;
    private int libraryShown = 100;
    private int indexArtistsShown = 24;
    private int libraryMode;
    private int selectedPeqBand;
    private ArrayList<WifiBridge.Network> wifiNetworks = new ArrayList<>();
    private String wifiConnected = "", wifiError = "";
    private boolean wifiLoading;
    private final LinkedHashMap<String, BluetoothDevice> bluetoothDevices = new LinkedHashMap<>();
    private boolean bluetoothScanning, bluetoothSinkMode;
    private String selectedGroup;
    private final ArrayDeque<TrackLocationReturn> trackLocationHistory = new ArrayDeque<>();
    private String revealedTrackUri;
    private boolean revealTrackPending;
    private boolean artistOpenedFromIndex;
    private int indexArtistScrollY;
    private String librarySearchQuery = "";
    private boolean librarySearchOpen, focusLibrarySearch;
    private int librarySearchOriginY, librarySearchLimit = 30;
    private LibrarySearchReturn librarySearchReturn;
    private LinearLayout librarySearchResults;
    private EditText librarySearchInput;
    private final Runnable refreshLibrarySearch = () -> {
        updateLibrarySearchResults();
        if (scrollView != null) scrollView.scrollTo(0, 0);
    };
    private TrackResultsContent trackResultsContainer;
    private LinearLayout indexArtistsContainer;
    private LinearLayout libraryGroupsContainer;
    private List<String> libraryGroupKeys = Collections.emptyList();
    private int libraryGroupsShown;
    private LibraryIndex libraryIndex = new LibraryIndex(new ArrayList<>(), new HashMap<>());
    private boolean libraryLoading, libraryLoaded;
    private boolean scanRunning;
    private int scanProgress;
    private Dialog firstLibraryScanDialog;
    private Dialog scanDialog;
    private TextView scanDialogStatus;
    private android.widget.ProgressBar scanDialogProgress;
    private View scanDialogDone;
    private boolean scanDialogAwaitingLibrary;
    private boolean scanDialogForMediaStore, scanDialogFinished, mediaScanRequested, mediaScanRunning;
    private boolean openScanAfterAccess;
    private int mediaScanDone, mediaScanTotal;
    private int qualityDone, qualityTotal;
    private Future<?> qualityTask;
    private final ArrayList<Future<?>> mediaCacheTasks = new ArrayList<>();
    private final ArrayList<CancellationSignal> mediaCacheSignals = new ArrayList<>();
    private CancellationSignal mediaCacheCancellation;
    private TextView librarySummaryView;
    private String scanError = "";
    private LibraryDatabase libraryDatabase;
    private ArtworkDatabase artworkDatabase;
    private TrackMetadataStore metadataStore;
    private String trackTitle = UiText.get(R.string.hifi_nothing_playing_449c4b), trackArtist = "", trackAlbum = "";
    private String trackUri = "", trackError = "";
    private String fileQuality = UiText.get(R.string.hifi_no_file_selected_698489);
    private boolean playing;
    private String selectedOutputName = UiText.get(R.string.hifi_this_player_3fde8d);
    private int remoteOutputVolume = -1;
    private boolean selectedOutputRemote;
    private TextView queuePositionView;
    private int position, duration, queueSize, queueIndex = -1;
    private int repeatMode, heldSeekDirection;
    private ExternalMediaSessions.Session heldSeekSession;
    private boolean shuffleEnabled, remainingTime;
    private final Runnable heldSeek = new Runnable() {
        @Override public void run() {
            if (heldSeekDirection == 0 || !activityVisible) return;
            if (heldSeekSession != null) {
                if (heldSeekSession != externalSession) {
                    stopHeldSeek();
                    return;
                }
                heldSeekSession.seek(Math.max(0, heldSeekSession.position() + heldSeekDirection * 5000));
            } else {
                Intent command = new Intent(MainActivity.this, PlayerService.class).setAction(PlayerService.SEEK_BY);
                command.putExtra(PlayerService.POSITION, heldSeekDirection * 5000);
                startService(command);
            }
            uiHandler.postDelayed(this, 250);
        }
    };
    private boolean scrubbing;
    private QueueListContent queueList;
    private QueueHeaderContent queueHeader;
    private int queueScrollPosition = -1, queueScrollOffset;
    private long queueRevision;
    private PlayerService.LocalBinder playerBinder;
    private boolean bindingStarted;
    private final ServiceConnection playerConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            playerBinder = (PlayerService.LocalBinder) service;
            playerBinder.requestState();
            if (page == QUEUE) render();
        }
        @Override public void onServiceDisconnected(ComponentName name) { playerBinder = null; }
    };
    private final BroadcastReceiver remoteSavedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            favoriteStateUri = "";
            updateFavoriteButton();
            if (page == LIBRARY && (libraryMode == LIBRARY_PLAYLISTS || libraryMode == LIBRARY_FAVORITES))
                renderPreservingScroll();
        }
    };
    private long playbackStateVersion = -1;
    private final BroadcastReceiver playerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            long version = intent.getLongExtra("state_version", -1);
            if (PlayerService.PROGRESS.equals(intent.getAction())) {
                if (playbackStateVersion != version || version < 0) return;
                position = intent.getIntExtra("position", position);
                if (externalSource == null && (miniTitle == null || !hasExternalMiniPlayer())) {
                    updateLocalProgress();
                }
                return;
            }
            playbackStateVersion = version;
            trackTitle = intent.getStringExtra("title");
            trackArtist = intent.getStringExtra("artist");
            trackAlbum = intent.getStringExtra("album");
            String previousTrackUri = trackUri;
            trackUri = intent.getStringExtra("uri");
            trackError = intent.getStringExtra("error");
            fileQuality = UiText.qualityLabel(intent.getStringExtra("quality"));
            selectedOutputRemote = intent.getBooleanExtra("output_remote", false);
            trackBitrate = intent.getIntExtra("bitrate", 0);
            playing = intent.getBooleanExtra("playing", false);
            int reportedVolume = intent.getIntExtra("output_volume", -1);
            if (reportedVolume >= 0) {
                remoteOutputVolume = reportedVolume;
                if (compactVolumeSlider != null && !compactVolumeSlider.isPressed()
                        && selectedOutputRemote) {
                    compactVolumeSlider.setProgress(reportedVolume);
                    compactVolumeLabel.setText(UiText.get(R.string.hifi_output_volume_0d7b5b) + reportedVolume + " / 100");
                }
            }
            String output = intent.getStringExtra("output_name");
            if (output != null && !output.equals(selectedOutputName)) {
                selectedOutputName = output;
                if (playerSourceTitle != null) playerSourceTitle.setText(output);
            }
            position = intent.getIntExtra("position", 0);
            duration = intent.getIntExtra("duration", 0);
            queueRevision = intent.getLongExtra("queue_revision", 0);
            queueSize = intent.getIntExtra("queue_size", 0);
            queueIndex = intent.getIntExtra("queue_index", -1);
            repeatMode = intent.getIntExtra(PlayerService.MODE, PlayerService.MODE_NORMAL);
            shuffleEnabled = intent.getBooleanExtra(PlayerService.SHUFFLE, false);
            if (trackUri == null) trackUri = "";
            if (trackUri.isEmpty()) {
                trackTitle = UiText.get(R.string.hifi_nothing_playing_449c4b);
                trackArtist = "";
            } else {
                trackTitle = LibraryStore.titleOrFallback(Uri.parse(trackUri), trackTitle);
                if (trackArtist == null) trackArtist = "";
            }
            if (trackAlbum == null) trackAlbum = "";
            if (trackError == null) trackError = "";
            if (fileQuality == null || fileQuality.isEmpty()) fileQuality = UiText.get(R.string.hifi_file_format_unknown_229fa6);
            if (!trackUri.equals(previousTrackUri)) followedTrackUri = "";
            if (localStarting && (playing || !trackError.isEmpty())) {
                localStarting = false;
                uiHandler.removeCallbacks(finishLocalStart);
            }
            updateLocalArtwork();
            followTrackAlbum();
            selectPlaybackSource();
            if (page == QUEUE) updateQueue();
        }
    };
    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!hasBluetoothPermission()) return;
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (device != null) bluetoothDevices.put(device.getAddress(), device);
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                refreshBluetoothDevices();
                if (page == BLUETOOTH) render();
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                bluetoothScanning = false;
                if (page == BLUETOOTH) render();
            } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                if (page == BLUETOOTH) render();
                else refreshQuickControls();
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        if (!prefs.contains(LIBRARY_SCAN_SETUP)) {
            int initialScanState = prefs.getAll().isEmpty() ? SCAN_OFFER_PENDING : SCAN_ENABLED;
            prefs.edit().putInt(LIBRARY_SCAN_SETUP, initialScanState).apply();
        }
        if (hasWheelIndicator()) MusicLockWake.register(this);
        preferredMiniPlayer = prefs.getString(MINI_PLAYER_SOURCE, "");
        updatePreferredMiniPlayerLabel();
        externalMedia = new ExternalMediaSessions(this, uiHandler, this::selectPlaybackSource);
        savedMusic = new SavedMusicStore(getApplicationContext());
        remainingTime = prefs.getBoolean("remaining_time", false);
        collectionMode = Math.max(0, Math.min(2, prefs.getInt("collection_mode", 1)));
        libraryDatabase = LibraryDatabase.get(this);
        artworkDatabase = ArtworkDatabase.get(this);
        previewLoader = new CoverPreviewLoader(uiHandler, previewArtwork, albumArtwork,
                missingAlbumArtwork::contains, (key, bitmap) -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (bitmap == null) missingAlbumArtwork.add(key);
                    scheduleVisibleArtwork();
                    if (activityVisible && collectionArtworkReady != null) collectionArtworkReady.run();
                });
        metadataStore = new TrackMetadataStore(this, libraryDatabase, artworkDatabase);
        String saved = prefs.getString("tree", null);
        if (saved != null) {
            treeUri = Uri.parse(saved);
            currentFolder = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
        }
        registerReceiver(remoteSavedReceiver, new IntentFilter(RemoteLibrary.SAVED_CHANGED));
        IntentFilter bluetoothEvents = new IntentFilter();
        bluetoothEvents.addAction(BluetoothDevice.ACTION_FOUND);
        bluetoothEvents.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        bluetoothEvents.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        bluetoothEvents.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        registerReceiver(bluetoothReceiver, bluetoothEvents);
        IntentFilter wifiEvents = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        wifiEvents.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        registerReceiver(quickWifiReceiver, wifiEvents);
        Intent currentBattery = registerReceiver(deviceBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        batteryStatus = new DeviceStatus.Battery(currentBattery);
        IntentFilter storageEvents = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        storageEvents.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        storageEvents.addAction(Intent.ACTION_MEDIA_REMOVED);
        storageEvents.addAction(Intent.ACTION_MEDIA_EJECT);
        storageEvents.addDataScheme("file");
        registerReceiver(deviceStorageReceiver, storageEvents);
        getContentResolver().registerContentObserver(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaLibraryObserver);
        if (hasWheelIndicator()) {
            registerReceiver(wheelWakeReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
            restoreWheelIndicator();
        }
        getContentResolver().registerContentObserver(CayinPeq.enabledUri(), false, quickPeqObserver);
        String startPage = getIntent().getStringExtra(EXTRA_START_PAGE);
        openedFromLauncherApps = START_APPS.equals(startPage);
        localPlayerScreen = START_PLAYER.equals(startPage);
        page = Intent.ACTION_APPLICATION_PREFERENCES.equals(getIntent().getAction())
                ? QUICK : pageForIntent(startPage);
        loadLibrary();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        activityVisible = true;
        offerFirstLibraryScan();
        if (!scanRunning && (!libraryLoaded || (!usingLocalLibrary() && libraryIndex.songs.isEmpty()))) {
            loadLibrary();
        }
        scheduleVolumeRefresh();
        refreshQuickControls();
        scheduleVisibleArtwork();
        updatePreferredMiniPlayerLabel();
        if (page == EXTERNAL_PLAYERS) showExternalPlayersAfterResume();
        if (page == QUICK) {
            refreshStorageSummary();
            refreshNetworkSummary();
            refreshUsbStorageStatus();
        } else if (page == USB_STORAGE) {
            refreshUsbStorageStatus();
            refreshUsbControlStatus();
        }
        else if (page == STORAGE) renderPreservingScroll();
        else if (page == BLUETOOTH) {
            refreshBluetoothDevices();
            loadBluetoothMode();
        }
        externalMedia.refresh();
    }

    @Override protected void onPause() {
        activityVisible = false;
        collectionSliderDragging = false;
        cancelArtworkPass();
        uiHandler.removeCallbacks(externalProgress);
        uiHandler.removeCallbacks(volumeRefresh);
        uiHandler.removeCallbacks(hideCompactVolume);
        if (compactVolumePopup != null) compactVolumePopup.dismiss();
        stopHeldSeek();
        super.onPause();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (selectedOutputRemote && playerBinder != null) {
                    int current = Math.max(0, remoteOutputVolume);
                    int next = Math.max(0, Math.min(100, current +
                            (key == KeyEvent.KEYCODE_VOLUME_UP ? 2 : -2)));
                    remoteOutputVolume = next;
                    playerBinder.setOutputVolume(next);
                } else {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            key == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
                    updateVolumeControls();
                }
                showCompactVolume();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter playbackEvents = new IntentFilter(PlayerService.STATE);
        playbackEvents.addAction(PlayerService.PROGRESS);
        registerReceiver(playerReceiver, playbackEvents);
        bindingStarted = bindService(new Intent(this, PlayerService.class), playerConnection, BIND_AUTO_CREATE);
    }

    @Override protected void onStop() {
        externalMedia.stop();
        if (bindingStarted) {
            unbindService(playerConnection);
            bindingStarted = false;
            playerBinder = null;
        }
        unregisterReceiver(playerReceiver);
        playbackStateVersion = -1;
        super.onStop();
    }

    @Override public void onDestroy() {
        Dialog firstScan = firstLibraryScanDialog;
        firstLibraryScanDialog = null;
        if (firstScan != null) firstScan.dismiss();
        if (scanDialog != null) scanDialog.dismiss();
        cancelMediaCacheFill();
        uiHandler.removeCallbacks(finishLocalStart);
        uiHandler.removeCallbacks(externalProgress);
        unregisterReceiver(remoteSavedReceiver);
        unregisterReceiver(bluetoothReceiver);
        unregisterReceiver(quickWifiReceiver);
        unregisterReceiver(deviceBatteryReceiver);
        unregisterReceiver(deviceStorageReceiver);
        uiHandler.removeCallbacks(automaticLibraryRefresh);
        getContentResolver().unregisterContentObserver(mediaLibraryObserver);
        if (hasWheelIndicator()) unregisterReceiver(wheelWakeReceiver);
        getContentResolver().unregisterContentObserver(quickPeqObserver);
        externalArtworkExecutor.shutdownNow();
        albumArtworkExecutor.shutdownNow();
        if (previewLoader != null) previewLoader.close();
        libraryExecutor.shutdownNow();
        scanExecutor.shutdownNow();
        qualityExecutor.shutdownNow();
        mediaCacheExecutor.shutdownNow();
        helperExecutor.shutdownNow();
        savedMusic.close();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (menuOverlay != null) {
            closeMainMenu();
            return;
        }
        if (page == LIBRARY && (selectingTracks || editingSaved)) {
            leaveLibraryEdit();
            renderPreservingScroll();
            return;
        }
        if (page == QUEUE && editingQueue) {
            toggleQueueEditing();
            return;
        }
        if (page == APPS && editingApps) {
            editingApps = false;
            render();
            return;
        }
        if (page == LIBRARY && librarySearchOpen) {
            closeLibrarySearch();
            render();
            ScrollView restored = scrollView;
            if (restored != null) restored.post(() -> restored.scrollTo(0, librarySearchOriginY));
            return;
        }
        if (page == LIBRARY && !trackLocationHistory.isEmpty()) {
            trackLocationHistory.pop().restore();
            return;
        }
        if (page == APPS && openedFromLauncherApps) {
            finish();
            return;
        }
        if (!settingsParents.isEmpty()) {
            int parent = settingsParents.pop();
            page = parent;
            render();
        } else if (page == menuDestination) {
            menuDestination = -1;
            openPage(COLLECTION);
            showMainMenu();
        } else if (page == QUEUE) {
            page = HOME;
            render();
        } else if (page == APP_SETTINGS) {
            page = APPS;
            render();
        } else if (page == HOME) {
            closePlayer();
        } else if (page == AUDIO && audioOpenedFromPlayer) {
            audioOpenedFromPlayer = false;
            page = HOME;
            render();
        } else if (page == AUDIO || page == WIFI || page == BLUETOOTH || page == PEQ
                || page == BATTERY || page == STORAGE || page == USB_STORAGE
                || page == DISPLAY || page == PHONE_CONTROL || page == WHEEL_LIGHT) {
            page = QUICK;
            render();
        } else if (page == LIBRARY && libraryMode == LIBRARY_PLAYLISTS
                && selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
            render();
        } else if (page == LIBRARY && selectedGroup != null) {
            expandedArtistAlbums.clear();
            selectedGroup = null;
            if (librarySearchReturn != null) {
                restoreLibrarySearch();
                return;
            }
            if (groupOpenedFromCollection) {
                groupOpenedFromCollection = false;
                openPage(COLLECTION);
                return;
            }
            if (artistOpenedFromIndex) {
                libraryMode = -1;
                artistOpenedFromIndex = false;
                render();
                if (scrollView != null) scrollView.post(() -> scrollView.scrollTo(0, indexArtistScrollY));
                return;
            }
            libraryShown = libraryMode == 1 ? 24 : 30;
            render();
        } else if (page == LIBRARY && libraryMode == LIBRARY_FOLDERS && !folderStack.isEmpty()) {
            FolderPosition parent = folderStack.pop();
            currentFolder = parent.uri;
            subfolderName = parent.name;
            filesShown = parent.visible;
            render();
            ScrollView restored = scrollView;
            if (restored != null) restored.post(() -> restored.scrollTo(0, parent.scrollY));
        } else if (page == LIBRARY && (libraryMode == LIBRARY_FAVORITES || libraryMode == LIBRARY_PLAYLISTS)) {
            openLibrary(LIBRARY_MY);
        } else if (page == LIBRARY && libraryMode >= 0) {
            openPage(COLLECTION);
        } else if (page == LIBRARY) {
            page = COLLECTION;
            render();
        } else if (page != COLLECTION) {
            page = COLLECTION;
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
        localPlayerScreen = START_PLAYER.equals(startPage);
        int targetPage = Intent.ACTION_APPLICATION_PREFERENCES.equals(intent.getAction())
                ? QUICK : pageForIntent(startPage);
        menuDestination = -1;
        settingsParents.clear();
        leaveLibraryEdit();
        editingQueue = editingApps = false;
        closeMainMenu();
        closeLibrarySearch();
        librarySearchReturn = null;
        clearTrackLocation();
        if (page != targetPage) {
            page = targetPage;
            render();
        }
    }

    private int pageForIntent(String startPage) {
        if (START_WIFI.equals(startPage)) return WIFI;
        if (START_BLUETOOTH.equals(startPage)) return BLUETOOTH;
        if (START_PEQ.equals(startPage)) return PEQ;
        return openedFromLauncherApps ? APPS : localPlayerScreen ? HOME : COLLECTION;
    }

    private void render() {
        if (page == QUEUE && queueList != null) {
            queueScrollPosition = queueList.getFirstVisiblePosition();
            queueScrollOffset = queueList.scrollOffset();
        }
        collectionArtworkReady = null;
        if (previewLoader != null) previewLoader.prepare(java.util.Collections.emptyList(), java.util.Collections.emptyList());
        boolean reopenMenu = page == COLLECTION && menuOverlay != null;
        menuOverlay = null;
        settingsUi = null;
        selectedTrackCount = null;
        miniPlayerArea = null;
        miniDock = null;
        collectionStage = null;
        collectionCarousel = null;
        playerQueueButton = null;
        queueEditButton = null;
        playerSourceTitle = null;
        collectionSelector = null;
        quickWifi = quickBluetooth = quickPeq = drawerPeq = drawerDac = quickAudio = null;
        storageSummary = batterySummary = null;
        batteryContent = null;
        wheelSummary = wheelModeView = null;
        collectionSliderDragging = false;
        queueList = null;
        queueHeader = null;
        cancelArtworkPass();
        uiHandler.removeCallbacks(volumeRefresh);
        uiHandler.removeCallbacks(externalProgress);
        externalPlayerList = null;
        uiHandler.removeCallbacks(hideCompactVolume);
        if (compactVolumePopup != null) compactVolumePopup.dismiss();
        deferredArtwork.clear();
        trackResultsContainer = null;
        uiHandler.removeCallbacks(refreshLibrarySearch);
        librarySearchResults = null;
        librarySearchInput = null;
        indexArtistsContainer = null;
        libraryGroupsContainer = null;
        libraryGroupKeys = Collections.emptyList();
        queuePositionView = null;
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
            if (menuOverlay != null) updateMenuTopInset();

            if (view == shell && miniPlayerArea != null && scrollView != null) {
                boolean show = keyboard <= bars.bottom;
                miniPlayerArea.setVisibility(show ? View.VISIBLE : View.GONE);
                scrollView.setPadding(0, 0, 0, show ? dp(miniPlayerSpace()) : 0);
            }
            return insets;
        });
        playerBackdrop = null;
        if (page == HOME) {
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
        if (page == QUEUE) shell.setBackgroundColor(palette.background);
        else if (page == COLLECTION) applyArtworkColors(null);
        setContentView(shell);
        titleView = artistView = albumView = miniTitle = timeView = durationView = qualityView = hiResBadge = null;
        favoriteButton = null;
        playButton = miniPreviousButton = miniPlayButton = miniNextButton = externalPrevious = externalNext = null;
        externalSource = null;
        scrubbing = false;
        miniArtist = null;
        miniArtwork = null;
        miniShowsExternalArtwork = false;
        miniProgress = null;
        repeatButton = shuffleButton = null;
        stopHeldSeek();
        progressView = null;
        artworkView = null;
        librarySummaryView = null;
        volumeView = null;
        volumeValueView = null;
        if (page == QUEUE) {
            scrollView = null;
            showQueue();
            updatePlaybackViews();
            return;
        }
        scrollView = new ScrollView(this);
        artworkViewport = scrollView;
        scrollView.setFillViewport(true);
        root.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(page == HOME || page == APPS || hasBackHeader() ? 0
                : (page == LIBRARY && libraryMode == -1) ? 4 : page == COLLECTION ? 6 : 18),
                dp(20), dp(16));
        scrollView.addView(content);
        if (page == HOME) {
            if (localPlayerScreen || !hasExternalMiniPlayer()) showHome();
            else showExternalPlayer();
        }
        else if (page == COLLECTION) showCollection();
        else if (page == APPS) showApps();
        else if (page == APP_SETTINGS) showAppsSettings();
        else if (page == EXTERNAL_PLAYERS) showExternalPlayers();
        else if (page == QUICK) showQuick();
        else if (page == AUDIO) showAudioSettings();
        else if (page == PEQ) showPeqSettings();
        else if (page == WIFI) showWifi();
        else if (page == BLUETOOTH) showBluetooth();
        else if (page == PHONE_CONTROL) showPhoneControl();
        else if (page == DISPLAY) showDisplaySettings();
        else if (page == STORAGE) showStorageSettings();
        else if (page == USB_STORAGE) showUsbStorageSettings();
        else if (page == BATTERY) showBatterySettings();
        else if (page == WHEEL_LIGHT) showWheelLight();
        else showLibrary();
        if (page == COLLECTION || page == LIBRARY) showMiniPlayer();
        updatePlaybackViews();
        scheduleExternalProgress();
        scheduleVolumeRefresh();
        scrollView.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            scheduleVisibleArtwork();
            if (y > oldY) {
                maybeLoadMoreTracks();
                maybeLoadMoreIndexArtists();
                maybeLoadMoreLibraryGroups();
            }
        });
        scrollView.post(this::scheduleVisibleArtwork);
        if (reopenMenu) showMainMenu();
    }

    private void openLibrary(int mode) {
        leaveLibraryEdit();
        clearTrackLocation();
        if (page != LIBRARY) closeLibrarySearch();
        librarySearchReturn = null;
        libraryMode = mode;
        librarySearchOriginY = 0;
        librarySearchLimit = 30;
        selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
        expandedArtistAlbums.clear();
        groupOpenedFromCollection = false;
        selectedGroup = null;
        artistOpenedFromIndex = false;
        libraryShown = mode == 1 ? 24 : 30;
        page = LIBRARY;
        render();
    }

    private void openPage(int target) {
        if (page == LIBRARY && target != HOME && target != LIBRARY) leaveLibraryEdit();
        if (target != APPS) editingApps = false;
        page = target;
        render();
    }

    private List<Integer> categoryOrder() {
        return java.util.Arrays.asList(0, 1, 2, LIBRARY_FOLDERS, LIBRARY_MY);
    }

    private void renderPreservingScroll() {
        int position = scrollView == null ? 0 : scrollView.getScrollY();
        render();
        ScrollView view = scrollView;
        if (view != null) view.post(() -> view.scrollTo(0, position));
    }

    private void showLibraryCategories() {
        LibraryCategoryStrip strip = new LibraryCategoryStrip(this, palette, categoryOrder(),
                categoryNames(), libraryMode == LIBRARY_FAVORITES || libraryMode == LIBRARY_PLAYLISTS
                        ? LIBRARY_MY : libraryMode == LIBRARY_HI_RES ? 0 : libraryMode,
                libraryCategoryScrollX, this::openLibrary,
                x -> libraryCategoryScrollX = x);
        LinearLayout.LayoutParams panel = new LinearLayout.LayoutParams(-1, dp(54));
        panel.bottomMargin = dp(8);
        content.addView(strip, panel);
    }

    private void openPlayer(boolean local) {
        localPlayerScreen = local;
        if (page != HOME && page != QUEUE) {
            if (librarySearchOpen) hideLibraryKeyboard();
            playerReturnPage = page;
            playerReturnScroll = scrollView == null ? 0 : scrollView.getScrollY();
        }
        openPage(HOME);
    }

    private void closePlayer() {
        openPage(playerReturnPage);
        ScrollView restored = scrollView;
        if (restored != null) restored.post(() -> restored.scrollTo(0, playerReturnScroll));
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            gestureCaptured = false;
            screenGesture = 0;
            gestureX = event.getRawX();
            gestureY = event.getRawY();
            if (menuOverlay == null && gestureY >= fullStatusInset) {
                if (page == HOME && contains(artworkView, gestureX, gestureY)) screenGesture = 1;
                if (page == COLLECTION && !collectionSliderDragging
                        && gestureX >= shell.getWidth() - dp(26)
                        && !contains(miniPlayerArea, gestureX, gestureY)) screenGesture = 2;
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
            if (screenGesture == 1 && dy > dp(56) && dy > Math.abs(dx)) closePlayer();
            if (screenGesture == 2 && dx < -dp(46) && -dx > Math.abs(dy)) openLibrary(0);
            screenGesture = 0;
        }
        return true;
    }

    private boolean contains(View view, float x, float y) {
        if (view == null || !view.isShown()) return false;
        android.graphics.Rect bounds = new android.graphics.Rect();
        return view.getGlobalVisibleRect(bounds) && bounds.contains((int) x, (int) y);
    }

    private void showMainMenu() {
        if (menuOverlay != null) return;
        FrameLayout overlay = new FrameLayout(this);
        menuOverlay = overlay;
        shell.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        updateMenuTopInset();
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        View shade = new View(this);
        shade.setBackgroundColor(0x99000000);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shade.setOnClickListener(v -> closeMainMenu());
        overlay.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        SideMenuContent drawer = new SideMenuContent(this, palette,
                () -> openMenuPage(QUICK), this::closeMainMenu);
        int available = shell.getWidth() > 0 ? shell.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int drawerWidth = Math.min(dp(320), Math.round(available * 0.78f));
        overlay.addView(drawer, new FrameLayout.LayoutParams(drawerWidth, -1, Gravity.START));

        LinearLayout music = drawer.section(UiText.get(R.string.hifi_music_a17b24));
        drawer.item(music, UiText.get(R.string.hifi_apps_39c4b4), "", LibraryIconView.APPS, false, () -> openMenuPage(APPS));
        drawer.item(music, UiText.get(R.string.hifi_output_75cd24), selectedOutputName, LibraryIconView.OUTPUT, true,
                () -> { closeMainMenu(); showOutputPicker(); });
        if (selectedOutputRemote)
            drawer.item(music, UiText.get(R.string.hifi_output_volume_e3cb3d), remoteOutputVolume < 0 ? "" : remoteOutputVolume + " / 100",
                    LibraryIconView.VOLUME, false, () -> { closeMainMenu(); showCompactVolume(); });
        drawer.item(music, UiText.get(R.string.hifi_scan_library_e78e7a), "", LibraryIconView.LIBRARY,
                false, this::openLibraryScanDialog);

        LinearLayout sound = drawer.section(UiText.get(R.string.hifi_sound_and_connections_5dfc41));
        drawerPeq = drawer.item(sound, UiText.get(R.string.hifi_equalizer_352978), peqStatus(), LibraryIconView.EQUALIZER,
                false, () -> openMenuPage(PEQ));
        drawerDac = drawer.item(sound, UiText.get(R.string.hifi_dac_mode_4c955c), dacLabel(), LibraryIconView.DAC, false, this::chooseDacMode);
        drawer.item(sound, UiText.get(R.string.hifi_phone_control_d29960), phoneStatus(), LibraryIconView.PHONE,
                false, () -> openMenuPage(PHONE_CONTROL));
    }

    private void updateMenuTopInset() {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) menuOverlay.getLayoutParams();
        int offset = Math.max(0, fullStatusInset - shell.getPaddingTop());
        if (params.topMargin == offset) return;
        params.topMargin = offset;
        menuOverlay.setLayoutParams(params);
    }

    private void closeMainMenu() {
        if (menuOverlay == null) return;
        shell.removeView(menuOverlay);
        menuOverlay = null;
        drawerPeq = drawerDac = null;
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private void openMenuPage(int target) {
        closeMainMenu();
        settingsParents.clear();
        audioOpenedFromPlayer = false;
        menuDestination = target;
        openPage(target);
        if (target == QUICK) {
            refreshNetworkSummary();
            refreshUsbStorageStatus();
        }
    }

    private void openSettingsPage(int target) {
        settingsParents.push(page);
        openPage(target);
        if (target == USB_STORAGE) {
            refreshUsbStorageStatus();
            refreshUsbControlStatus();
        }
        if (target == WIFI && isWifiEnabled()) loadWifiNetworks(true);
        if (target == BLUETOOTH) {
            refreshBluetoothDevices();
            loadBluetoothMode();
        }
    }

    private void applyArtworkColors(Bitmap art) {
        boolean hasArtwork = art != null && !art.isRecycled();
        ArtworkColors colors = artworkColors.get(art);
        if (colors == activeArtworkColors && hasArtwork == artBackdropVisible) return;
        activeArtworkColors = colors;
        artBackdropVisible = hasArtwork;
        if (page == COLLECTION) {
            if (collectionStage != null) collectionStage.setBackground(null);
        } else if (page == HOME && playerBackdrop != null) {
            playerBackdrop.setBackground(null);
        } else if (hasArtwork) shell.setBackground(colors.background());
        else shell.setBackgroundColor(palette.background);
        if (page == COLLECTION && miniDock != null) styleMiniDock();
        if (page != HOME) return;
        playerPalette = palette;
        if (qualityView != null) qualityView.setTextColor(palette.muted);
        if (artistView != null) artistView.setTextColor(palette.text);
        if (progressView != null) tintSlider(progressView, playerPalette);
        PlaybackDeck.styleModeButton(repeatButton, playerPalette, repeatMode != PlayerService.MODE_NORMAL);
        PlaybackDeck.styleModeButton(shuffleButton, playerPalette, shuffleEnabled);
    }

    private void layoutPlayerBackdrop() {
        if (playerBackdrop == null || progressView == null) return;
        android.graphics.Rect timeline = new android.graphics.Rect();
        progressView.getDrawingRect(timeline);
        shell.offsetDescendantRectToMyCoords(progressView, timeline);
        playerBackdrop.setTranslationY(-shell.getPaddingTop());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) playerBackdrop.getLayoutParams();
        int height = Math.max(0, timeline.top);
        if (params.height != height) {
            params.height = height;
            playerBackdrop.setLayoutParams(params);
        }
    }

    private TextView headerButton(LinearLayout parent, String symbol, String label, Runnable action) {
        TextView button = text(symbol, 22, Palette.ICON, false);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(label);
        parent.addView(button, new LinearLayout.LayoutParams(dp(48), dp(48)));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void showCollection() {
        LinearLayout header = CollectionChrome.header(this, palette,
                this::showMainMenu, () -> openLibrary(0));
        root.addView(header, 0, new LinearLayout.LayoutParams(-1, dp(HEADER_ROW_HEIGHT_DP)));
        LinearLayout tabs = CollectionChrome.tabs(this, palette, collectionMode, mode -> {
            collectionMode = mode;
            prefs.edit().putInt("collection_mode", mode).apply();
            render();
        });
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(-1, dp(44));
        tabsParams.setMargins(-dp(5), 0, -dp(5), dp(8));
        content.addView(tabs, tabsParams);
        if (libraryIndex.songs.isEmpty()) {
            addText(content, libraryLoading ? UiText.get(R.string.hifi_loading_music_fb4dc8) : UiText.get(R.string.hifi_your_collection_is_empty_0b50f5),
                    16, palette.muted, false, 24, 8);
            if (!libraryLoading) action(content, UiText.get(R.string.hifi_add_music_304859), () -> openLibrary(LIBRARY_FOLDERS), true, -1, 0);
        } else {
            showCollectionCarousel();
        }
    }

    private void followTrackAlbum() {
        if (trackUri.isEmpty() || trackUri.equals(followedTrackUri)) return;
        LibraryStore.Song song = libraryIndex.trackByUri.get(trackUri);
        String album = song != null ? LibraryIndex.albumKey(song) : trackAlbum + "\u001f" + trackArtist;
        if (!libraryIndex.albums.containsKey(album)) return;

        followedTrackUri = trackUri;
        if (collectionSliderDragging) return;
        featuredAlbum = album;
        featuredArtist = song != null ? song.artist : trackArtist;
        if (song != null) featuredTrackUri = trackUri;
        if (collectionSelector != null) {
            collectionSelector.accept(currentCarouselIndex(collectionMode));
        }
    }

    private int currentCarouselIndex(int mode) {
        if (mode == 0) {
            LibraryStore.Song track = libraryIndex.trackByUri.get(featuredTrackUri);
            return track == null ? -1 : libraryIndex.titleSortedSongs.indexOf(track);
        }
        if (mode == 2) return libraryIndex.artistKeys.indexOf(featuredArtist);
        return libraryIndex.albumKeys.indexOf(featuredAlbum);
    }

    private LibraryStore.Song carouselSong(int mode, int index) {
        if (mode == 0) return libraryIndex.titleSortedSongs.get(index);
        if (mode == 2) {
            String artist = libraryIndex.artistKeys.get(index);
            return libraryIndex.artistCovers.get(artist).get(0);
        }
        return libraryIndex.albums.get(libraryIndex.albumKeys.get(index)).get(0);
    }

    private void showCollectionCarousel() {
        int mode = collectionMode;
        LinearLayout collectionRoot = root;
        CollectionCarouselContent carousel = new CollectionCarouselContent(this, content,
                libraryIndex, mode, palette,
                null,
                palette.accent, uiHandler, new CollectionCarouselContent.Actions() {
                    @Override public void addCover(FrameLayout parent, int section, int index,
                                                   int size, int offset, float alpha,
                                                   CollectionCarouselContent.CoverQuality quality,
                                                   java.util.function.Consumer<Bitmap> ready) {
                        CoverLoad load = quality == CollectionCarouselContent.CoverQuality.CACHED
                                ? CoverLoad.CACHED : quality == CollectionCarouselContent.CoverQuality.PREVIEW
                                ? CoverLoad.PREVIEW : CoverLoad.FULL;
                        addCarouselCover(parent, section, index, size, offset, alpha, load, ready);
                    }
                    @Override public void selected(int index) {
                        LibraryStore.Song song = carouselSong(mode, index);
                        if (mode == 0) featuredTrackUri = song.uri.toString();
                        else if (mode == 2) featuredArtist = libraryIndex.artistKeys.get(index);
                        else featuredAlbum = libraryIndex.albumKeys.get(index);
                    }
                    @Override public void open(int index) {
                        if (mode == 0) {
                            playSongs(libraryIndex.titleSortedSongs, index, 0);
                        } else {
                            selectedGroup = mode == 2 ? featuredArtist : featuredAlbum;
                            expandedArtistAlbums.clear();
                            libraryMode = mode;
                            libraryShown = 30;
                            groupOpenedFromCollection = true;
                            openPage(LIBRARY);
                        }
                    }
                    @Override public void applyColors(Bitmap bitmap) { applyArtworkColors(bitmap); }
                    @Override public int accent() { return palette.accent; }
                    @Override public void scheduleArtwork() { scheduleVisibleArtwork(); }
                    @Override public void prepareCovers(int section, int index, int direction) {
                        prepareCollectionArtwork(section, index, direction);
                    }
                    @Override public boolean coverReady(int section, int index) {
                        return collectionArtworkReady(section, index);
                    }
                    @Override public boolean isActive() {
                        return page == COLLECTION && root == collectionRoot;
                    }
                    @Override public boolean isForeground() { return activityVisible; }
                    @Override public void dragging(boolean value) { collectionSliderDragging = value; }
                });
        collectionArtworkReady = carousel::artworkReady;
        collectionStage = carousel.stage;
        collectionCarousel = carousel.carousel;
        collectionSelector = carousel::select;
        carousel.select(Math.max(0, currentCarouselIndex(mode)));
    }

    private void addCarouselCover(FrameLayout carousel, int mode, int index, int size, int offset, float alpha,
                                  CoverLoad load, java.util.function.Consumer<Bitmap> artworkReady) {
        LibraryStore.Song song = carouselSong(mode, index);
        FrameLayout cover = mode == 2
                ? artistCollage(libraryIndex.artistCovers.get(libraryIndex.artistKeys.get(index)), size, load, artworkReady)
                : albumCover(LibraryIndex.albumKey(song), song, load, artworkReady);
        cover.setTranslationX(offset);
        cover.setAlpha(alpha);
        if (alpha == 1f) {
            cover.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            cover.setElevation(dp(5));
        }
        carousel.addView(cover, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
    }

    private void showLibrary() {
        if (librarySearchOpen) {
            showScopedLibrarySearch();
            return;
        }
        if (libraryMode == -1) { libraryMode = 0; }
        if (libraryMode == LIBRARY_MY) {
            backHeader(UiText.get(R.string.hifi_library_0a20dd));
            showLibraryCategories();
            addText(content, UiText.get(R.string.hifi_saved_5ca9e2), 11, palette.muted, true, 16, 10);
            settingsRow(content, UiText.get(R.string.hifi_favorites_e4c1d0), "", LibraryIconView.HEART, () -> openLibrary(LIBRARY_FAVORITES));
            settingsRow(content, UiText.get(R.string.hifi_playlists_2efea0), "", LibraryIconView.PLAYLIST, () -> openLibrary(LIBRARY_PLAYLISTS));
            return;
        }
        if (libraryMode == LIBRARY_FOLDERS) {
            showFolders();
            return;
        }
        if (libraryMode == LIBRARY_PLAYLISTS || libraryMode == LIBRARY_FAVORITES) {
            showSavedMusic();
            return;
        }
        String label = categoryNames()[libraryMode];
        backHeader(selectedGroup == null ? UiText.get(R.string.hifi_library_0a20dd) : selectedGroup.replace("\u001f", " · "));
        if (selectedGroup == null) showLibraryCategories();
        if (!usingLocalLibrary() && !hasLibraryPermission()) {
            action(content, UiText.get(R.string.hifi_allow_library_access_41a57f), this::requestLibraryPermission, true, -1, 15);
            return;
        }
        if (libraryLoading) {
            addText(content, UiText.get(R.string.hifi_finding_music_124a84), 13, palette.muted, false, 16, 0);
            return;
        }
        if (selectedGroup == null && (libraryMode == 0 || libraryMode == LIBRARY_HI_RES)) {
            List<LibraryStore.Song> tracks = libraryHiResOnly || libraryMode == LIBRARY_HI_RES
                    ? libraryIndex.hiResSongs : libraryIndex.titleSortedSongs;
            showTrackList(content, sortedLibraryTracks(tracks), 0, libraryShown);
            return;
        }
        if (libraryMode == 2 && selectedGroup != null) {
            List<LibraryStore.Song> tracks = libraryIndex.artists.get(selectedGroup);
            if (tracks != null && !tracks.isEmpty()) showLibraryActions(content, () -> playSongs(tracks, 0, 2));
            showArtistAlbums(selectedGroup);
            return;
        }
        if (libraryMode == 0 || selectedGroup != null) {
            ArrayList<LibraryStore.Song> list = libraryMode == 0 ? libraryIndex.titleSortedSongs :
                    libraryMode == 1 ? libraryIndex.albums.get(selectedGroup) : libraryIndex.artists.get(selectedGroup);
            if (list == null) list = new ArrayList<>();
            List<LibraryStore.Song> queueSongs = prefs.getInt(LIBRARY_SORT, 0) == 0
                    ? list : sortedLibraryTracks(list);
            boolean album = libraryMode == 1 && selectedGroup != null && !list.isEmpty();
            java.util.function.Supplier<FrameLayout> cover = album
                    ? () -> albumCover(selectedGroup, queueSongs.get(0)) : null;
            LibraryDetailContent detail = new LibraryDetailContent(this, palette, queueSongs,
                    libraryShown, cover, new LibraryDetailContent.Actions() {
                        @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                            return songRow(parent, song);
                        }
                        @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                            bindTrackRow(row, song, play);
                        }
                        @Override public void play(int index) {
                            playSongs(queueSongs, index, libraryMode);
                        }
                        @Override public void playAll(LinearLayout parent) {
                            showLibraryActions(parent, () -> playSongs(queueSongs, 0, 1));
                        }
                        @Override public void more() { libraryShown += 30; render(); }
                    });
            content.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        } else {
            ArrayList<String> keys = libraryMode == 1 ? libraryIndex.albumKeys : libraryIndex.artistKeys;
            int mode = libraryMode;
            showLibraryActions(content, () -> {
                ArrayList<LibraryStore.Song> tracks = new ArrayList<>();
                for (String key : keys) tracks.addAll((mode == 1 ? libraryIndex.albums : libraryIndex.artists).get(key));
                if (!tracks.isEmpty()) playSongs(tracks, 0, mode);
            });
            addText(content, label + " · " + keys.size(), 12, palette.muted, false, 5, 10);
            showLibraryGroups(content, keys, libraryShown);
        }
    }

    private void toggleLibrarySearch() {
        if (librarySearchOpen) {
            onBackPressed();
            return;
        }
        librarySearchOriginY = scrollView == null ? 0 : scrollView.getScrollY();
        librarySearchOpen = true;
        focusLibrarySearch = true;
        librarySearchLimit = 30;
        librarySearchQuery = "";
        render();
    }

    private void hideLibraryKeyboard() {
        if (librarySearchInput != null) {
            android.view.inputmethod.InputMethodManager ime = getSystemService(android.view.inputmethod.InputMethodManager.class);
            ime.hideSoftInputFromWindow(librarySearchInput.getWindowToken(), 0);
        }
    }

    private void closeLibrarySearch() {
        hideLibraryKeyboard();
        librarySearchOpen = false;
        focusLibrarySearch = false;
    }

    private SavedMusicStore.Playlist selectedLibraryPlaylist() {
        if (selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            for (SavedMusicStore.Playlist item : savedMusic.playlists()) {
                if (item.id == selectedPlaylist) return item;
            }
        }
        return null;
    }

    private String librarySearchHeading() {
        if (selectedGroup != null) return selectedGroup.replace("\u001f", " · ");
        switch (libraryMode) {
            case 0: return UiText.get(R.string.hifi_tracks_042185);
            case 1: return UiText.get(R.string.hifi_albums_90c141);
            case 2: return UiText.get(R.string.hifi_artists_edcf9d);
            case LIBRARY_HI_RES: return "Hi-Res";
            case LIBRARY_FOLDERS: return folderStack.isEmpty() ? UiText.get(R.string.hifi_folders_3005c1) : subfolderName;
            case LIBRARY_FAVORITES: return UiText.get(R.string.hifi_favorites_e4c1d0);
            case LIBRARY_PLAYLISTS:
                SavedMusicStore.Playlist playlist = selectedLibraryPlaylist();
                return playlist == null ? UiText.get(R.string.hifi_playlists_2efea0) : playlist.name;
            default: return UiText.get(R.string.hifi_library_0a20dd);
        }
    }

    private String librarySearchHint() {
        if (libraryMode == LIBRARY_FOLDERS) return UiText.get(R.string.hifi_search_this_folder_779ed1);
        if (selectedGroup != null || selectedPlaylist != SavedMusicStore.NO_PLAYLIST) return UiText.get(R.string.hifi_search_tracks_2f1cc4);
        switch (libraryMode) {
            case 1: return UiText.get(R.string.hifi_search_albums_3cdca7);
            case 2: return UiText.get(R.string.hifi_search_artists_91e4c4);
            case LIBRARY_PLAYLISTS: return UiText.get(R.string.hifi_search_playlists_a27f85);
            case LIBRARY_FAVORITES: return UiText.get(R.string.hifi_search_favorites_5f1545);
            case LIBRARY_HI_RES: return UiText.get(R.string.hifi_search_hi_res_91025c);
            default: return UiText.get(R.string.hifi_search_tracks_2f1cc4);
        }
    }

    private void showScopedLibrarySearch() {
        backHeader(librarySearchHeading());
        LibrarySearchContent screen = new LibrarySearchContent(this, palette,
                librarySearchHint(), librarySearchQuery, value -> {
                    librarySearchQuery = value;
                    librarySearchLimit = 30;
                    uiHandler.removeCallbacks(refreshLibrarySearch);
                    uiHandler.postDelayed(refreshLibrarySearch, 180);
                }, this::hideLibraryKeyboard);
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        EditText search = screen.search;
        librarySearchInput = search;
        librarySearchResults = screen.results;
        if (libraryMode == LIBRARY_FOLDERS && hasFolderAccess()) loadEntries();
        updateLibrarySearchResults();
        if (focusLibrarySearch) {
            focusLibrarySearch = false;
            search.requestFocus();
            search.post(() -> {
                if (librarySearchInput == search && librarySearchOpen) {
                    getSystemService(android.view.inputmethod.InputMethodManager.class)
                            .showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void updateLibrarySearchResults() {
        if (librarySearchResults == null) return;
        deferredArtwork.clear();
        trackResultsContainer = null;
        libraryGroupsContainer = null;
        libraryGroupKeys = Collections.emptyList();
        librarySearchResults.removeAllViews();
        String query = librarySearchQuery.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return;
        if (libraryMode == LIBRARY_FOLDERS) {
            ArrayList<FileEntry> matching = new ArrayList<>();
            if (hasFolderAccess()) {
                for (FileEntry entry : entries) {
                    if (entry.name.toLowerCase(Locale.ROOT).contains(query)) matching.add(entry);
                }
            }
            addSearchCount(matching.size());
            for (int i = 0; i < Math.min(librarySearchLimit, matching.size()); i++) {
                FileEntry entry = matching.get(i);
                if (entry.folder) showFolderRow(librarySearchResults, entry);
                else {
                    LibraryStore.Song song = libraryIndex.trackByUri.get(entry.uri.toString());
                    if (song == null) song = new LibraryStore.Song(entry.uri, entry.name, "", "", entry.name, 0, 0);
                    bindTrackRow(songRow(librarySearchResults, song), song, () -> {
                        hideLibraryKeyboard();
                        playFromFolder(entry);
                    });
                }
            }
            showMoreSearchMatches(matching.size());
        } else if (libraryMode == LIBRARY_MY) {
            for (SavedMusicStore.Playlist item : savedMusic.playlists()) {
                if (item.name.toLowerCase(Locale.ROOT).contains(query)) {
                    playlistRow(librarySearchResults, item, () -> {
                        closeLibrarySearch();
                        libraryMode = LIBRARY_PLAYLISTS;
                        selectedPlaylist = item.id;
                        render();
                    });
                }
            }
            ArrayList<LibraryStore.Song> matching = new ArrayList<>();
            for (SavedMusicStore.Track track : savedMusic.tracks(SavedMusicStore.FAVORITES)) {
                LibraryStore.Song song = libraryIndex.trackByUri.get(track.uri);
                if (song != null && song.matchesSearch(query)) matching.add(song);
            }
            if (!matching.isEmpty()) showTrackList(librarySearchResults, sortedLibraryTracks(matching), 0, librarySearchLimit);
        } else if (libraryMode == LIBRARY_PLAYLISTS && selectedPlaylist == SavedMusicStore.NO_PLAYLIST) {
            ArrayList<SavedMusicStore.Playlist> matching = new ArrayList<>();
            for (SavedMusicStore.Playlist item : savedMusic.playlists()) {
                if (item.name.toLowerCase(Locale.ROOT).contains(query)) matching.add(item);
            }
            addSearchCount(matching.size());
            for (int i = 0; i < Math.min(librarySearchLimit, matching.size()); i++) {
                SavedMusicStore.Playlist item = matching.get(i);
                playlistRow(librarySearchResults, item, () -> {
                    closeLibrarySearch();
                    selectedPlaylist = item.id;
                    libraryShown = 30;
                    render();
                });
            }
            showMoreSearchMatches(matching.size());
        } else if (selectedGroup == null && (libraryMode == 1 || libraryMode == 2)) {
            boolean albums = libraryMode == 1;
            List<String> keys = albums ? libraryIndex.albumKeys : libraryIndex.artistKeys;
            ArrayList<String> matching = new ArrayList<>();
            for (String key : keys) {
                if (key.replace('\u001f', ' ').toLowerCase(Locale.ROOT).contains(query)) matching.add(key);
            }
            addSearchCount(matching.size());
            showLibraryGroups(librarySearchResults, matching, librarySearchLimit);
        } else {
            List<LibraryStore.Song> source;
            int playbackMode = 0;
            if (libraryMode == LIBRARY_FAVORITES || libraryMode == LIBRARY_PLAYLISTS) {
                long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : selectedPlaylist;
                ArrayList<LibraryStore.Song> savedTracks = new ArrayList<>();
                for (SavedMusicStore.Track track : savedMusic.tracks(id)) {
                    LibraryStore.Song indexed = libraryIndex.trackByUri.get(track.uri);
                    Uri uri = Uri.parse(track.uri);
                    String title = LibraryStore.titleOrFallback(uri, track.title);
                    savedTracks.add(indexed == null ? new LibraryStore.Song(uri, title,
                            "", "", title, 0, 0) : indexed);
                }
                source = savedTracks;
            } else if (selectedGroup != null && libraryMode == 1) {
                source = libraryIndex.albums.get(selectedGroup);
                playbackMode = 1;
            } else if (selectedGroup != null && libraryMode == 2) {
                source = libraryIndex.artists.get(selectedGroup);
                playbackMode = 2;
            } else source = libraryHiResOnly || libraryMode == LIBRARY_HI_RES ? libraryIndex.hiResSongs : libraryIndex.titleSortedSongs;
            ArrayList<LibraryStore.Song> matching = new ArrayList<>();
            if (source != null) for (LibraryStore.Song song : source) {
                if (song.matchesSearch(query)) matching.add(song);
            }
            if (matching.isEmpty()) addSearchCount(0);
            else showTrackList(librarySearchResults, sortedLibraryTracks(matching), playbackMode, librarySearchLimit);
        }
        if (scrollView != null) scrollView.post(this::scheduleVisibleArtwork);
    }

    private void addSearchCount(int count) {
        addText(librarySearchResults, count == 0 ? UiText.get(R.string.hifi_no_results_480fae) : UiText.get(R.string.hifi_found_2a2f47) + count,
                12, palette.muted, false, 12, 10);
    }

    private void showMoreSearchMatches(int count) {
        if (count > librarySearchLimit) action(librarySearchResults, UiText.get(R.string.hifi_show_more_c6826c), () -> {
            librarySearchLimit += 30;
            int y = scrollView.getScrollY();
            updateLibrarySearchResults();
            scrollView.post(() -> scrollView.scrollTo(0, y));
        }, false, -1, 4);
    }

    private List<LibraryStore.Song> sortedLibraryTracks(List<LibraryStore.Song> source) {
        int sort = prefs.getInt(LIBRARY_SORT, 0);
        ArrayList<LibraryStore.Song> sorted = new ArrayList<>(source);
        Comparator<LibraryStore.Song> byTitle = Comparator.comparing(song -> song.sortableTitle);
        Comparator<LibraryStore.Song> ordering = switch (sort) {
            case 1 -> Comparator.comparing((LibraryStore.Song song) -> song.artist, String.CASE_INSENSITIVE_ORDER);
            case 2 -> Comparator.comparing((LibraryStore.Song song) -> song.album, String.CASE_INSENSITIVE_ORDER);
            case 3 -> Comparator.comparingLong((LibraryStore.Song song) -> song.modified).reversed();
            default -> byTitle;
        };
        sorted.sort(ordering.thenComparing(byTitle).thenComparing(song -> song.uri.toString()));
        return sorted;
    }

    private void showLibraryOptions() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_library_actions_d30dcc));
        menuAction(body, UiText.get(R.string.hifi_select_tracks_78c6e8), LibraryIconView.LIBRARY, () -> {
            dialog.dismiss();
            selectingTracks = true;
            renderPreservingScroll();
        });
        if (libraryMode <= 0 || selectedGroup != null || librarySearchOpen) {
            menuAction(body, UiText.get(R.string.hifi_sort_tracks_08759c), LibraryIconView.OPTIONS, () -> {
                dialog.dismiss();
                showMenuChoices(UiText.get(R.string.hifi_sort_tracks_08759c),
                        new String[]{UiText.get(R.string.hifi_by_title_ca87c2), UiText.get(R.string.hifi_by_artist_fde0d4), UiText.get(R.string.hifi_by_album_127fea), UiText.get(R.string.hifi_by_file_date_91771d)},
                        prefs.getInt(LIBRARY_SORT, 0), which -> {
                            prefs.edit().putInt(LIBRARY_SORT, which).apply();
                            renderPreservingScroll();
                        });
            });
        }

        showMenuSheet(dialog, body);
    }

    private void showLibraryActions(LinearLayout parent, Runnable playAll) {
        if (selectingTracks) {
            selectedTrackCount = addText(parent, selectionCount(), 14, palette.accent, true, 5, 5);
            LinearLayout actions = row();
            parent.addView(actions, new LinearLayout.LayoutParams(-1, -2));
            for (String name : new String[]{UiText.get(R.string.hifi_all_215816), UiText.get(R.string.hifi_to_queue_4f8186), UiText.get(R.string.hifi_to_playlist_9a529d), UiText.get(R.string.hifi_done_ef05d5)}) {
                TextView button = text(name, 12, palette.text, true);
                button.setGravity(Gravity.CENTER);
                button.setBackground(PlaybackDeck.flatKey(palette, dp(8)));
                actions.addView(button, new LinearLayout.LayoutParams(0, dp(46), 1));
                button.setOnClickListener(v -> applySelectedTracks(name));
            }
            if (selectedPlaylist != SavedMusicStore.NO_PLAYLIST || libraryMode == LIBRARY_FAVORITES) {
                action(parent, UiText.get(R.string.hifi_remove_from_list_328e74), this::removeSelectedSavedTracks, false, -1, 0);
            }
            return;
        }
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(actions, new LinearLayout.LayoutParams(-1, dp(48)));
        TextView play = text(UiText.get(R.string.hifi_play_all_a30052), 13, palette.text, true);
        play.setGravity(Gravity.CENTER);
        play.setBackground(rounded(palette.panel, 10));
        actions.addView(play, new LinearLayout.LayoutParams(0, dp(39), 1));
        play.setOnClickListener(v -> {
            hideLibraryKeyboard();
            playAll.run();
        });
        if (libraryMode == 0 || libraryMode == LIBRARY_HI_RES) {
            TextView filter = text("Hi-Res", 12, libraryHiResOnly ? palette.accent : palette.muted, true);
            filter.setGravity(Gravity.CENTER);
            filter.setSelected(libraryHiResOnly);
            filter.setBackground(libraryHiResOnly ? PlaybackDeck.selectedKey(palette, dp(6))
                    : rounded(palette.panel, 6));
            LinearLayout.LayoutParams filterSize = new LinearLayout.LayoutParams(dp(64), dp(39));
            filterSize.leftMargin = dp(6);
            actions.addView(filter, filterSize);
            filter.setOnClickListener(v -> {
                libraryHiResOnly = !libraryHiResOnly;
                libraryShown = 30;
                render();
            });
        }
        addHeaderIcon(actions, LibraryIconView.OPTIONS, UiText.get(R.string.hifi_library_actions_d30dcc), this::showLibraryOptions);
    }

    private String selectionCount() { return UiText.get(R.string.hifi_selected_0a2e3c) + chosenTracks.size(); }

    private void leaveLibraryEdit() {
        selectingTracks = editingSaved = false;
        chosenTracks.clear();
        selectedTrackCount = null;
    }

    private void selectAllTracks() {
        if (librarySearchOpen && trackResultsContainer == null) return;
        if (trackResultsContainer != null) {
            for (LibraryStore.Song song : trackResultsContainer.tracks()) addToSelection(song.uri.toString(), song.title);
        } else if (libraryMode == LIBRARY_FOLDERS) {
            for (FileEntry entry : entries) if (!entry.folder) addToSelection(entry.uri.toString(), entry.name);
        } else if (selectedPlaylist != SavedMusicStore.NO_PLAYLIST || libraryMode == LIBRARY_FAVORITES) {
            long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : selectedPlaylist;
            for (SavedMusicStore.Track track : savedMusic.tracks(id)) addToSelection(track.uri, track.title);
        } else {
            List<LibraryStore.Song> tracks = selectedGroup == null ? libraryIndex.titleSortedSongs
                    : libraryMode == 1 ? libraryIndex.albums.get(selectedGroup) : libraryIndex.artists.get(selectedGroup);
            if (tracks != null) for (LibraryStore.Song song : tracks) addToSelection(song.uri.toString(), song.title);
        }
        renderPreservingScroll();
    }

    private void addToSelection(String uri, String title) {
        chosenTracks.put(uri, new SavedMusicStore.Track(uri, title));
    }

    private void applySelectedTracks(String action) {
        if (UiText.get(R.string.hifi_all_215816).equals(action)) { selectAllTracks(); return; }
        if (UiText.get(R.string.hifi_done_ef05d5).equals(action)) {
            leaveLibraryEdit();
            renderPreservingScroll();
            return;
        }
        if (chosenTracks.isEmpty()) return;
        ArrayList<SavedMusicStore.Track> tracks = new ArrayList<>(chosenTracks.values());
        if (UiText.get(R.string.hifi_to_queue_4f8186).equals(action)) {
            ArrayList<String> uris = new ArrayList<>(chosenTracks.keySet());
            if (playerBinder == null) message(UiText.get(R.string.hifi_could_not_save_queue_01b0f4));
            else playerBinder.enqueueAll(uris).thenAccept(saved ->
                    showQueueEditResult(saved, UiText.get(R.string.hifi_added_to_queue_76fa97) + uris.size()));
        } else {
            ArrayList<SavedMusicStore.Playlist> playlists = savedMusic.playlists();
            if (playlists.isEmpty()) { message(UiText.get(R.string.hifi_create_a_playlist_first_1f83f8)); return; }
            String[] labels = new String[playlists.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = playlists.get(i).name;
            showMenuChoices(UiText.get(R.string.hifi_add_to_playlist_e94c4c), labels, -1, i -> {
                try {
                    savedMusic.addAll(playlists.get(i).id, tracks);
                    leaveLibraryEdit();
                    renderPreservingScroll();
                } catch (RuntimeException e) { message(UiText.get(R.string.hifi_could_not_save_playlist_0f4416)); }
            });
        }
    }

    private void removeSelectedSavedTracks() {
        if (chosenTracks.isEmpty()) return;
        long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : selectedPlaylist;
        if (id == SavedMusicStore.NO_PLAYLIST) return;
        ArrayList<String> uris = new ArrayList<>(chosenTracks.keySet());
        changeSavedMusic(() -> {
            savedMusic.removeAll(id, uris);
            leaveLibraryEdit();
        });
    }

    private void bindTrackRow(View row, LibraryStore.Song song, Runnable play) {
        row.setOnClickListener(v -> {
            if (!selectingTracks) {
                play.run();
                return;
            }
            String uri = song.uri.toString();
            if (chosenTracks.containsKey(uri)) chosenTracks.remove(uri);
            else addToSelection(uri, song.title);
            updateSelectedTrackRow((LinearLayout) v, song);
            setTextIfChanged(selectedTrackCount, selectionCount());
        });
    }

    private void updateSelectedTrackRow(LinearLayout row, LibraryStore.Song song) {
        boolean checked = chosenTracks.containsKey(song.uri.toString());
        row.setBackground(checked ? rounded(palette.panel, 8) : dividerBackground());
        row.setSelected(checked);
        row.setContentDescription(song.title + (checked ? UiText.get(R.string.hifi_selected_2f3af3) : UiText.get(R.string.hifi_not_selected_8ebc4c)));
        ((TextView) row.getChildAt(0)).setText(checked ? "✓" : "□");
    }

    private void showTrackList(LinearLayout parent, List<LibraryStore.Song> tracks, int playbackMode, int visible) {
        trackResultsContainer = new TrackResultsContent(this, tracks, playbackMode,
                new TrackResultsContent.Rows() {
                    @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                        return songRow(parent, song);
                    }
                    @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                        bindTrackRow(row, song, play);
                    }
                    @Override public void play(List<LibraryStore.Song> songs, int index, int mode) {
                        playSongs(songs, index, mode);
                    }
                    @Override public void hideKeyboard() { hideLibraryKeyboard(); }
                    @Override public void artworkChanged() { scheduleVisibleArtwork(); }
                });
        parent.addView(trackResultsContainer);
        if (!tracks.isEmpty()) showLibraryActions(trackResultsContainer,
                () -> playSongs(tracks, 0, playbackMode));
        addText(trackResultsContainer, UiText.tracks(tracks.size()), 12, palette.muted, false, 8, 10);
        appendTrackSearchResults(visible);
    }

    private void appendTrackSearchResults(int count) {
        if (trackResultsContainer == null) return;
        trackResultsContainer.append(count);
        int end = trackResultsContainer.shown();
        if (librarySearchOpen) librarySearchLimit = Math.max(30, end);
        else libraryShown = end;
    }

    private void maybeLoadMoreTracks() {
        if (trackResultsContainer == null || !trackResultsContainer.hasMore()) return;
        View child = scrollView.getChildAt(0);
        if (child != null && scrollView.getScrollY() + scrollView.getHeight() >= child.getHeight() - dp(500))
            appendTrackSearchResults(30);
    }

    private void maybeLoadMoreIndexArtists() {
        if (indexArtistsContainer == null || indexArtistsShown >= libraryIndex.artistKeys.size()) return;
        View child = scrollView.getChildAt(0);
        if (child != null && scrollView.getScrollY() + scrollView.getHeight() >= child.getHeight() - dp(500)) {
            appendIndexArtistRows(12);
        }
    }

    private void showLibraryIndex() {
        backHeader(UiText.get(R.string.hifi_library_0a20dd));
        showLibraryCategories();
        boolean folder = treeUri != null;
        boolean access = folder && hasFolderAccess();
        String scanLabel = folder ? scanRunning ? UiText.get(R.string.hifi_scanning_0b7b69) + UiText.files(scanProgress)
                : access ? UiText.get(R.string.hifi_scan_music_folder_fa6698)
                : UiText.get(R.string.hifi_allow_music_folder_access_8888c5) : UiText.get(R.string.hifi_refresh_library_215294);
        Runnable scanAction = folder && !access ? this::pickFolder : this::startLibraryScan;
        LibraryIndexContent screen = new LibraryIndexContent(this, palette, librarySummary(),
                scanLabel, folder ? scanError : "", scanAction, libraryIndex.artistKeys.size());
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        librarySummaryView = screen.summary;
        indexArtistsContainer = screen.artists;
        if (indexArtistsContainer != null) {
            int initialCount = Math.min(indexArtistsShown, libraryIndex.artistKeys.size());
            indexArtistsShown = 0;
            appendIndexArtistRows(initialCount);
        }
    }

    private void appendIndexArtistRows(int count) {
        int end = Math.min(indexArtistsShown + count, libraryIndex.artistKeys.size());
        for (int i = indexArtistsShown; i < end; i++) {
            String artist = libraryIndex.artistKeys.get(i);
            ArrayList<LibraryStore.Song> artistSongs = libraryIndex.artists.get(artist);
            View item = artistRow(indexArtistsContainer, artist, artistSongs.size(),
                    libraryIndex.artistCovers.get(artist));
            item.setOnClickListener(v -> {
                libraryMode = 2;
                selectedGroup = artist;
                expandedArtistAlbums.clear();
                artistOpenedFromIndex = true;
                indexArtistScrollY = scrollView == null ? 0 : scrollView.getScrollY();
                libraryShown = 30;
                render();
            });
        }
        indexArtistsShown = end;
        if (scrollView != null) scrollView.post(this::scheduleVisibleArtwork);
    }

    private String librarySummary() {
        String summary = (usingLocalLibrary() ? UiText.get(R.string.hifi_local_database_677b7e) : UiText.get(R.string.hifi_music_found_by_android_deb28c)) +
                UiText.tracks(libraryIndex.songs.size());
        if (qualityTotal > 0) summary += UiText.get(R.string.hifi_quality_48d0ef) + qualityDone + "/" + qualityTotal;
        return summary;
    }

    private void showLibraryGroups(LinearLayout parent, List<String> keys, int initialCount) {
        libraryGroupsContainer = parent;
        libraryGroupKeys = keys;
        libraryGroupsShown = 0;
        appendLibraryGroups(initialCount);
    }

    private void maybeLoadMoreLibraryGroups() {
        if (libraryGroupsContainer == null || libraryGroupsShown >= libraryGroupKeys.size()) return;
        View child = scrollView.getChildAt(0);
        if (child != null && scrollView.getScrollY() + scrollView.getHeight() >= child.getHeight() - dp(500)) {
            appendLibraryGroups(libraryMode == 1 ? 24 : 12);
        }
    }

    private void appendLibraryGroups(int count) {
        int end = Math.min(libraryGroupsShown + count, libraryGroupKeys.size());
        if (libraryMode == 1) showAlbumGrid(libraryGroupsContainer, libraryGroupKeys, libraryGroupsShown, end);
        else showArtistList(libraryGroupsContainer, libraryGroupKeys, libraryGroupsShown, end);
        libraryGroupsShown = end;
        if (librarySearchOpen) librarySearchLimit = Math.max(30, end);
        else libraryShown = end;
        if (scrollView != null) scrollView.post(this::scheduleVisibleArtwork);
    }

    private void showArtistList(LinearLayout parent, List<String> keys, int start, int end) {
        for (int i = start; i < end; i++) {
            String artist = keys.get(i);
            View item = artistRow(parent, artist, libraryIndex.artists.get(artist).size(), libraryIndex.artistCovers.get(artist));
            item.setOnClickListener(v -> openLibraryGroup(artist));
        }
    }

    private void openLibraryGroup(String key) {
        clearTrackLocation();
        librarySearchReturn = librarySearchOpen
                ? new LibrarySearchReturn(librarySearchQuery, librarySearchLimit,
                        scrollView == null ? 0 : scrollView.getScrollY(), librarySearchOriginY, libraryShown)
                : null;
        closeLibrarySearch();
        selectedGroup = key;
        expandedArtistAlbums.clear();
        libraryShown = 30;
        render();
    }

    private void restoreLibrarySearch() {
        LibrarySearchReturn previous = librarySearchReturn;
        librarySearchReturn = null;
        librarySearchOpen = true;
        focusLibrarySearch = false;
        librarySearchQuery = previous.query;
        librarySearchLimit = previous.limit;
        librarySearchOriginY = previous.originY;
        libraryShown = previous.libraryShown;
        render();
        ScrollView results = scrollView;
        if (results != null) results.post(() -> results.scrollTo(0, previous.scrollY));
    }

    private static final class LibrarySearchReturn {
        final String query;
        final int limit, scrollY, originY, libraryShown;

        LibrarySearchReturn(String query, int limit, int scrollY, int originY, int libraryShown) {
            this.query = query;
            this.limit = limit;
            this.scrollY = scrollY;
            this.originY = originY;
            this.libraryShown = libraryShown;
        }
    }

    private View artistRow(LinearLayout parent, String artist, int trackCount, ArrayList<LibraryStore.Song> albums) {
        LinearLayout item = libraryRow(parent);
        CoverLoad collageLoad = albums != null && albums.size() > 1 ? CoverLoad.PREVIEW : CoverLoad.FULL;
        item.addView(artistCollage(albums, dp(60), collageLoad, null),
                new LinearLayout.LayoutParams(dp(60), dp(60)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(12), 0, 0, 0);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        addText(labels, artist, 14, palette.text, true, 0, 3).setMaxLines(2);
        addText(labels, UiText.tracks(trackCount), 12, palette.muted, false, 0, 0).setMaxLines(1);
        addLibraryChevron(item, LibraryIconView.CHEVRON_RIGHT);
        return item;
    }

    private FrameLayout artistCollage(List<LibraryStore.Song> albums, int side, CoverLoad load,
                                      java.util.function.Consumer<Bitmap> artworkReady) {
        FrameLayout collage = new FrameLayout(this);
        collage.setBackground(rounded(palette.panel, 7));
        collage.setClipToOutline(true);
        int count = Math.min(4, albums.size());
        int gap = dp(2);
        int tileSide = count == 1 ? side : (side - gap) / 2;
        for (int i = 0; i < count; i++) {
            LibraryStore.Song song = albums.get(i);
            FrameLayout tile = albumCover(LibraryIndex.albumKey(song), song,
                    load, i == 0 ? artworkReady : null);
            FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(tileSide, tileSide);
            position.leftMargin = count == 3 && i == 2 ? (side - tileSide) / 2 : (i % 2) * (tileSide + gap);
            position.topMargin = count == 2 ? (side - tileSide) / 2 : (i / 2) * (tileSide + gap);
            collage.addView(tile, position);
        }
        return collage;
    }

    private void showArtistAlbums(String artist) {
        List<String> albums = libraryIndex.artistAlbums.get(artist);
        if (albums == null) return;
        ArtistAlbumsContent screen = new ArtistAlbumsContent(this, palette, albums,
                libraryIndex, expandedArtistAlbums, this::albumCover,
                (parent, tracks) -> appendArtistAlbumTracks(parent, tracks, 0));
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
    }

    private void appendArtistAlbumTracks(LinearLayout parent, List<LibraryStore.Song> tracks, int start) {
        int end = Math.min(Math.max(start + 30, highlightedTrackLimit(tracks)), tracks.size());
        for (int i = start; i < end; i++) {
            int index = i;
            LibraryStore.Song song = tracks.get(i);
            bindTrackRow(songRow(parent, song), song, () -> playSongs(tracks, index, 2));
        }
        if (end < tracks.size()) {
            action(parent, UiText.get(R.string.hifi_show_more_c6826c), () -> {
                parent.removeViewAt(parent.getChildCount() - 1);
                appendArtistAlbumTracks(parent, tracks, end);
            }, false, -1, 4);
        }
        parent.post(this::scheduleVisibleArtwork);
    }

    private void showAlbumGrid(LinearLayout parent, List<String> keys, int start, int end) {
        LibraryAlbumGrid.append(parent, keys, start, end, libraryIndex, palette,
                this::albumCover, this::openLibraryGroup);
    }

    private enum CoverLoad { FULL, PREVIEW, CACHED }

    private FrameLayout albumCover(String albumKey, LibraryStore.Song song) {
        return albumCover(albumKey, song, CoverLoad.FULL, null);
    }

    private FrameLayout albumCover(String albumKey, LibraryStore.Song song, CoverLoad load,
                                   java.util.function.Consumer<Bitmap> artworkReady) {
        ArrayList<LibraryStore.Song> albumSongs = libraryIndex.albums.get(albumKey);
        LibraryStore.Song artSong = albumSongs == null || albumSongs.isEmpty() ? song : albumSongs.get(0);
        String cacheKey = artworkKey(albumKey, artSong);
        FrameLayout cover = new FrameLayout(this);
        cover.setBackground(rounded(palette.panel, 5));
        cover.setClipToOutline(true);
        ImageView image = new ImageView(this);
        image.setTag(artworkReady);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AlbumArtwork.show(image, null);
        cover.addView(image, new FrameLayout.LayoutParams(-1, -1));
        requestAlbumArtwork(cacheKey, artSong, libraryIndex.albumArtUris.get(albumKey), image, load);
        return cover;
    }

    private String artworkKey(String albumKey, LibraryStore.Song song) {
        return albumKey + "|" + song.uri + "|" + song.modified;
    }

    private void requestAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image, CoverLoad load) {
        image.setTag(R.id.hifi_artwork_key, key);
        Bitmap cached = albumArtwork.get(key);
        if (cached != null) {
            displayCover(image, cached);
            return;
        }
        Bitmap thumbnail = previewArtwork.get(key);
        if (thumbnail != null) {
            displayCover(image, thumbnail);
            if (load != CoverLoad.FULL) return;
        }
        if (missingAlbumArtwork.contains(key)) {
            notifyCoverReady(image, null);
            return;
        }
        if (load == CoverLoad.CACHED) return;
        deferredArtwork.add(new ArtworkRequest(key, song, albumArtUri, image, load));
    }

    private void displayCover(ImageView image, Bitmap bitmap) {
        AlbumArtwork.show(image, bitmap);
        notifyCoverReady(image, bitmap);
    }

    @SuppressWarnings("unchecked")
    private void notifyCoverReady(ImageView image, Bitmap bitmap) {
        if (image.getTag() != null) {
            ((java.util.function.Consumer<Bitmap>) image.getTag()).accept(bitmap);
        }
    }

    private void scheduleVisibleArtwork() {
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
            if (request.load == CoverLoad.PREVIEW) {
                if (!showOrLoadPreview(request)) { i++; continue; }
                deferredArtwork.remove(i);
            } else {
                deferredArtwork.remove(i);
                startAlbumArtwork(request.key, request.song, request.albumArtUri, request.image);
            }
        }
    }

    private boolean showOrLoadPreview(ArtworkRequest request) {
        if (previewLoader == null) return false;
        return previewLoader.request(previewSource(request.key, request.song, request.albumArtUri), bitmap -> {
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

    private CoverPreviewLoader.Source previewSource(String key, LibraryStore.Song song, Uri albumArtUri) {
        return new CoverPreviewLoader.Source(key, () -> {
            byte[] jpeg = artworkDatabase.get(key);
            if (jpeg != null) {
                if (jpeg.length == 0) return null;
                Bitmap stored = CoverDecoder.preview(jpeg);
                if (stored != null) return stored;
            }
            // Track artwork is already stored during scanning; use it before
            // asking MediaStore or reopening the original audio file.
            byte[] track = song.size > 0 && song.modified > 0
                    ? artworkDatabase.getTrackCover(song.uri.toString(), song.size, song.modified) : null;
            Bitmap bitmap = track == null ? null : CoverDecoder.preview(track);
            if (bitmap == null && albumArtUri != null) bitmap = CoverDecoder.content(this, albumArtUri, PREVIEW_COVER_EDGE);
            if (bitmap == null && track == null) {
                bitmap = CoverDecoder.preview(CoverDecoder.embeddedPicture(this, song.uri));
            }
            return bitmap;
        });
    }

    private List<LibraryStore.Song> collectionArtworkSongs(int section, int index) {
        int count = section == 0 ? libraryIndex.titleSortedSongs.size()
                : section == 2 ? libraryIndex.artistKeys.size() : libraryIndex.albumKeys.size();
        if (index < 0 || index >= count) return java.util.Collections.emptyList();
        if (section == 2) {
            List<LibraryStore.Song> songs = libraryIndex.artistCovers.get(libraryIndex.artistKeys.get(index));
            return songs.subList(0, Math.min(4, songs.size()));
        }
        return java.util.Collections.singletonList(carouselSong(section, index));
    }

    private void addCollectionSources(List<CoverPreviewLoader.Source> list, HashSet<String> seen,
                                      int section, int index) {
        for (LibraryStore.Song song : collectionArtworkSongs(section, index)) {
            String album = LibraryIndex.albumKey(song);
            List<LibraryStore.Song> songs = libraryIndex.albums.get(album);
            LibraryStore.Song source = songs == null || songs.isEmpty() ? song : songs.get(0);
            String key = artworkKey(album, source);
            if (seen.add(key)) list.add(previewSource(key, source, libraryIndex.albumArtUris.get(album)));
        }
    }

    private boolean collectionArtworkReady(int section, int index) {
        for (LibraryStore.Song song : collectionArtworkSongs(section, index)) {
            String album = LibraryIndex.albumKey(song);
            List<LibraryStore.Song> songs = libraryIndex.albums.get(album);
            LibraryStore.Song source = songs == null || songs.isEmpty() ? song : songs.get(0);
            String key = artworkKey(album, source);
            if (previewArtwork.get(key) == null && albumArtwork.get(key) == null
                    && !missingAlbumArtwork.contains(key)) return false;
        }
        return true;
    }

    private void prepareCollectionArtwork(int section, int index, int direction) {
        if (previewLoader == null || page != COLLECTION || !activityVisible) return;
        ArrayList<CoverPreviewLoader.Source> targets = new ArrayList<>(), nearby = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        addCollectionSources(targets, seen, section, index);
        int forward = direction == 0 ? 1 : direction;
        addCollectionSources(nearby, seen, section, index + forward);
        addCollectionSources(nearby, seen, section, index - forward);
        addCollectionSources(nearby, seen, section, index + 2 * forward);
        previewLoader.prepare(targets, nearby);
    }

    private void startAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image) {
        if (isDestroyed() || albumArtworkExecutor.isShutdown()) return;
        Bitmap cached = albumArtwork.get(key);
        if (cached != null) {
            displayCover(image, cached);
            return;
        }
        if (missingAlbumArtwork.contains(key)) return;
        ArrayList<ImageView> pending = albumArtworkPending.get(key);
        if (pending != null) { pending.add(image); return; }
        pending = new ArrayList<>();
        pending.add(image);
        albumArtworkPending.put(key, pending);
        albumArtworkExecutor.execute(() -> {
            Bitmap result = loadAlbumArtwork(key, song, albumArtUri);
            uiHandler.post(() -> {
                ArrayList<ImageView> waiting = albumArtworkPending.remove(key);
                if (waiting == null || isFinishing() || isDestroyed()) return;
                if (result == null) {
                    missingAlbumArtwork.add(key);
                } else {
                    albumArtwork.put(key, result);
                }
                for (ImageView target : waiting) {
                    if (!target.isAttachedToWindow()
                            || !Objects.equals(target.getTag(R.id.hifi_artwork_key), key)) continue;
                    if (result != null) displayCover(target, result);
                    else if (target.getDrawable() == null) notifyCoverReady(target, null);
                }
                if (collectionSliderDragging) scheduleVisibleArtwork();
            });
        });
    }

    private static final class ArtworkRequest {
        final String key;
        final LibraryStore.Song song;
        final Uri albumArtUri;
        final ImageView image;
        final CoverLoad load;
        ArtworkRequest(String key, LibraryStore.Song song, Uri albumArtUri, ImageView image, CoverLoad load) {
            this.key = key;
            this.song = song;
            this.albumArtUri = albumArtUri;
            this.image = image;
            this.load = load;
        }
    }

    private Bitmap loadAlbumArtwork(String key, LibraryStore.Song song, Uri albumArtUri) {
        byte[] stored = null;
        try { stored = artworkDatabase.get(key); } catch (Exception ignored) { }
        if (stored != null) {
            if (stored.length == 0) return null;
            Bitmap decoded = BitmapFactory.decodeByteArray(stored, 0, stored.length);
            if (decoded != null) return decoded;
            try { artworkDatabase.delete(key); } catch (Exception ignored) { }
        }
        File cached = artworkCacheFile(key);
        File missing = new File(cached.getPath() + ".none");
        if (missing.isFile()) {
            try { artworkDatabase.put(key, new byte[0]); } catch (Exception ignored) { }
            missing.delete();
            return null;
        }
        if (cached.isFile()) {
            Bitmap saved = BitmapFactory.decodeFile(cached.getAbsolutePath());
            if (saved != null) {
                storeAlbumArtwork(key, saved);
                cached.delete();
                return saved;
            }
            cached.delete();
        }
        Bitmap bitmap = null;
        boolean inspected = false;
        if (albumArtUri != null) {
            bitmap = CoverDecoder.content(this, albumArtUri, 320);
        }
        if (bitmap == null) {
            try {
                bitmap = loadTrackArtwork(song, 320);
                inspected = true;
            } catch (RuntimeException ignored) { }
        }
        if (bitmap != null && Math.max(bitmap.getWidth(), bitmap.getHeight()) > 320) {
            float scale = 320f / Math.max(bitmap.getWidth(), bitmap.getHeight());
            Bitmap smaller = Bitmap.createScaledBitmap(bitmap,
                    Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (smaller != bitmap) bitmap.recycle();
            bitmap = smaller;
        }
        if (bitmap != null) {
            storeAlbumArtwork(key, bitmap);
        } else if (inspected) {
            try { artworkDatabase.put(key, new byte[0]); } catch (Exception ignored) { }
        }
        return bitmap;
    }

    private Bitmap loadTrackArtwork(LibraryStore.Song song, int targetEdge) {
        byte[] cached = null;
        if (song.size > 0 && song.modified > 0) {
            try { cached = artworkDatabase.getTrackCover(song.uri.toString(), song.size, song.modified); }
            catch (RuntimeException ignored) { }
        }
        if (cached != null) {
            if (cached.length == 0) return null;
            Bitmap bitmap = CoverDecoder.embedded(cached, targetEdge);
            if (bitmap != null) return bitmap;
        }
        return CoverDecoder.embedded(CoverDecoder.embeddedPicture(this, song.uri), targetEdge);
    }

    private void storeAlbumArtwork(String key, Bitmap bitmap) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, bytes)) {
            byte[] jpeg = bytes.toByteArray();
            Bitmap thumbnail = CoverDecoder.preview(jpeg);
            if (thumbnail != null) previewArtwork.put(key, thumbnail);
            try { artworkDatabase.put(key, jpeg); } catch (Exception ignored) { }
        }
    }

    private File artworkCacheFile(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            char[] hex = "0123456789abcdef".toCharArray();
            StringBuilder name = new StringBuilder(digest.length * 2 + 4);
            for (byte value : digest) {
                name.append(hex[(value >> 4) & 15]);
                name.append(hex[value & 15]);
            }
            return new File(new File(getCacheDir(), "album-art"), name + ".jpg");
        } catch (Exception e) {
            return new File(new File(getCacheDir(), "album-art"), Integer.toHexString(key.hashCode()) + ".jpg");
        }
    }

    private LinearLayout libraryRow(LinearLayout parent) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(8), dp(7), dp(8), dp(7));
        item.setBackground(dividerBackground());
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.bottomMargin = dp(6);
        parent.addView(item, spacing);
        return item;
    }

    private View addLibraryChevron(LinearLayout parent, int kind) {
        View icon = new LibraryIconView(this, kind, Palette.ICON);
        parent.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        return icon;
    }

    private View songRow(LinearLayout parent, LibraryStore.Song song) {
        LinearLayout item = libraryRow(parent);
        if (selectingTracks) {
            TextView check = text("", 19, Palette.ICON, true);
            check.setGravity(Gravity.CENTER);
            item.addView(check, new LinearLayout.LayoutParams(dp(29), dp(48)));
        }
        item.addView(albumCover(LibraryIndex.albumKey(song), song), new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(11), 0, 0, 0);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = addText(labels, song.title, 14, palette.text, true, 0, 3);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String subtitle = song.artist.isEmpty() ? song.album : song.album.isEmpty()
                ? song.artist : song.artist + " · " + song.album;
        TextView detail = addText(labels, subtitle.isEmpty() ? UiText.get(R.string.hifi_audio_file_e5f035) : subtitle, 12, palette.muted, false, 0, 0);
        detail.setMaxLines(1);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        item.addView(trackQualityBadge(song), new LinearLayout.LayoutParams(dp(32), dp(22)));
        if (selectingTracks) updateSelectedTrackRow(item, song);
        else addTrackMenu(item, song.uri.toString(), song.title, -1, 0, 0);
        if (!selectingTracks && song.uri.toString().equals(revealedTrackUri)) {
            GradientDrawable highlight = rounded(palette.art, 12);
            highlight.setStroke(dp(1), palette.accent);
            item.setBackground(highlight);
            item.setSelected(true);
            if (revealTrackPending) {
                revealTrackPending = false;
                item.post(() -> {
                    if (item.isAttachedToWindow()) item.requestRectangleOnScreen(
                            new android.graphics.Rect(0, 0, item.getWidth(), item.getHeight()), true);
                });
            }
        }
        return item;
    }

    private TextView trackQualityBadge(LibraryStore.Song song) {
        TextView badge = text("", 10, palette.muted, true);
        badge.setGravity(Gravity.CENTER);
        bindTrackQualityBadge(badge, song);
        return badge;
    }

    private void bindTrackQualityBadge(TextView badge, LibraryStore.Song song) {
        int quality = song == null ? 0 : song.qualityClass;
        badge.setText(quality == 2 ? "HR" : quality == 1 ? "SR" : "?");
        badge.setTextColor(quality == 2 ? palette.background : palette.muted);
        GradientDrawable shape = rounded(quality == 2 ? Palette.HI_RES : palette.background, 5);
        if (quality != 2) shape.setStroke(dp(1), palette.line);
        badge.setBackground(shape);
        badge.setContentDescription(quality == 2 ? "Hi-Res" : quality == 1 ?
                UiText.get(R.string.hifi_standard_quality_b27243) : UiText.get(R.string.hifi_quality_not_determined_yet_0d8105));
    }

    private void playSongs(List<LibraryStore.Song> selectedSongs, int index, int sourceMode) {
        ArrayList<String> queue = new ArrayList<>();
        for (LibraryStore.Song song : selectedSongs) queue.add(song.uri.toString());
        playQueue(queue, index, sourceMode);
    }

    private void playQueue(ArrayList<String> queue, int index, int sourceMode) {
        if (queue.isEmpty() || index < 0 || index >= queue.size()) return;
        if (playerBinder == null) {
            message(UiText.get(R.string.hifi_please_wait_the_player_is_starting_c66e4e));
            return;
        }
        // All queue writes go through the service, including replacing an existing queue.
        startService(new Intent(this, PlayerService.class));
        int originPage = page;
        playerBinder.replaceQueue(queue, index).thenAccept(saved -> {
            if (isFinishing() || isDestroyed()) return;
            if (!saved) {
                showQueueEditResult(false, null);
                return;
            }
            followedTrackUri = "";
            localStarting = true;
            uiHandler.removeCallbacks(finishLocalStart);
            uiHandler.postDelayed(finishLocalStart, 4000);
            selectPlaybackSource();
            collectionMode = sourceMode;
            prefs.edit().putInt("collection_mode", sourceMode).apply();
            if (page == originPage && page != LIBRARY) openPlayer(true);
        });
    }

    private String libraryPermission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasLibraryPermission() {
        return checkSelfPermission(libraryPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean usingLocalLibrary() {
        return treeUri != null && prefs.getString("library_source", "").equals(treeUri.toString());
    }

    private void requestLibraryPermission() {
        requestPermissions(new String[]{libraryPermission()}, LIBRARY_PERMISSION);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if (requestCode == LIBRARY_PERMISSION) {
            boolean showScan = openScanAfterAccess;
            openScanAfterAccess = false;
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (showScan) openLibraryScanDialog(true);
                else loadLibrary();
            }
            render();
        } else if (requestCode == BLUETOOTH_PERMISSION) {
            if (hasBluetoothPermission()) refreshBluetoothDevices();
            if (playerBinder != null) playerBinder.refreshBluetoothRemote();
            if (page == BLUETOOTH) render();
        } else if (requestCode == DISCOVERABLE_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                requestBluetoothDiscoverable(20);
            } else message(UiText.get(R.string.hifi_bluetooth_visibility_requires_nearby_devices_permission_f91cac));
        } else if (requestCode == WIFI_SCAN_PERMISSION && page == WIFI) {
            loadWifiNetworks(true);
        }
    }

    private void loadLibrary() {
        loadLibrary(true);
    }

    private void loadLibrary(boolean fillMediaCache) {
        if (libraryLoading) return;
        boolean localIndex = usingLocalLibrary();
        if (!localIndex && !hasLibraryPermission()) {
            if (scanDialogAwaitingLibrary) {
                scanDialogAwaitingLibrary = false;
                updateScanDialog(scanDialogForMediaStore, 0, 0, true, UiText.get(R.string.hifi_no_library_access_b7dfe1));
            }
            return;
        }
        boolean finalizingScan = scanDialogAwaitingLibrary;
        String source = localIndex ? treeUri.toString() : null;
        libraryLoading = true;
        libraryExecutor.execute(() -> {
            LibraryIndex prepared;
            try {
                ArrayList<LibraryStore.Song> found = localIndex
                        ? libraryDatabase.load(source) : LibraryStore.load(this);
                prepared = new LibraryIndex(found, LibraryIndex.loadAlbumArtUris(this));
            } catch (RuntimeException e) {
                android.util.Log.w("HiFiMusicDb", "Cannot prepare the library", e);
                uiHandler.post(() -> {
                    libraryLoading = false;
                    mediaScanRequested = scanDialogAwaitingLibrary = false;
                    updateScanDialog(scanDialogForMediaStore, 0, 0, true, UiText.get(R.string.hifi_could_not_load_library_f7be0c));
                });
                return;
            }
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                libraryLoading = false;
                String currentSource = usingLocalLibrary() ? treeUri.toString() : null;
                if (!Objects.equals(source, currentSource)) {
                    loadLibrary();
                    return;
                }
                collectionSelector = null;
                libraryIndex = prepared;
                followTrackAlbum();
                libraryLoaded = true;
                if (page == COLLECTION || page == HOME || page == LIBRARY || page == QUEUE) renderPreservingScroll();
                if (scanDialogAwaitingLibrary) {
                    if (!finalizingScan) {
                        loadLibrary(false);
                        return;
                    }
                    scanDialogAwaitingLibrary = false;
                    boolean automatic = scanDialogForMediaStore;
                    updateScanDialog(automatic, automatic ? mediaScanDone : scanProgress,
                            automatic ? mediaScanTotal : 0, true, "");
                }
                if (localIndex && !scanRunning && source.equals(treeUri.toString())) startQualityBackfill(source);
                boolean autoScanEnabled = prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) == SCAN_ENABLED;
                if (!localIndex && !mediaScanRunning
                        && (mediaScanRequested || (fillMediaCache && autoScanEnabled))) {
                    mediaScanRequested = false;
                    startMediaCacheFill(prepared);
                }
                if (automaticLibraryReloadPending) {
                    automaticLibraryReloadPending = false;
                    scheduleAutomaticLibraryRefresh();
                }
            });
        });
    }

    private void cancelMediaCacheFill() {
        mediaScanRunning = false;
        if (mediaCacheCancellation != null) mediaCacheCancellation.cancel();
        for (Future<?> task : mediaCacheTasks) task.cancel(true);
        for (CancellationSignal signal : mediaCacheSignals) signal.cancel();
        mediaCacheTasks.clear();
        mediaCacheSignals.clear();
    }

    private void startMediaCacheFill(LibraryIndex snapshot) {
        cancelMediaCacheFill();
        mediaScanDone = 0;
        mediaScanTotal = snapshot.songs.size();
        if (snapshot.songs.isEmpty()) {
            updateScanDialog(true, 0, 0, true, UiText.get(R.string.hifi_no_music_found_yet_68b932));
            return;
        }
        updateScanDialog(true, 0, mediaScanTotal, false, "");
        mediaScanRunning = true;
        CancellationSignal cancellation = new CancellationSignal();
        mediaCacheCancellation = cancellation;
        int workerCount = Math.min(MEDIA_SCAN_WORKERS, snapshot.songs.size());
        AtomicInteger nextIndex = new AtomicInteger();
        AtomicInteger processed = new AtomicInteger();
        AtomicInteger updated = new AtomicInteger();
        AtomicInteger workersLeft = new AtomicInteger(workerCount);
        for (int worker = 0; worker < workerCount; worker++) {
            CancellationSignal workerSignal = new CancellationSignal();
            mediaCacheSignals.add(workerSignal);
            mediaCacheTasks.add(mediaCacheExecutor.submit(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                boolean loggedFailure = false;
                try {
                    while (!Thread.currentThread().isInterrupted() && !workerSignal.isCanceled()) {
                        int index = nextIndex.getAndIncrement();
                        if (index >= snapshot.songs.size()) break;
                        try {
                            if (metadataStore.warmMediaStoreTrack(snapshot.songs.get(index), workerSignal)
                                    && updated.incrementAndGet() == 50) refreshCachedLibrary(cancellation);
                        } catch (OperationCanceledException e) {
                            break;
                        } catch (RuntimeException e) {
                            if (!loggedFailure)
                                android.util.Log.w("HiFiMusicDb", "Cannot warm some MediaStore entries", e);
                            loggedFailure = true;
                        }
                        int done = processed.incrementAndGet();
                        if (done == 1 || done % 25 == 0) reportMediaScanProgress(cancellation, done, false);
                    }
                } finally {
                    if (workersLeft.decrementAndGet() == 0 && !cancellation.isCanceled()) {
                        reportMediaScanProgress(cancellation, processed.get(), true);
                        if (updated.get() > 0) refreshCachedLibrary(cancellation);
                    }
                }
            }));
        }
    }

    private void reportMediaScanProgress(CancellationSignal cancellation, int processed, boolean finished) {
        uiHandler.post(() -> {
            if (!mediaScanRunning || mediaCacheCancellation != cancellation || cancellation.isCanceled()
                    || isFinishing() || isDestroyed()) return;
            mediaScanDone = Math.max(mediaScanDone, processed);
            mediaScanRunning = !finished;
            if (finished && scanDialog != null && scanDialogForMediaStore) {
                awaitScannedLibrary();
            } else {
                updateScanDialog(true, mediaScanDone, mediaScanTotal, finished, "");
            }
        });
    }

    private void refreshCachedLibrary(CancellationSignal cancellation) {
        uiHandler.post(() -> {
            if (mediaCacheCancellation == cancellation && !cancellation.isCanceled()
                    && !isFinishing() && !isDestroyed() && !usingLocalLibrary()) loadLibrary(false);
        });
    }

    private void startQualityBackfill(String source) {
        if (qualityTask != null && !qualityTask.isDone()) return;
        qualityTask = qualityExecutor.submit(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            int total = libraryDatabase.countMissingQuality(source);
            if (total == 0) {
                libraryDatabase.backfillTrackDetails(source, metadataStore);
                return;
            }
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed() || !source.equals(treeUri.toString())) return;
                qualityDone = 0;
                qualityTotal = total;
                if (librarySummaryView != null) librarySummaryView.setText(librarySummary());
            });
            try {
                libraryDatabase.backfillQuality(getApplicationContext(), source, count ->
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed() || !source.equals(treeUri.toString())) return;
                            qualityDone = count;
                            if (librarySummaryView != null) librarySummaryView.setText(librarySummary());
                        }));
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || !source.equals(treeUri.toString())) return;
                    qualityDone = qualityTotal = 0;
                    loadLibrary();
                });
                libraryDatabase.backfillTrackDetails(source, metadataStore);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }


    private void offerFirstLibraryScan() {
        if (firstLibraryScanDialog != null || isFinishing()
                || prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) != SCAN_OFFER_PENDING) return;
        Dialog dialog = new Dialog(this);
        firstLibraryScanDialog = dialog;
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_scan_the_library_885180));
        addText(body, UiText.get(R.string.hifi_hi_fi_control_will_prepare_tags_quality_information_and_artwork_f_a44ff3),
                15, palette.muted, false, 8, 12);
        menuAction(body, UiText.get(R.string.hifi_scan_75168b), () -> {
            prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED).apply();
            dialog.dismiss();
            openLibraryScanDialog();
        });
        menuAction(body, UiText.get(R.string.hifi_later_7996f7), dialog::dismiss);
        dialog.setOnDismissListener(ignored -> {
            if (firstLibraryScanDialog != dialog) return;
            firstLibraryScanDialog = null;
            if (prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) == SCAN_OFFER_PENDING)
                prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_DEFERRED).apply();
        });
        showMenuSheet(dialog, body);
    }

    private void openLibraryScanDialog() {
        openLibraryScanDialog(!scanRunning && !usingLocalLibrary());
    }

    private void openLibraryScanDialog(boolean automatic) {
        if (scanDialog != null) return;
        closeMainMenu();
        if (automatic ? !hasLibraryPermission() : !hasFolderAccess()) {
            openScanAfterAccess = true;
            if (automatic) requestLibraryPermission();
            else pickFolder();
            return;
        }
        Dialog dialog = new Dialog(this);
        scanDialog = dialog;
        scanDialogForMediaStore = automatic;
        scanDialogFinished = false;
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_library_scan_ad8b51));
        scanDialogStatus = addText(body, "", 15, palette.text, false, 8, 12);
        scanDialogStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        scanDialogProgress = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        scanDialogProgress.setProgressTintList(ColorStateList.valueOf(palette.accent));
        scanDialogProgress.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
        body.addView(scanDialogProgress, new LinearLayout.LayoutParams(-1, dp(12)));
        scanDialogDone = menuOption(body, UiText.get(R.string.hifi_done_ef05d5), -1, false, dialog::dismiss);
        scanDialogDone.setVisibility(View.GONE);
        dialog.setOnDismissListener(ignored -> {
            if (scanDialog != dialog) return;
            scanDialog = null;
            scanDialogStatus = null;
            scanDialogProgress = null;
            scanDialogDone = null;
            scanDialogAwaitingLibrary = false;
        });
        showMenuSheet(dialog, body, false);
        if (automatic && mediaScanRunning) {
            updateScanDialog(true, mediaScanDone, mediaScanTotal, false, "");
        } else if (!automatic && scanRunning) {
            updateScanDialog(false, scanProgress, 0, false, "");
        } else {
            updateScanDialog(automatic, 0, 0, false, "");
            if (automatic) {
                prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED).apply();
                mediaScanRequested = true;
                loadLibrary();
            } else {
                startLibraryScan();
            }
        }
    }

    private void awaitScannedLibrary() {
        scanDialogAwaitingLibrary = true;
        setTextIfChanged(scanDialogStatus, UiText.get(R.string.hifi_updating_library_b6d2c8));
        scanDialogProgress.setIndeterminate(true);
        loadLibrary(false);
    }

    private void updateScanDialog(boolean automatic, int count, int total, boolean finished, String error) {
        if (scanDialog == null || scanDialogForMediaStore != automatic || scanDialogFinished) return;
        scanDialogFinished = finished;
        if (finished) {
            scanDialog.setCancelable(true);
            scanDialog.setCanceledOnTouchOutside(true);
            scanDialogDone.setVisibility(View.VISIBLE);
            scanDialogDone.requestFocus();
        }
        String heading = error.isEmpty() ? finished ? UiText.get(R.string.hifi_scan_complete_4c1810) : UiText.get(R.string.hifi_scanning_3839a1) : error;
        String countLabel = total > 0 ? count + UiText.get(R.string.hifi_of_e029cc) + total : Integer.toString(count);
        setTextIfChanged(scanDialogStatus, heading + UiText.get(R.string.hifi_tracks_scanned_575667) + countLabel);
        scanDialogProgress.setVisibility(finished ? View.GONE : View.VISIBLE);
        scanDialogProgress.setIndeterminate(total <= 0);
        if (total > 0) {
            scanDialogProgress.setMax(total);
            scanDialogProgress.setProgress(count);
        }
    }

    private void startLibraryScan() {
        if (scanRunning || !hasFolderAccess()) return;
        cancelMediaCacheFill();
        if (qualityTask != null) qualityTask.cancel(true);
        qualityDone = qualityTotal = 0;
        Uri selectedTree = treeUri;
        scanRunning = true;
        scanProgress = 0;
        scanError = "";
        render();
        scanExecutor.execute(() -> {
            try {
                int count = libraryDatabase.scan(getApplicationContext(), selectedTree, progress ->
                        uiHandler.post(() -> {
                            if (!selectedTree.equals(treeUri) || isFinishing()) return;
                            scanProgress = progress;
                            updateScanDialog(false, progress, 0, false, "");
                            if (page == LIBRARY && (libraryMode == -1
                                    || (libraryMode == LIBRARY_FOLDERS && folderStack.isEmpty())) && progress % 200 == 0) render();
                        }));
                uiHandler.post(() -> {
                    if (isFinishing()) return;
                    scanRunning = false;
                    if (!selectedTree.equals(treeUri)) {
                        loadLibrary();
                        return;
                    }
                    prefs.edit().putString("library_source", selectedTree.toString()).apply();
                    scanProgress = count;
                    updateScanDialog(false, count, 0, true, "");
                    libraryLoaded = false;
                    albumArtwork.evictAll();
                    missingAlbumArtwork.clear();
                    loadLibrary();
                    render();
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing()) return;
                    scanRunning = false;
                    if (!selectedTree.equals(treeUri)) {
                        loadLibrary();
                        return;
                    }
                    scanError = UiText.get(R.string.hifi_scan_incomplete_23612f) + e.getMessage();
                    updateScanDialog(false, scanProgress, 0, true, scanError);
                    render();
                });
            }
        });
    }

    private void showOutputPicker() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_output_75cd24));
        DlnaDiscovery.Renderer connected = playerBinder == null ? null : playerBinder.currentOutput();
        menuOption(body, UiText.get(R.string.hifi_this_player_3fde8d), -1, connected == null, () -> {
            dialog.dismiss();
            if (playerBinder != null) playerBinder.selectOutput(null);
        });
        if (connected != null) {
            menuOption(body, connected.name, -1, true, dialog::dismiss);
            menuOption(body, UiText.get(R.string.hifi_output_volume_0d7b5b) + connected.name, LibraryIconView.VOLUME,
                    false, () -> { dialog.dismiss(); showCompactVolume(); });
            final View[] refresh = new View[1];
            refresh[0] = menuOption(body, UiText.get(R.string.hifi_refresh_list_163a01), LibraryIconView.SEARCH,
                    false, () -> {
                        body.removeView(refresh[0]);
                        searchOutputsInMenu(dialog, body, connected.udn);
                    });
            showMenuSheet(dialog, body);
        } else {
            showMenuSheet(dialog, body);
            searchOutputsInMenu(dialog, body, "");
        }
    }

    private String dlnaDefaultVolumeLabel() {
        int level = prefs.getInt("dlna_default_volume", -1);
        return level < 0 ? UiText.get(R.string.hifi_do_not_set_6058dd) : level + " / 100";
    }

    private void showDlnaDefaultVolume() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_initial_dlna_volume_001490));
        TextView hint = addText(body,
                UiText.get(R.string.hifi_applied_before_the_first_playback_on_a_new_output_if_the_device_s_a552dc),
                14, palette.muted, false, 4, 12);
        hint.setPadding(dp(10), 0, dp(10), 0);
        int saved = prefs.getInt("dlna_default_volume", -1);
        SeekBar slider = new SeekBar(this);
        slider.setMax(100);
        slider.setProgress(saved < 0 ? 30 : saved);
        tintSlider(slider);
        TextView value = addText(body, slider.getProgress() + " / 100", 16, palette.text, true, 6, 2);
        value.setPadding(dp(10), 0, dp(10), 0);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int level, boolean fromUser) {
                value.setText(level + " / 100");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        body.addView(slider, new LinearLayout.LayoutParams(-1, dp(45)));
        menuOption(body, UiText.get(R.string.hifi_save_b4d30c), LibraryIconView.CHECK, false, () -> {
            prefs.edit().putInt("dlna_default_volume", slider.getProgress()).apply();
            dialog.dismiss();
            if (page == AUDIO) renderPreservingScroll();
        });
        menuOption(body, UiText.get(R.string.hifi_do_not_set_6058dd), -1, saved < 0, () -> {
            prefs.edit().remove("dlna_default_volume").apply();
            dialog.dismiss();
            if (page == AUDIO) renderPreservingScroll();
        });
        showMenuSheet(dialog, body);
    }

    private void searchOutputsInMenu(Dialog dialog, LinearLayout body, String shownUdn) {
        LinearLayout searching = row();
        searching.setGravity(Gravity.CENTER_VERTICAL);
        searching.setPadding(dp(14), dp(7), dp(10), dp(7));
        searching.setMinimumHeight(dp(49));
        android.widget.ProgressBar spinner = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleSmall);
        searching.addView(spinner, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView searchLabel = text(UiText.get(R.string.hifi_searching_for_devices_0e6462), 15, palette.muted, false);
        LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-2, -2);
        labelSize.leftMargin = dp(12);
        searching.addView(searchLabel, labelSize);
        body.addView(searching, new LinearLayout.LayoutParams(-1, -2));
        if (playerBinder == null) {
            spinner.setVisibility(View.GONE);
            searchLabel.setText(UiText.get(R.string.hifi_the_player_is_still_starting_911557));
            return;
        }
        playerBinder.discoverOutputs(found -> {
            if (isFinishing() || !dialog.isShowing()) return;
            body.removeView(searching);
            int added = 0;
            for (DlnaDiscovery.Renderer renderer : found) {
                if (renderer.udn.equals(shownUdn)) continue;
                added++;
                menuOption(body, renderer.name, -1, false, () -> {
                    dialog.dismiss();
                    if (playerBinder != null) playerBinder.selectOutput(renderer);
                });
            }
            if (added == 0) menuOption(body,
                    shownUdn.isEmpty() ? UiText.get(R.string.hifi_no_devices_found_84854d) : UiText.get(R.string.hifi_no_other_devices_d1ae00),
                    -1, false, null);
        }, failure -> {
            if (isFinishing() || !dialog.isShowing()) return;
            spinner.setVisibility(View.GONE);
            searchLabel.setText(UiText.get(R.string.hifi_search_failed_4d688f) + failure);
        });
    }

    private void showPlayerHeader(boolean external) {
        PlayerHeaderContent header = new PlayerHeaderContent(this, palette,
                external && externalSession != null ? externalSession.appLabel : selectedOutputName,
                this::closePlayer, external ? this::showExternalQueue : this::openQueue);
        content.addView(header, new LinearLayout.LayoutParams(-1, dp(HEADER_ROW_HEIGHT_DP)));
        playerSourceTitle = header.sourceTitle;
        if (!external) playerSourceTitle.setOnClickListener(v -> showOutputPicker());
        playerQueueButton = header.queueButton;
        if (external) setExternalQueueEnabled();
    }

    private void setExternalQueueEnabled() {
        if (playerQueueButton == null) return;
        boolean available = externalSession != null && externalSession.hasQueue();
        playerQueueButton.setEnabled(available);
        playerQueueButton.setAlpha(available ? 1f : .35f);
    }

    private void showExternalQueue() {
        ExternalMediaSessions.Session session = externalSession;
        if (session == null) return;
        List<android.media.session.MediaSession.QueueItem> queue = session.queue();
        if (queue.isEmpty()) return;
        CharSequence[] titles = new CharSequence[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            CharSequence title = queue.get(i).getDescription().getTitle();
            titles[i] = title == null ? UiText.get(R.string.hifi_track_1592e7) + (i + 1) : title;
        }
        boolean selectable = session.supports(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM);
        showMenuChoices(UiText.get(R.string.hifi_queue_dc2332) + session.appLabel, titles, -1, selectable ? i -> {
            if (session == externalSession) session.skipTo(queue.get(i).getQueueId());
        } : null);
    }

    private void openPlayerAudioSettings() {
        audioOpenedFromPlayer = true;
        page = AUDIO;
        render();
    }

    private void showHome() {
        applyArtworkColors(artBitmap);
        showPlayerHeader(false);
        NowPlayingContent.State state = new NowPlayingContent.State(artBitmap,
                localTrackTitle(), localTrackArtist(), trackAlbum, playerFileQuality(),
                formatTime(position), formatTime(duration), trackError,
                isHiResQuality(fileQuality), hasKnownTrackQuality(), playing, repeatMode);
        NowPlayingContent screen = new NowPlayingContent(this, palette, playerPalette, state,
                new NowPlayingContent.Callbacks() {
                    @Override public void onLyrics() { showLyrics(); }
                    @Override public void onFavorite() { toggleFavorite(); }
                    @Override public void onOutput() { showOutputPicker(); }
                    @Override public void onMore() {
                        if (!trackUri.isEmpty()) showTrackMenu(trackUri, trackTitle, -1, 0, 0);
                    }
                    @Override public void onAlbum() { showCurrentAlbum(); }
                    @Override public void onSeekChanged(int value) {
                        if (timeView != null) {
                            timeView.setText(formatTime(value));
                            updateDuration(value);
                        }
                    }
                    @Override public void onSeekStart() { scrubbing = true; }
                    @Override public void onSeekStop(int value) {
                        scrubbing = false;
                        Intent command = new Intent(MainActivity.this, PlayerService.class)
                                .setAction(PlayerService.SEEK);
                        command.putExtra(PlayerService.POSITION, value);
                        startService(command);
                    }
                    @Override public void onRemainingTime() {
                        remainingTime = !remainingTime;
                        prefs.edit().putBoolean("remaining_time", remainingTime).apply();
                        updateDuration(position);
                    }
                    @Override public void onRepeat() { cycleRepeat(); }
                    @Override public void onPrevious() { sendPlayer(PlayerService.PREVIOUS); }
                    @Override public void onPlayPause() { toggle(); }
                    @Override public void onNext() { sendPlayer(PlayerService.NEXT); }
                    @Override public void onShuffle() { toggleShuffle(); }
                });
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        artworkView = screen.artwork;
        favoriteButton = screen.favorite;
        qualityView = screen.quality;
        hiResBadge = screen.hiResBadge;
        titleView = screen.title;
        artistView = screen.artist;
        albumView = screen.album;
        progressView = screen.progress;
        timeView = screen.time;
        queuePositionView = screen.queuePosition;
        durationView = screen.duration;
        repeatButton = screen.repeat;
        playButton = screen.play;
        shuffleButton = screen.shuffle;
        installHoldSeek(screen.previous, -1);
        installHoldSeek(screen.next, 1);
        screen.post(() -> {
            if (artworkView != screen.artwork || scrollView == null) return;
            int surroundingHeight = content.getHeight() - screen.getHeight();
            screen.fitToHeight(scrollView.getHeight() - surroundingHeight);
        });
    }

    private void showExternalPlayer() {
        applyArtworkColors(externalArtwork);
        showPlayerHeader(true);
        ExternalPlayerContent screen = new ExternalPlayerContent(this, palette, playerPalette,
                externalArtwork, new ExternalPlayerContent.Actions() {
                    @Override public void more() { showExternalActions(); }
                    @Override public void seekPreview(int seconds) {
                        if (timeView != null) timeView.setText(formatTime(seconds));
                    }
                    @Override public void seekStart() { scrubbing = true; }
                    @Override public void seekStop(SeekBar bar) {
                        scrubbing = false;
                        if (progressView == bar && externalSession != null)
                            externalSession.seek(bar.getProgress());
                    }
                    @Override public void previous() {
                        if (externalSession != null) externalSession.previous();
                    }
                    @Override public void playPause() { toggle(); }
                    @Override public void next() {
                        if (externalSession != null) externalSession.next();
                    }
                });
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        artworkView = screen.artwork;
        titleView = screen.title;
        artistView = screen.artist;
        albumView = screen.album;
        progressView = screen.progress;
        timeView = screen.time;
        durationView = screen.duration;
        externalPrevious = screen.previousButton;
        playButton = screen.playButton;
        externalNext = screen.nextButton;
        externalSource = screen.sourceMarker;
        installHoldSeek(externalPrevious, -1);
        installHoldSeek(externalNext, 1);
    }

    private void showExternalActions() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(externalSession == null ? UiText.get(R.string.hifi_source_56e469) : externalSession.appLabel);
        menuAction(body, UiText.get(R.string.hifi_open_source_app_37920a), () -> { dialog.dismiss(); openExternalApp(); });
        menuAction(body, UiText.get(R.string.hifi_cayin_audio_path_597450), LibraryIconView.SETTINGS, () -> { dialog.dismiss(); openPlayerAudioSettings(); });

        showMenuSheet(dialog, body);
    }

    private void openExternalApp() {
        PendingIntent sessionActivity = externalSession == null
                ? null : externalSession.controller.getSessionActivity();
        if (sessionActivity != null) {
            try {
                sessionActivity.send();
                return;
            } catch (PendingIntent.CanceledException ignored) { }
        }
        String packageName = externalSession == null ? preferredMiniPlayer : externalSession.controller.getPackageName();
        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch == null) {
            message(UiText.get(R.string.hifi_could_not_open_player_e42fac));
            return;
        }
        try { startActivity(launch); }
        catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            message(UiText.get(R.string.hifi_could_not_open_player_e42fac));
        }
    }

    private void showLyrics() {
        if (trackUri.isEmpty()) return;
        Uri uri = Uri.parse(trackUri);
        Uri tree = treeUri;
        String folder = trackFolderId(uri);
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_lyrics_94172b));
        addText(body, trackTitle, 14, palette.accent, true, 0, 8);
        TextView lyrics = addText(body, UiText.get(R.string.hifi_reading_lyrics_ce5057), 15, palette.text, false, 4, 8);
        lyrics.setLineSpacing(dp(5), 1);
        lyrics.setTextIsSelectable(true);

        showMenuSheet(dialog, body);
        helperExecutor.execute(() -> {
            String found = TrackLyrics.read(this, uri, tree, folder);
            uiHandler.post(() -> {
                if (dialog.isShowing()) lyrics.setText(found.isEmpty()
                        ? UiText.get(R.string.hifi_this_track_has_no_embedded_lyrics_or_adjacent_lrc_file_b426e6) : found);
            });
        });
    }

    private void showCurrentAlbum() {
        LibraryStore.Song current = libraryIndex.trackByUri.get(trackUri);
        if (current == null) {
            message(libraryLoaded ? UiText.get(R.string.hifi_track_not_found_in_library_d29bbe) : UiText.get(R.string.hifi_library_is_still_loading_61de83));
            return;
        }
        String artist = current.artist;
        ArrayList<LibraryStore.Song> artistSongs = libraryIndex.artists.get(artist);
        if (artistSongs == null || artistSongs.isEmpty()) return;

        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(artist);
        addText(body, UiText.get(R.string.hifi_artist_albums_77cad9), 14, palette.accent, true, 8, 8);
        HorizontalScrollView albumScroll = new HorizontalScrollView(this);
        albumScroll.setHorizontalScrollBarEnabled(false);
        body.addView(albumScroll);
        LinearLayout albumStrip = row();
        albumScroll.addView(albumStrip);
        TextView tracksHeading = addText(body, "", 15, palette.accent, true, 16, 8);
        LinearLayout tracks = new LinearLayout(this);
        tracks.setOrientation(LinearLayout.VERTICAL);
        body.addView(tracks);

        LinkedHashMap<String, LibraryStore.Song> albums = new LinkedHashMap<>();
        for (LibraryStore.Song song : artistSongs)
            albums.putIfAbsent(LibraryIndex.albumKey(song), song);
        ArrayList<String> keys = new ArrayList<>(albums.keySet());
        keys.sort(String.CASE_INSENSITIVE_ORDER);
        for (String key : keys) {
            LibraryStore.Song representative = albums.get(key);
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(3), dp(3), dp(3), dp(3));
            LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(dp(108), -2);
            tileLp.rightMargin = dp(6);
            albumStrip.addView(tile, tileLp);
            tile.addView(albumCover(key, representative),
                    new LinearLayout.LayoutParams(dp(96), dp(96)));
            TextView name = addText(tile, representative.album, 11, palette.text, true, 5, 0);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.setOnClickListener(v -> showAlbumTracks(dialog, key, tracksHeading, tracks));
        }

        showAlbumTracks(dialog, LibraryIndex.albumKey(current), tracksHeading, tracks);
        ScrollView details = showMenuSheet(dialog, body);
        artworkViewport = details;
        details.setOnScrollChangeListener((view, x, y, oldX, oldY) -> scheduleVisibleArtwork());
        albumScroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> scheduleVisibleArtwork());
        dialog.setOnDismissListener(v -> {
            deferredArtwork.clear();
            artworkViewport = scrollView;
        });
        details.post(() -> {
            details.requestFocus();
            details.scrollTo(0, 0);
            scheduleVisibleArtwork();
        });
    }

    private void showAlbumTracks(Dialog dialog, String albumKey, TextView heading, LinearLayout parent) {
        ArrayList<LibraryStore.Song> albumSongs = libraryIndex.albums.get(albumKey);
        if (albumSongs == null) return;
        String albumName = albumKey.split("\u001f", 2)[0];
        heading.setText(UiText.get(R.string.hifi_tracks_fa2c44) + albumName);
        parent.removeAllViews();
        for (int i = 0; i < albumSongs.size(); i++) {
            int selected = i;
            LibraryStore.Song song = albumSongs.get(i);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(8), dp(7), dp(8), dp(7));
            item.setBackground(rounded(song.uri.toString().equals(trackUri) ? palette.art : palette.background, 6));
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, dp(44));
            itemLp.bottomMargin = dp(3);
            parent.addView(item, itemLp);
            TextView number = text(String.valueOf(i + 1), 11, palette.muted, false);
            number.setGravity(Gravity.CENTER);
            item.addView(number, new LinearLayout.LayoutParams(dp(30), -1));
            TextView title = text(song.title, 12,
                    song.uri.toString().equals(trackUri) ? palette.accent : palette.text, false);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            addTrackMenu(item, song.uri.toString(), song.title, -1, 0, 0);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                playSongs(albumSongs, selected, 1);
            });
        }
    }

    private boolean hasKnownTrackQuality() {
        return !trackUri.isEmpty() && fileQuality != null
                && !fileQuality.contains("не определён") && !fileQuality.toLowerCase(Locale.ROOT).contains("unknown") && !fileQuality.equals(UiText.get(R.string.hifi_no_file_selected_698489));
    }

    private boolean isHiResQuality(String quality) {
        if (quality == null) return false;
        if (quality.startsWith("DSF") || quality.startsWith("DFF") || quality.startsWith("DSD")) return true;
        java.util.regex.Matcher bits = java.util.regex.Pattern.compile("(\\d+) (?:бит|bit)").matcher(quality);
        if (bits.find() && Integer.parseInt(bits.group(1)) > 16) return true;
        java.util.regex.Matcher rate = java.util.regex.Pattern.compile("/ (\\d+(?:[,.]\\d+)?) (?:кГц|kHz)").matcher(quality);
        return rate.find() && Double.parseDouble(rate.group(1).replace(',', '.')) > 48;
    }

    private void cycleRepeat() {
        Intent command = new Intent(this, PlayerService.class).setAction(PlayerService.SET_MODE);
        command.putExtra(PlayerService.MODE, (repeatMode + 1) % 3);
        startService(command);
    }

    private void toggleShuffle() {
        Intent command = new Intent(this, PlayerService.class).setAction(PlayerService.SET_MODE);
        command.putExtra(PlayerService.SHUFFLE, !shuffleEnabled);
        startService(command);
    }

    private void installHoldSeek(View button, int direction) {
        button.setOnLongClickListener(v -> {
            boolean external = button == externalPrevious || button == externalNext
                    || (button == miniPreviousButton && hasExternalMiniPlayer());
            ExternalMediaSessions.Session session = external ? externalSession : null;
            boolean seekable = external ? canSeekExternal(session) : duration > 0 && !trackUri.isEmpty();
            if (seekable) {
                stopHeldSeek();
                heldSeekSession = session;
                heldSeekDirection = direction;
                heldSeek.run();
            }
            return true;
        });
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                stopHeldSeek();
            }
            return false;
        });
    }

    private void stopHeldSeek() {
        heldSeekDirection = 0;
        heldSeekSession = null;
        uiHandler.removeCallbacks(heldSeek);
    }

    private void attachReorder(LinearLayout row, int index, java.util.function.BiConsumer<Integer, Integer> move) {
        TextView handle = text("≡", 23, Palette.ICON, false);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription(UiText.get(R.string.hifi_move_af45ec));
        row.addView(handle, new LinearLayout.LayoutParams(dp(38), dp(46)));
        attachReorderTarget(row, handle, index, move);
    }

    private void attachReorderTarget(View target, View handle, int index,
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

    private void toggleQueueEditing() {
        if (queueList == null || queueHeader == null) return;
        editingQueue = !editingQueue;
        if (queueEditButton != null) {
            queueEditButton.setSelected(editingQueue);
            queueEditButton.setContentDescription(editingQueue ? UiText.get(R.string.hifi_finish_editing_fcd769) : UiText.get(R.string.hifi_edit_queue_9e0b19));
            queueEditButton.setBackground(editingQueue ? PlaybackDeck.selectedKey(palette, dp(10))
                    : PlaybackDeck.flatKey(palette, dp(10)));
        }
        queueList.setEditing(editingQueue);
    }

    private void openQueue() {
        editingQueue = false;
        queueScrollPosition = -1;
        queueScrollOffset = 0;
        page = QUEUE;
        render();
    }

    private void showQueue() {
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), 0, dp(20), dp(12));
        root.addView(content);
        backHeader(UiText.get(R.string.hifi_queue_cb297d));
        LinearLayout queueToolbar = (LinearLayout) root.getChildAt(0);
        queueToolbar.removeViewAt(queueToolbar.getChildCount() - 1);
        queueEditButton = addHeaderIcon(queueToolbar, LibraryIconView.EDIT,
                editingQueue ? UiText.get(R.string.hifi_finish_editing_fcd769) : UiText.get(R.string.hifi_edit_queue_9e0b19), this::toggleQueueEditing);
        queueEditButton.setSelected(editingQueue);
        if (editingQueue) queueEditButton.setBackground(PlaybackDeck.selectedKey(palette, dp(10)));
        if (playerBinder == null) {
            addText(content, UiText.get(R.string.hifi_loading_list_f77d38), 13, palette.muted, false, 4, 0);
            return;
        }
        ArrayList<String> items = playerBinder.queueSnapshot();
        long revision = playerBinder.queueRevision();
        if (items.isEmpty()) {
            addText(content, UiText.get(R.string.hifi_the_list_is_empty_choose_music_from_the_library_56a3e7), 13, palette.muted, false, 4, 12);
            action(content, UiText.get(R.string.hifi_open_library_7b792d), () -> { page = LIBRARY; libraryMode = -1; render(); }, false, -1, 0);
            return;
        }
        queueHeader = new QueueHeaderContent(this, palette, () -> {
            if (queueList != null) queueList.scrollToCurrent();
        });
        content.addView(queueHeader, new LinearLayout.LayoutParams(-1, -2));
        QueueListContent list = new QueueListContent(this, palette, items, libraryIndex,
                revision, queueIndex, editingQueue, queueScrollPosition, queueScrollOffset,
                new QueueListContent.Actions() {
                    @Override public TextView newQualityBadge() { return trackQualityBadge(null); }
                    @Override public void bindQuality(TextView badge, LibraryStore.Song song) {
                        bindTrackQualityBadge(badge, song);
                    }
                    @Override public void bindCover(ImageView image, LibraryStore.Song song) {
                        bindQueueCover(image, song);
                    }
                    @Override public void openMenu(String uri, String title, int index,
                                                   int size, long revision) {
                        showTrackMenu(uri, title, index, size, revision);
                    }
                    @Override public void move(int from, int to, long revision) {
                        if (queueRevisionMatches(revision)) moveQueueTrack(from, to, revision);
                        else render();
                    }
                    @Override public void play(int index, long revision) {
                        playQueueIndex(index, revision);
                    }
                    @Override public void artworkChanged() { scheduleVisibleArtwork(); }
                });
        queueList = list;
        artworkViewport = list;
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.restorePosition();
        updateQueueHeader();
    }

    private void updateQueue() {
        if (playerBinder == null || playerBinder.queueRevision() != queueRevision) return;
        if (queueList == null || queueSize == 0) {
            if (queueList != null || queueSize > 0) render();
            return;
        }
        if (queueList.revision() != queueRevision) {
            queueList.replaceItems(playerBinder.queueSnapshot(), queueRevision, queueIndex);
        } else {
            queueList.setCurrentIndex(queueIndex);
        }
        updateQueueHeader();
    }

    private void updateQueueHeader() {
        queueHeader.update(artBitmap, localTrackTitle(), localTrackArtist(), queueList.getCount(), queueIndex);
    }

    private void bindQueueCover(ImageView cover, LibraryStore.Song song) {
        if (song == null) {
            if (cover.getTag(R.id.hifi_artwork_key) != null) {
                deferredArtwork.removeIf(request -> request.image == cover);
                cover.setTag(R.id.hifi_artwork_key, null);
                AlbumArtwork.show(cover, null);
            }
            return;
        }
        String albumKey = LibraryIndex.albumKey(song);
        ArrayList<LibraryStore.Song> albumSongs = libraryIndex.albums.get(albumKey);
        LibraryStore.Song artSong = albumSongs == null || albumSongs.isEmpty() ? song : albumSongs.get(0);
        String key = artworkKey(albumKey, artSong);
        if (!key.equals(cover.getTag(R.id.hifi_artwork_key))) {
            // Recycled rows must not display an old cover while the new request is pending.
            deferredArtwork.removeIf(request -> request.image == cover);
            AlbumArtwork.show(cover, null);
            requestAlbumArtwork(key, artSong, libraryIndex.albumArtUris.get(albumKey),
                    cover, CoverLoad.FULL);
            return;
        }
        Bitmap cached = albumArtwork.get(key);
        if (cached != null) {
            displayCover(cover, cached);
            return;
        }
        if (missingAlbumArtwork.contains(key) || queueCoverRequestPending(key, cover)) return;
        requestAlbumArtwork(key, artSong, libraryIndex.albumArtUris.get(albumKey),
                cover, CoverLoad.FULL);
    }

    private boolean queueCoverRequestPending(String key, ImageView cover) {
        for (ArtworkRequest request : deferredArtwork) {
            if (request.image == cover && key.equals(request.key)) return true;
        }
        ArrayList<ImageView> pending = albumArtworkPending.get(key);
        return pending != null && pending.contains(cover);
    }

    private void addTrackMenu(LinearLayout row, String uri, String title, int index, int size, long revision) {
        Runnable open = () -> showTrackMenu(uri, title, index, size, revision);
        TextView menu = headerButton(row, "⋮", UiText.get(R.string.hifi_track_actions_f1af62) + title, open);
        menu.setFocusable(false);
        menu.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(44)));
        row.setOnLongClickListener(v -> { open.run(); return true; });
    }

    private void showTrackMenu(String uri, String title, int index, int size, long revision) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(title);
        menuAction(body, UiText.get(R.string.hifi_play_next_9b682e), LibraryIconView.NEXT_QUEUE, () -> {
            dialog.dismiss();
            enqueueTrack(uri, true);
        });
        menuAction(body, UiText.get(R.string.hifi_add_to_end_7af741), LibraryIconView.END_QUEUE, () -> {
            dialog.dismiss();
            enqueueTrack(uri, false);
        });
        menuAction(body, UiText.get(R.string.hifi_add_to_playlist_e94c4c), LibraryIconView.PLAYLIST, () -> {
            dialog.dismiss();
            choosePlaylist(new SavedMusicStore.Track(uri, title));
        });
        if (page == LIBRARY && (libraryMode == LIBRARY_FAVORITES
                || (libraryMode == LIBRARY_PLAYLISTS && selectedPlaylist != SavedMusicStore.NO_PLAYLIST))) {
            long playlistId = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : selectedPlaylist;
            menuAction(body, libraryMode == LIBRARY_FAVORITES ? UiText.get(R.string.hifi_remove_from_favorites_334c32) : UiText.get(R.string.hifi_remove_from_playlist_8e7a26), () -> {
                dialog.dismiss();
                changeSavedMusic(() -> savedMusic.remove(playlistId, uri));
            });
        }
        if (index >= 0) {
            if (index > 0) menuAction(body, UiText.get(R.string.hifi_move_up_one_position_65872a), LibraryIconView.MOVE_UP, () -> {
                dialog.dismiss();
                moveQueueTrack(index, index - 1, revision);
            });
            if (index + 1 < size) menuAction(body, UiText.get(R.string.hifi_move_down_one_position_4f5077), LibraryIconView.CHEVRON_DOWN, () -> {
                dialog.dismiss();
                moveQueueTrack(index, index + 1, revision);
            });
            if (size > 2) menuAction(body, UiText.get(R.string.hifi_move_to_position_d82310), () -> {
                dialog.dismiss();
                chooseQueuePosition(index, size, revision);
            });
            menuAction(body, UiText.get(R.string.hifi_remove_from_queue_1063db), LibraryIconView.TRASH, () -> {
                dialog.dismiss();
                if (queueRevisionMatches(revision)) {
                    playerBinder.remove(index, revision).thenAccept(saved -> showQueueEditResult(saved, null));
                }
            });
        }
        LibraryStore.Song indexedTrack = libraryIndex.trackByUri.get(uri);
        if (indexedTrack != null) {
            menuAction(body, UiText.get(R.string.hifi_open_album_a041aa), LibraryIconView.ALBUM, () -> {
                dialog.dismiss();
                openTrackLocation(uri, 1, indexedTrack, null);
            });
            menuAction(body, UiText.get(R.string.hifi_open_artist_dec019), LibraryIconView.ARTIST, () -> {
                dialog.dismiss();
                openTrackLocation(uri, 2, indexedTrack, null);
            });
        }
        String folderId = trackFolderId(Uri.parse(uri));
        if (folderId != null) {
            menuAction(body, UiText.get(R.string.hifi_open_folder_cfbf34), LibraryIconView.FOLDER, () -> {
                dialog.dismiss();
                openTrackLocation(uri, LIBRARY_FOLDERS, indexedTrack, folderId);
            });
        }
        menuAction(body, UiText.get(R.string.hifi_file_information_b36b5b), LibraryIconView.INFO, () -> {
            dialog.dismiss();
            showTrackFileInfo(Uri.parse(uri), title);
        });
        if (page == HOME) menuAction(body, UiText.get(R.string.hifi_cayin_audio_path_597450), LibraryIconView.SETTINGS, () -> {
            dialog.dismiss();
            openPlayerAudioSettings();
        });

        showMenuSheet(dialog, body);
    }

    private void clearTrackLocation() {
        trackLocationHistory.clear();
        revealedTrackUri = null;
        revealTrackPending = false;
    }

    private int highlightedTrackLimit(List<LibraryStore.Song> tracks) {
        if (revealedTrackUri != null) {
            for (int i = 0; i < tracks.size(); i++) {
                if (revealedTrackUri.equals(tracks.get(i).uri.toString())) return i + 1;
            }
        }
        return 0;
    }

    private String trackFolderId(Uri track) {
        if (!hasFolderAccess() || !java.util.Objects.equals(treeUri.getAuthority(), track.getAuthority())
                || !DocumentsContract.isDocumentUri(this, track)) return null;
        try {
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            String id = DocumentsContract.getDocumentId(track);
            String prefix = rootId.endsWith(":") ? rootId : rootId + "/";
            if (!id.startsWith(prefix)) return null;
            int slash = id.lastIndexOf('/');
            return slash >= rootId.length() ? id.substring(0, slash) : rootId;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void openTrackLocation(String uri, int mode, LibraryStore.Song song, String folderId) {
        trackLocationHistory.push(new TrackLocationReturn());
        hideLibraryKeyboard();
        closeLibrarySearch();
        librarySearchReturn = null;
        page = LIBRARY;
        libraryMode = mode;
        libraryShown = 30;
        selectedGroup = null;
        selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
        expandedArtistAlbums.clear();
        revealedTrackUri = uri;
        revealTrackPending = true;
        if (mode == 1) {
            selectedGroup = LibraryIndex.albumKey(song);
            libraryShown = Math.max(libraryShown, highlightedTrackLimit(libraryIndex.albums.get(selectedGroup)));
        } else if (mode == 2) {
            selectedGroup = song.artist;
            expandedArtistAlbums.add(LibraryIndex.albumKey(song));
        } else {
            currentFolder = DocumentsContract.buildDocumentUriUsingTree(treeUri, folderId);
            folderStack.clear();
            subfolderName = documentFolderName(folderId);
            filesShown = 100;
        }
        render();
    }

    private String documentFolderName(String folderId) {
        int split = Math.max(folderId.lastIndexOf('/'), folderId.lastIndexOf(':'));
        return split + 1 == folderId.length() ? UiText.get(R.string.hifi_folders_3005c1) : folderId.substring(split + 1);
    }

    private final class TrackLocationReturn {
        final int sourcePage = page, sourceMode = libraryMode, visible = libraryShown, visibleFiles = filesShown;
        final String group = selectedGroup, query = librarySearchQuery, folderName = subfolderName, highlight = revealedTrackUri;
        final long playlist = selectedPlaylist;
        final Uri folder = currentFolder;
        final ArrayDeque<FolderPosition> folders = new ArrayDeque<>(folderStack);
        final HashSet<String> expanded = new HashSet<>(expandedArtistAlbums);
        final LibrarySearchReturn previousSearch = librarySearchReturn;
        final boolean search = librarySearchOpen;
        final int searchLimit = librarySearchLimit, searchOrigin = librarySearchOriginY;
        final int scrollY = scrollView == null ? 0 : scrollView.getScrollY();

        void restore() {
            page = sourcePage;
            libraryMode = sourceMode;
            libraryShown = visible;
            selectedGroup = group;
            selectedPlaylist = playlist;
            currentFolder = folder;
            subfolderName = folderName;
            filesShown = visibleFiles;
            folderStack.clear();
            folderStack.addAll(folders);
            expandedArtistAlbums.clear();
            expandedArtistAlbums.addAll(expanded);
            revealedTrackUri = highlight;
            revealTrackPending = false;
            librarySearchReturn = previousSearch;
            librarySearchOpen = search;
            librarySearchQuery = query;
            librarySearchLimit = searchLimit;
            librarySearchOriginY = searchOrigin;
            focusLibrarySearch = false;
            render();
            ScrollView restored = scrollView;
            if (restored != null) restored.post(() -> restored.scrollTo(0, scrollY));
        }
    }

    private void updateFavoriteButton() {
        if (favoriteButton == null) return;
        if (!trackUri.equals(favoriteStateUri)) {
            currentFavorite = !trackUri.isEmpty() && savedMusic.contains(SavedMusicStore.FAVORITES, trackUri);
            favoriteStateUri = trackUri;
        }
        int icon = currentFavorite ? R.drawable.player_heart_filled : R.drawable.player_heart_outline;
        if (!Integer.valueOf(icon).equals(favoriteButton.getTag())) {
            favoriteButton.setImageResource(icon);
            favoriteButton.setTag(icon);
        }
        favoriteButton.setContentDescription(currentFavorite ? UiText.get(R.string.hifi_remove_from_favorites_334c32) : UiText.get(R.string.hifi_add_to_favorites_2a6b5f));
        favoriteButton.setSelected(currentFavorite);
        favoriteButton.setEnabled(!trackUri.isEmpty());
    }

    private void toggleFavorite() {
        if (trackUri.isEmpty()) return;
        String uri = trackUri;
        String title = trackTitle;
        changeSavedMusic(() -> {
            if (savedMusic.contains(SavedMusicStore.FAVORITES, uri)) savedMusic.remove(SavedMusicStore.FAVORITES, uri);
            else savedMusic.add(SavedMusicStore.FAVORITES, uri, title);
        });
    }

    private void changeSavedMusic(Runnable change) {
        try {
            change.run();
            favoriteStateUri = null;
            updateFavoriteButton();
            if (page == LIBRARY && (libraryMode == LIBRARY_FAVORITES || libraryMode == LIBRARY_PLAYLISTS)) {
                int y = scrollView == null ? 0 : scrollView.getScrollY();
                render();
                ScrollView updated = scrollView;
                if (updated != null) updated.post(() -> updated.scrollTo(0, y));
            }
        } catch (RuntimeException e) {
            message(UiText.get(R.string.hifi_could_not_save_changes_9225d5));
        }
    }

    private LinearLayout menuSheetBody(String title) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(3), dp(14), dp(12));
        body.setTag(title);
        return body;
    }

    private void choosePlaylist(SavedMusicStore.Track track) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_add_to_playlist_e94c4c));
        menuAction(body, UiText.get(R.string.hifi_create_playlist_7a0943), LibraryIconView.PLAYLIST, () -> {
            dialog.dismiss();
            editPlaylistName(null, track);
        });
        for (SavedMusicStore.Playlist playlist : savedMusic.playlists()) {
            menuAction(body, playlist.name, () -> {
                dialog.dismiss();
                changeSavedMusic(() -> message(savedMusic.add(playlist.id, track.uri, track.title)
                        ? UiText.get(R.string.hifi_added_to_2152aa) + playlist.name + UiText.get(R.string.hifi_close_quote) : UiText.get(R.string.hifi_track_already_in_241086) + playlist.name + UiText.get(R.string.hifi_close_quote)));
            });
        }

        showMenuSheet(dialog, body);
    }

    private void editPlaylistName(SavedMusicStore.Playlist playlist, SavedMusicStore.Track firstTrack) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(playlist == null ? UiText.get(R.string.hifi_new_playlist_38aa13) : UiText.get(R.string.hifi_rename_playlist_c26218));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setTextColor(palette.text);
        name.setHintTextColor(palette.muted);
        name.setHint(UiText.get(R.string.hifi_playlist_name_717012));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        if (playlist != null) name.setText(playlist.name);
        addMenuInput(body, name);
        menuAction(body, UiText.get(R.string.hifi_save_b4d30c), () -> {
            String entered = name.getText().toString().trim();
            if (entered.isEmpty()) {
                name.setError(UiText.get(R.string.hifi_enter_a_name_bce24a));
                return;
            }
            try {
                if (playlist == null) savedMusic.create(entered, firstTrack);
                else savedMusic.rename(playlist.id, entered);
                dialog.dismiss();
                if (page == LIBRARY && libraryMode == LIBRARY_PLAYLISTS) render();
                if (firstTrack != null) message(UiText.get(R.string.hifi_added_to_2152aa) + entered + UiText.get(R.string.hifi_close_quote));
            } catch (android.database.sqlite.SQLiteConstraintException e) {
                name.setError(UiText.get(R.string.hifi_a_playlist_with_this_name_already_exists_541f8f));
            } catch (RuntimeException e) {
                message(UiText.get(R.string.hifi_could_not_save_playlist_0f4416));
            }
        });

        showMenuSheet(dialog, body);
    }

    private void showSavedMusic() {
        boolean favorites = libraryMode == LIBRARY_FAVORITES;
        ArrayList<SavedMusicStore.Playlist> playlists = savedMusic.playlists();
        SavedMusicStore.Playlist current = null;
        if (!favorites && selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            for (SavedMusicStore.Playlist item : playlists) {
                if (item.id == selectedPlaylist) { current = item; break; }
            }
        }
        backHeader(favorites ? UiText.get(R.string.hifi_favorites_e4c1d0) : current == null ? UiText.get(R.string.hifi_playlists_2efea0) : current.name);
        if (favorites || current == null) showLibraryCategories();
        if (favorites) {
            showSavedTracks(SavedMusicStore.FAVORITES);
        } else if (current != null) {
            SavedMusicStore.Playlist playlist = current;
            action(content, UiText.get(R.string.hifi_playlist_actions_bac405), () -> showPlaylistActions(playlist), false, -1, 0);
            showSavedTracks(playlist.id);
        } else {
            PlaylistListContent list = new PlaylistListContent(this, palette, playlists,
                    () -> editPlaylistName(null, null), item -> {
                        selectedPlaylist = item.id;
                        libraryShown = 30;
                        render();
                    });
            content.addView(list, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void playlistRow(LinearLayout parent, SavedMusicStore.Playlist playlist, Runnable open) {
        PlaylistListContent.addRow(parent, palette, playlist, open);
    }

    private void showPlaylistActions(SavedMusicStore.Playlist playlist) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(playlist.name);
        menuAction(body, UiText.get(R.string.hifi_rename_194306), LibraryIconView.EDIT, () -> {
            dialog.dismiss();
            editPlaylistName(playlist, null);
        });
        menuAction(body, UiText.get(R.string.hifi_delete_playlist_1dd775), LibraryIconView.TRASH, () -> {
            dialog.dismiss();
            confirmMenuAction(UiText.get(R.string.hifi_delete_e5e1e8) + playlist.name + UiText.get(R.string.hifi_close_quote) + "?", UiText.get(R.string.hifi_music_files_will_be_kept_29a886),
                    UiText.get(R.string.hifi_delete_be99b1), () -> changeSavedMusic(() -> {
                        savedMusic.delete(playlist.id);
                        selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
                    }));
        });

        showMenuSheet(dialog, body);
    }

    private void showSavedTracks(long playlistId) {
        ArrayList<SavedMusicStore.Track> tracks = savedMusic.tracks(playlistId);
        if (tracks.isEmpty()) {
            addText(content, playlistId == SavedMusicStore.FAVORITES
                            ? UiText.get(R.string.hifi_tap_the_heart_on_the_now_playing_screen_f4d56a) : UiText.get(R.string.hifi_add_a_track_using_the_menu_fbe40c),
                    13, palette.muted, false, 14, 0);
            return;
        }
        ArrayList<String> queue = new ArrayList<>(tracks.size());
        for (SavedMusicStore.Track track : tracks) queue.add(track.uri);
        showLibraryActions(content, () -> playQueue(queue, 0, 0));
        if (playlistId != SavedMusicStore.FAVORITES && !selectingTracks) {
            action(content, editingSaved ? UiText.get(R.string.hifi_done_ef05d5) : UiText.get(R.string.hifi_change_order_93f7d7), () -> {
                editingSaved = !editingSaved;
                renderPreservingScroll();
            }, false, -1, 0);
        }
        SavedTracksContent list = new SavedTracksContent(this, palette, tracks,
                libraryIndex, libraryShown, editingSaved, new SavedTracksContent.Rows() {
                    @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                        return songRow(parent, song);
                    }
                    @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                        bindTrackRow(row, song, play);
                    }
                    @Override public void reorder(LinearLayout row, int index) {
                        attachReorder(row, index, (from, to) -> {
                            try {
                                if (!savedMusic.move(playlistId, tracks, from, to)) message(UiText.get(R.string.hifi_the_list_has_changed_abfc98));
                                renderPreservingScroll();
                            } catch (RuntimeException e) { message(UiText.get(R.string.hifi_could_not_save_order_4aa9e3)); }
                        });
                    }
                    @Override public void play(int index) { playQueue(queue, index, 0); }
                    @Override public void more() {
                        libraryShown += 30;
                        int y = scrollView.getScrollY();
                        render();
                        ScrollView next = scrollView;
                        next.post(() -> next.scrollTo(0, y));
                    }
                });
        content.addView(list, new LinearLayout.LayoutParams(-1, -2));
    }

    private void menuAction(LinearLayout body, String label, Runnable run) {
        menuOption(body, label, -1, false, run);
    }

    private void menuAction(LinearLayout body, String label, int icon, Runnable run) {
        menuOption(body, label, icon, false, run);
    }

    private LinearLayout menuOption(LinearLayout body, CharSequence label, int icon, boolean selected, Runnable run) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(10), dp(7), dp(10), dp(7));
        boolean settings = isSettingsMenu();
        item.setMinimumHeight(dp(settings ? 53 : 49));
        item.setSelected(selected);
        if (run != null) {
            item.setBackground(selected ? PlaybackDeck.selectedKey(palette, dp(10)) : PlaybackDeck.flatKey(palette, dp(10)));
            item.setContentDescription(label);
            item.setFocusable(true);
            item.setOnClickListener(v -> run.run());
        }
        if (icon >= 0) {
            LibraryIconView glyph = new LibraryIconView(this, icon, selected ? palette.accent : Palette.ICON, true);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams size = menuIconSize();
            size.rightMargin = dp(12);
            item.addView(glyph, size);
        }
        TextView text = text(label.toString(), 16, selected ? palette.accent : palette.text, selected);
        if (run != null) text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected) {
            LinearLayout.LayoutParams size = menuIconSize();
            size.leftMargin = dp(6);
            LibraryIconView check = new LibraryIconView(this, LibraryIconView.CHECK, palette.accent, true);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(check, size);
        }
        body.addView(item, new LinearLayout.LayoutParams(-1, -2));
        return item;
    }

    private ScrollView showMenuSheet(Dialog dialog, LinearLayout body) {
        return showMenuSheet(dialog, body, true);
    }

    private ScrollView showMenuSheet(Dialog dialog, LinearLayout body, boolean dismissible) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        float corner = dp(12);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(palette.panel);
        sheet.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        panel.setBackground(sheet);

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(23), dp(6), dp(12), 0);
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView heading = text(String.valueOf(body.getTag()), isSettingsMenu() ? 19 : 18, palette.text, true);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setAccessibilityHeading(true);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        if (dismissible) {
            addHeaderIcon(header, LibraryIconView.CLOSE, UiText.get(R.string.hifi_close_a7a403), isSettingsMenu(), dialog::dismiss);
        }

        ScrollView scroll = new ScrollView(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * .62f);
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
                    limit = Math.min(limit, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.setCancelable(dismissible);
        dialog.setCanceledOnTouchOutside(dismissible);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setGravity(Gravity.BOTTOM);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.58f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setNavigationBarColor(palette.background);
            window.getDecorView().setSystemUiVisibility(0);
        }
        dialog.show();
        if (window != null) window.setLayout(-1, -2);
        return scroll;
    }

    private void showMenuChoices(String title, CharSequence[] choices, int selection,
                                 java.util.function.IntConsumer choose) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(title);
        for (int i = 0; i < choices.length; i++) {
            final int index = i;
            menuOption(body, choices[i], -1, i == selection, choose == null ? null : () -> {
                dialog.dismiss();
                choose.accept(index);
            });
        }
        showMenuSheet(dialog, body);
    }

    private void confirmMenuAction(String title, String description, String action, Runnable run) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(title);
        TextView message = addText(body, description, 14, palette.muted, false, 4, 12);
        message.setPadding(dp(10), 0, dp(10), 0);
        if (run != null) menuAction(body, action, () -> {
            dialog.dismiss();
            run.run();
        });
        showMenuSheet(dialog, body);
    }

    private void addMenuInput(LinearLayout body, EditText input) {
        if (isSettingsMenu()) input.setTextSize(17);
        input.setTextColor(palette.text);
        input.setHintTextColor(palette.muted);
        input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(palette.line));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(54));
        params.setMargins(dp(10), 0, dp(10), dp(6));
        body.addView(input, params);
    }

    private void enqueueTrack(String uri, boolean next) {
        if (playerBinder == null) {
            message(UiText.get(R.string.hifi_please_wait_the_player_is_starting_c66e4e));
            return;
        }
        startService(new Intent(this, PlayerService.class));
        playerBinder.enqueue(uri, next).thenAccept(saved ->
                showQueueEditResult(saved, next ? UiText.get(R.string.hifi_added_to_play_next_4f5d66) : UiText.get(R.string.hifi_added_to_end_of_queue_faead3)));
    }

    private void showQueueEditResult(boolean saved, String confirmation) {
        if (isFinishing() || isDestroyed()) return;
        if (!saved) message(UiText.get(R.string.hifi_could_not_save_queue_01b0f4));
        else if (confirmation != null) message(confirmation);
    }

    private boolean queueRevisionMatches(long revision) {
        if (playerBinder != null && playerBinder.queueRevision() == revision) return true;
        message(UiText.get(R.string.hifi_queue_changed_open_the_track_menu_again_49b647));
        return false;
    }

    private void moveQueueTrack(int from, int to, long revision) {
        if (queueRevisionMatches(revision)) {
            playerBinder.move(from, to, revision).thenAccept(saved -> showQueueEditResult(saved, null));
        }
    }

    private void chooseQueuePosition(int index, int size, long revision) {
        EditText position = new EditText(this);
        position.setInputType(InputType.TYPE_CLASS_NUMBER);
        position.setSingleLine(true);
        position.setHint(UiText.get(R.string.hifi_from_1_to_32cf10) + size);
        position.setText(Integer.toString(index + 1));
        position.selectAll();
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_queue_position_672c7b));
        addMenuInput(body, position);
        menuAction(body, UiText.get(R.string.hifi_move_af45ec), () -> {
            try {
                int target = Integer.parseInt(position.getText().toString());
                if (target < 1 || target > size) throw new NumberFormatException();
                moveQueueTrack(index, target - 1, revision);
                dialog.dismiss();
            } catch (NumberFormatException e) {
                position.setError(UiText.get(R.string.hifi_enter_a_number_from_1_to_ac86ee) + size);
            }
        });
        showMenuSheet(dialog, body);
    }

    private void showTrackFileInfo(Uri uri, String fallbackTitle) {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_file_information_b36b5b));
        TextView details = addText(body, UiText.get(R.string.hifi_reading_metadata_238120), 13, palette.text, false, 0, 8);

        showMenuSheet(dialog, body);
        helperExecutor.execute(() -> {
            TrackMetadataStore.Track track = metadataStore.load(uri);
            String path = uri.getPath();
            if (DocumentsContract.isDocumentUri(this, uri)) path = DocumentsContract.getDocumentId(uri);
            else if (!"file".equals(uri.getScheme())) path = uri.toString();
            StringBuilder result = new StringBuilder();
            fileInfoLine(result, UiText.get(R.string.hifi_title_0918b4), track.title.isEmpty() ? fallbackTitle : track.title);
            fileInfoLine(result, UiText.get(R.string.hifi_artist_e639ea), track.artist);
            fileInfoLine(result, UiText.get(R.string.hifi_album_0928b8), track.album);
            fileInfoLine(result, UiText.get(R.string.hifi_album_artist_96731d), track.albumArtist);
            fileInfoLine(result, UiText.get(R.string.hifi_composer_83eca7), track.composer);
            fileInfoLine(result, UiText.get(R.string.hifi_genre_d33df1), track.genre);
            fileInfoLine(result, UiText.get(R.string.hifi_year_d3b043), track.year);
            fileInfoLine(result, UiText.get(R.string.hifi_track_number_a33f3e), track.trackNumber);
            fileInfoLine(result, UiText.get(R.string.hifi_disc_cd9bad), track.discNumber);
            fileInfoLine(result, UiText.get(R.string.hifi_file_f24245), track.filename);
            fileInfoLine(result, UiText.get(R.string.hifi_format_63fdd9), track.format.label());
            fileInfoLine(result, UiText.get(R.string.hifi_type_d4a679), track.mime);
            if (track.duration > 0) fileInfoLine(result, UiText.get(R.string.hifi_duration_2a3260),
                    formatTime((int) Math.min(track.duration, Integer.MAX_VALUE)));
            if (track.bitrate > 0) fileInfoLine(result, UiText.get(R.string.hifi_bitrate_2d4b7f), (track.bitrate / 1000) + UiText.get(R.string.hifi_kbps_a662c5));
            if (track.size >= 0) fileInfoLine(result, UiText.get(R.string.hifi_size_572095),
                    android.text.format.Formatter.formatFileSize(this, track.size));
            fileInfoLine(result, UiText.get(R.string.hifi_location_a70a9f), path);
            uiHandler.post(() -> { if (dialog.isShowing()) details.setText(result.toString()); });
        });
    }

    private void fileInfoLine(StringBuilder text, String label, String value) {
        if (value == null || value.isEmpty()) return;
        if (text.length() > 0) text.append("\n");
        text.append(label).append(": ").append(value);
    }

    private void playQueueIndex(int index, long revision) {
        if (playerBinder == null || !playerBinder.playQueueIndex(index, revision)) {
            message(UiText.get(R.string.hifi_queue_changed_open_the_track_list_again_76d14a));
            return;
        }
        startService(new Intent(this, PlayerService.class));
        page = HOME;
        render();
    }

    private void showFolders() {
        boolean atRoot = folderStack.isEmpty() && subfolderName.isEmpty();
        backHeader(atRoot ? UiText.get(R.string.hifi_library_0a20dd) : subfolderName);
        if (atRoot) showLibraryCategories();
        if (treeUri == null || !hasFolderAccess()) {
            addText(content, UiText.get(R.string.hifi_choose_a_music_folder_in_internal_storage_or_on_microsd_d91441),
                    13, palette.muted, false, 12, 8);
            action(content, UiText.get(R.string.hifi_choose_folder_88d4b0), this::pickFolder, true, -1, 4);
            return;
        }
        loadEntries();
        if (entries.stream().anyMatch(entry -> !entry.folder))
            showLibraryActions(content, () -> playFromFolder(null));
        FolderBrowserContent folders = new FolderBrowserContent(this, palette, atRoot,
                entries, filesShown, revealedTrackUri, scanRunning, scanProgress, scanError,
                this::showFolderActions, entry -> {
                    closeLibrarySearch();
                    folderStack.push(new FolderPosition(currentFolder, subfolderName,
                            filesShown, scrollView.getScrollY()));
                    currentFolder = entry.uri;
                    subfolderName = entry.name;
                    filesShown = 100;
                    render();
                }, (parent, entry) -> {
                    LibraryStore.Song song = libraryIndex.trackByUri.get(entry.uri.toString());
                    if (song == null) song = new LibraryStore.Song(entry.uri, entry.name,
                            "", "", entry.name, 0, 0);
                    bindTrackRow(songRow(parent, song), song, () -> playFromFolder(entry));
                }, () -> {
                    int y = scrollView.getScrollY();
                    filesShown += 100;
                    render();
                    ScrollView restored = scrollView;
                    restored.post(() -> restored.scrollTo(0, y));
                });
        content.addView(folders, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showFolderActions() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_music_folder_963432));
        menuAction(body, UiText.get(R.string.hifi_change_folder_ca85f0), () -> {
            dialog.dismiss();
            pickFolder();
        });
        menuAction(body, scanRunning ? UiText.get(R.string.hifi_scanning_3839a1) : UiText.get(R.string.hifi_refresh_library_215294), () -> {
            dialog.dismiss();
            openLibraryScanDialog(false);
        });

        showMenuSheet(dialog, body);
    }

    private void addLibraryThumbnail(LinearLayout item, int kind) {
        FrameLayout thumbnail = new FrameLayout(this);
        thumbnail.setBackground(rounded(palette.background, 8));
        item.addView(thumbnail, new LinearLayout.LayoutParams(dp(54), dp(54)));
        thumbnail.addView(new LibraryIconView(this, kind, Palette.ICON),
                new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
    }

    private void showFolderRow(LinearLayout parent, FileEntry entry) {
        LinearLayout item = libraryRow(parent);
        addLibraryThumbnail(item, LibraryIconView.FOLDER);
        TextView label = text(entry.name, 14, palette.text, true);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.setMargins(dp(11), 0, dp(8), 0);
        item.addView(label, labelParams);
        addLibraryChevron(item, LibraryIconView.CHEVRON_RIGHT);
        item.setOnClickListener(v -> {
            closeLibrarySearch();
            folderStack.push(new FolderPosition(currentFolder, subfolderName,
                    filesShown, scrollView.getScrollY()));
            currentFolder = entry.uri;
            subfolderName = entry.name;
            filesShown = 100;
            render();
        });
    }

    private static final class FolderPosition {
        final Uri uri;
        final String name;
        final int visible;
        final int scrollY;

        FolderPosition(Uri uri, String name, int visible, int scrollY) {
            this.uri = uri;
            this.name = name;
            this.visible = visible;
            this.scrollY = scrollY;
        }
    }

    private void showApps() {
        AppsHeaderContent header = new AppsHeaderContent(this, palette, editingApps,
                this::onBackPressed, () -> {
                    if (editingApps) {
                        editingApps = false;
                        renderPreservingScroll();
                    } else showAppsOptions();
                });
        root.addView(header, 0, new LinearLayout.LayoutParams(-1, dp(HEADER_ROW_HEIGHT_DP)));
        PackageManager pm = getPackageManager();
        ArrayList<ResolveInfo> apps = new ArrayList<>();
        ResolveInfo pinned = null;
        List<String> order = Arrays.asList(prefs.getString(APP_ORDER, "").split(","));
        for (ResolveInfo app : launcherApps(pm)) {
            if (app.activityInfo.packageName.equals(getPackageName()) || !prefs.getBoolean(appVisibilityKey(app), true)) continue;
            if (isPinnedApp(app) && pinned == null) pinned = app;
            // A pinned shortcut is a quick entry; the complete grid keeps its stable order.
            apps.add(app);
        }
        apps.sort(Comparator.comparingInt(app -> {
            int position = order.indexOf(appKey(app));
            return position < 0 ? Integer.MAX_VALUE : position;
        }));
        AppsGridContent grid = new AppsGridContent(this, palette, pm, apps, pinned,
                editingApps, this::launchApp, this::showAppActions,
                (tile, index, entries) -> attachReorderTarget(tile, tile, index, (from, to) -> {
                    if (from < 0 || from >= entries.size() || to < 0 || to >= entries.size()) return;
                    entries.add(to, entries.remove((int) from));
                    ArrayList<String> keys = new ArrayList<>();
                    for (ResolveInfo entry : entries) keys.add(appKey(entry));
                    prefs.edit().putString(APP_ORDER, android.text.TextUtils.join(",", keys)).apply();
                    renderPreservingScroll();
                }));
        content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private String appKey(ResolveInfo app) {
        return app.activityInfo.packageName + "/" + app.activityInfo.name;
    }

    private void showAppsOptions() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_apps_39c4b4));
        menuAction(body, UiText.get(R.string.hifi_change_order_93f7d7), () -> {
            dialog.dismiss();
            editingApps = true;
            renderPreservingScroll();
        });
        menuAction(body, UiText.get(R.string.hifi_configure_app_list_5ccd94), () -> {
            dialog.dismiss();
            openPage(APP_SETTINGS);
        });
        List<ResolveInfo> available = launcherApps(getPackageManager());
        ResolveInfo pinned = available.stream().filter(this::isPinnedApp).findFirst().orElse(null);
        if (pinned != null) menuAction(body, UiText.get(R.string.hifi_unpin_fa230b) + pinned.loadLabel(getPackageManager()), () -> {
            setPinnedApp(null);
            dialog.dismiss();
            renderPreservingScroll();
        });
        ResolveInfo store = available.stream()
                .filter(app -> PLAY_STORE.equals(app.activityInfo.packageName)).findFirst().orElse(null);
        if (store != null && !isPinnedApp(store)) menuAction(body, UiText.get(R.string.hifi_pin_play_store_6ff1c5), () -> {
            setPinnedApp(store);
            dialog.dismiss();
            renderPreservingScroll();
        });

        showMenuSheet(dialog, body);
    }

    private boolean isPinnedApp(ResolveInfo app) {
        String key = prefs.getString(PINNED_APP, "");
        return key.isEmpty() ? prefs.getBoolean(PLAY_STORE_PIN, false)
                && PLAY_STORE.equals(app.activityInfo.packageName) : key.equals(appKey(app));
    }

    private void setPinnedApp(ResolveInfo app) {
        SharedPreferences.Editor change = prefs.edit().putBoolean(PLAY_STORE_PIN, false);
        if (app == null) change.remove(PINNED_APP);
        else change.putString(PINNED_APP, appKey(app));
        change.apply();
    }

    private void showAppActions(ResolveInfo app, PackageManager manager) {
        String packageName = app.activityInfo.packageName;
        Uri packageUri = Uri.fromParts("package", packageName, null);
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(app.loadLabel(manager).toString());
        boolean pinned = isPinnedApp(app);
        menuAction(body, pinned ? UiText.get(R.string.hifi_unpin_9fb423) : UiText.get(R.string.hifi_pin_340e3c), () -> {
            setPinnedApp(pinned ? null : app);
            dialog.dismiss();
            renderPreservingScroll();
        });
        menuAction(body, UiText.get(R.string.hifi_app_info_eca626), () -> {
            dialog.dismiss();
            openAppManagement(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
        });
        if ((app.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) {
            menuAction(body, UiText.get(R.string.hifi_uninstall_app_24f01b), () -> {
                dialog.dismiss();
                openAppManagement(new Intent(Intent.ACTION_DELETE, packageUri));
            });
        }

        showMenuSheet(dialog, body);
    }

    private void openAppManagement(Intent intent) {
        try { startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            message(UiText.get(R.string.hifi_android_could_not_open_app_management_d2b840));
        }
    }

    private void showExternalPlayers() {
        backHeader(UiText.get(R.string.hifi_playback_5c7cfc));
        LinearLayout playerOptions = settingsGroup(UiText.get(R.string.hifi_player_dff16f));
        settingsRow(playerOptions, UiText.get(R.string.hifi_playback_time_ec5d22), remainingTime ? UiText.get(R.string.hifi_remaining_3ea454) : UiText.get(R.string.hifi_elapsed_10a391), -1, () ->
                showMenuChoices(UiText.get(R.string.hifi_playback_time_ec5d22), new String[]{UiText.get(R.string.hifi_elapsed_10a391), UiText.get(R.string.hifi_remaining_3ea454)}, remainingTime ? 1 : 0, choice -> {
                    remainingTime = choice == 1;
                    prefs.edit().putBoolean("remaining_time", remainingTime).apply();
                    renderPreservingScroll();
                }));
        if (!externalMedia.hasAccess()) {
            content.addView(new PlaybackSourcesContent(this, palette, preferredMiniPlayer,
                    getPackageName(), this::chooseMiniPlayer), new LinearLayout.LayoutParams(-1, -2));
            addText(content, UiText.get(R.string.hifi_allow_hi_fi_control_to_access_android_notifications_d9f806)
                            + UiText.get(R.string.hifi_to_see_the_current_track_and_control_playback_from_the_launcher_675e96),
                    14, palette.muted, false, 0, 14);
            action(content, UiText.get(R.string.hifi_open_access_settings_bb773c), this::openExternalMediaSettings, true, -1, 0);
            return;
        }
        externalPlayerList = new PlaybackSourcesContent(this, palette, preferredMiniPlayer,
                getPackageName(), this::chooseMiniPlayer);
        content.addView(externalPlayerList, new LinearLayout.LayoutParams(-1, -2));
        deviceRow(UiText.get(R.string.hifi_notification_access_46aaf3), UiText.get(R.string.hifi_enabled_0b8162), this::openExternalMediaSettings);
        loadExternalPlayerApps();
    }

    private void showExternalPlayersAfterResume() {
        if ((externalPlayerList != null) != externalMedia.hasAccess()) render();
        else if (externalPlayerList != null) loadExternalPlayerApps();
    }

    private void loadExternalPlayerApps() {
        PackageManager pm = getPackageManager();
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

    private void refreshExternalPlayerRows(boolean reload) {
        if (externalPlayerList == null) return;
        Set<String> sessions = externalMedia.playerPackages();
        String current = externalSession == null ? "" : externalSession.controller.getPackageName();
        LinkedHashMap<String, String> rows = new LinkedHashMap<>();
        for (ResolveInfo app : externalLauncherApps) {
            String name = app.activityInfo.packageName;
            if (name.equals(getPackageName())) continue;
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
        externalPlayerList.showApps(externalLauncherApps, rows, getPackageManager(), this::launchApp);
    }

    private void chooseMiniPlayer(String packageName) {
        if (packageName.equals(preferredMiniPlayer)) return;
        preferredMiniPlayer = packageName;
        prefs.edit().putString(MINI_PLAYER_SOURCE, packageName).apply();
        updatePreferredMiniPlayerLabel();
        if (externalPlayerList == null) render();
        selectPlaybackSource();
    }

    private boolean hasPinnedExternalPlayer() {
        return !preferredMiniPlayer.isEmpty() && !getPackageName().equals(preferredMiniPlayer);
    }

    private boolean hasExternalMiniPlayer() {
        return externalSession != null || hasPinnedExternalPlayer();
    }

    private void updatePreferredMiniPlayerLabel() {
        if (!hasPinnedExternalPlayer()) return;
        PackageManager pm = getPackageManager();
        try {
            preferredMiniPlayerLabel = pm.getApplicationInfo(preferredMiniPlayer, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException ignored) {
            preferredMiniPlayer = "";
            prefs.edit().remove(MINI_PLAYER_SOURCE).apply();
        }
    }

    private void launchApp(ResolveInfo app) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            message(UiText.get(R.string.hifi_could_not_open_app_61f147));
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

    private void showAppsSettings() {
        backHeader(UiText.get(R.string.hifi_visible_apps_a8fec8));
        AppVisibilityContent apps = new AppVisibilityContent(this, palette,
                launcherApps(getPackageManager()), getPackageManager(),
                app -> prefs.getBoolean(appVisibilityKey(app), true),
                (app, visible) -> prefs.edit().putBoolean(appVisibilityKey(app), visible).apply(),
                () -> openDeviceSettings(Settings.ACTION_APPLICATION_SETTINGS));
        content.addView(apps, new LinearLayout.LayoutParams(-1, -2));
    }

    private boolean isWifiEnabled() {
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        return wifi != null && wifi.isWifiEnabled();
    }

    private boolean isBluetoothEnabled() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        try { return adapter != null && adapter.isEnabled(); }
        catch (SecurityException e) { return false; }
    }

    private void refreshQuickControls() {
        if (quickWifi != null) setTextIfChanged(quickWifi, wifiStatus());
        if (quickBluetooth != null) setTextIfChanged(quickBluetooth, bluetoothStatus());
        if (quickPeq != null) setTextIfChanged(quickPeq, peqStatus());
        if (quickAudio != null) setTextIfChanged(quickAudio, audioStatus());
        if (drawerPeq != null) setTextIfChanged(drawerPeq, peqStatus());
        if (drawerDac != null) setTextIfChanged(drawerDac, dacLabel());
    }

    private String wifiStatus() {
        if (!isWifiEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return wifiConnected.isEmpty() ? UiText.get(R.string.hifi_on_e27b7a) : wifiConnected;
    }

    private String bluetoothStatus() {
        if (!hasBluetoothPermission()) return UiText.get(R.string.hifi_no_access_28e033);
        if (!isBluetoothEnabled()) return UiText.get(R.string.hifi_off_3c151f);
        return bluetoothSinkMode ? UiText.get(R.string.hifi_audio_receiver_214cf9) : UiText.get(R.string.hifi_audio_transmitter_0992b8);
    }

    private String peqStatus() { return CayinPeq.enabled(this) ? UiText.get(R.string.hifi_on_e27b7a) : UiText.get(R.string.hifi_off_3c151f); }

    private String phoneStatus() {
        if (!RemoteBluetooth.enabled(this)) return UiText.get(R.string.hifi_off_3c151f);
        return isBluetoothEnabled() ? UiText.get(R.string.hifi_on_e27b7a) : UiText.get(R.string.hifi_waiting_for_bluetooth_99cf3f);
    }

    private String dacLabel() { return audioChoice(audioGlobal(DAC_KEY, "auto"), DAC_VALUES, dacLabels()); }

    private String audioStatus() {
        return dacLabel() + " · " + audioChoice(audioGlobal(GAIN_KEY, "middle"), GAIN_VALUES, GAIN_LABELS);
    }

    private void chooseDacMode() {
        selectAudio(UiText.get(R.string.hifi_dac_mode_4c955c), "dac", audioGlobal(DAC_KEY, "auto"), DAC_VALUES, dacLabels());
    }

    private void refreshNetworkSummary() {
        helperExecutor.execute(() -> {
            String network = isWifiEnabled() ? WifiBridge.connectedNetwork(this) : "";
            boolean sink = BluetoothBridge.sinkMode();
            uiHandler.post(() -> {
                if (isDestroyed()) return;
                if (page != WIFI && network != null) wifiConnected = network;
                bluetoothSinkMode = sink;
                refreshQuickControls();
            });
        });
    }

    private void showQuick() {
        backHeader(UiText.get(R.string.hifi_settings_985b5e));
        SettingsHomeContent.State state = new SettingsHomeContent.State();
        state.audio = audioStatus();
        state.peq = peqStatus();
        state.source = preferredMiniPlayer.isEmpty() ? UiText.get(R.string.hifi_automatic_353cf5)
                : getPackageName().equals(preferredMiniPlayer) ? UiText.get(R.string.hifi_built_in_a6a384) : preferredMiniPlayerLabel;
        state.usbStorage = usbStorageLabel();
        state.wifi = wifiStatus();
        state.bluetooth = bluetoothStatus();
        state.phone = phoneStatus();
        int brightness = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        state.display = Math.round(brightness * 100f / 255) + "%";
        DeviceStatus.Space internal = DeviceStatus.internal(this);
        state.storage = internal == null ? "—" : internal.shortLabel();
        state.battery = batteryStatus.summary();
        SettingsHomeContent home = new SettingsHomeContent(this, palette, state,
                new SettingsHomeContent.Actions() {
                    @Override public void open(int target) {
                        if (target == SettingsHomeContent.AUDIO) {
                            audioOpenedFromPlayer = false;
                            openSettingsPage(AUDIO);
                        } else if (target == SettingsHomeContent.PEQ) openSettingsPage(PEQ);
                        else if (target == SettingsHomeContent.SOURCE) openSettingsPage(EXTERNAL_PLAYERS);
                        else if (target == SettingsHomeContent.WIFI) openSettingsPage(WIFI);
                        else if (target == SettingsHomeContent.BLUETOOTH) openSettingsPage(BLUETOOTH);
                        else if (target == SettingsHomeContent.PHONE) openSettingsPage(PHONE_CONTROL);
                        else if (target == SettingsHomeContent.DISPLAY) openSettingsPage(DISPLAY);
                        else if (target == SettingsHomeContent.STORAGE) openSettingsPage(STORAGE);
                        else if (target == SettingsHomeContent.BATTERY) openSettingsPage(BATTERY);
                        else if (target == SettingsHomeContent.USB_STORAGE) openSettingsPage(USB_STORAGE);
                    }
                    @Override public void openSystem(String action) { openDeviceSettings(action); }
                });
        content.addView(home, new LinearLayout.LayoutParams(-1, -2));
        quickAudio = home.audioValue;
        quickPeq = home.peqValue;
        quickWifi = home.wifiValue;
        quickBluetooth = home.bluetoothValue;
        storageSummary = home.storageValue;
        usbStorageSummary = home.usbStorageValue;
        batterySummary = home.batteryValue;
    }

    private void showDisplaySettings() {
        backHeader(UiText.get(R.string.hifi_screen_c06234));
        int brightness = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        DisplaySettingsContent display = new DisplaySettingsContent(this, palette, brightness,
                hasWheelIndicator(), MusicLockActivity.enabled(this), value -> {
                    if (!requireSystemWrite()) return;
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, value);
                }, () -> openDeviceSettings(Settings.ACTION_DISPLAY_SETTINGS),
                enabled -> MusicLockActivity.setEnabled(this, enabled));
        content.addView(display, new LinearLayout.LayoutParams(-1, -2));
    }

    private boolean hasWheelIndicator() { return "N6iii".equalsIgnoreCase(Build.DEVICE); }

    private int wheelMode() { return prefs.getInt(WheelIndicator.MODE_KEY, wheelSystemMode); }
    private int wheelColor() { return prefs.getInt(WheelIndicator.COLOR_KEY, WheelIndicator.DEFAULT_COLOR); }
    private int wheelRgb() { return prefs.getInt(WheelIndicator.RGB_KEY, WheelIndicator.DEFAULT_RGB); }

    private String wheelModeLabel() {
        return switch (wheelMode()) {
            case WheelIndicator.AUTO -> UiText.get(R.string.hifi_auto_by_sample_rate_c56294);
            case WheelIndicator.FIXED -> UiText.get(R.string.hifi_fixed_color_64f880);
            case WheelIndicator.OFF -> UiText.get(R.string.hifi_off_3c151f);
            default -> UiText.get(R.string.hifi_no_data_768485);
        };
    }

    private String wheelSummary() {
        return wheelMode() == WheelIndicator.FIXED
                ? WheelIndicator.colorLabel(wheelColor(), wheelRgb()) : wheelModeLabel();
    }

    private void readWheelMode() {
        if (prefs.contains(WheelIndicator.MODE_KEY) || wheelReading) return;
        wheelReading = true;
        helperExecutor.execute(() -> {
            int mode = WheelIndicator.readMode();
            uiHandler.post(() -> {
                wheelReading = false;
                if (isDestroyed()) return;
                wheelSystemMode = mode;
                if (wheelSummary != null) setTextIfChanged(wheelSummary, wheelSummary());
                if (wheelModeView != null) setTextIfChanged(wheelModeView, wheelModeLabel());
            });
        });
    }

    private void restoreWheelIndicator() {
        if (!prefs.contains(WheelIndicator.MODE_KEY)) return;
        helperExecutor.execute(() -> {
            String result = WheelIndicator.apply(prefs.getInt(WheelIndicator.MODE_KEY, WheelIndicator.UNKNOWN),
                    wheelColor(), wheelRgb());
            if (!"ok".equals(result)) android.util.Log.w("HiFiWheelLight", "Restore failed: " + result);
        });
    }

    private void showWheelLight() {
        backHeader(UiText.get(R.string.hifi_volume_wheel_light_29cb04));
        WheelLightContent wheel = new WheelLightContent(this, palette, wheelModeLabel(),
                wheelMode() == WheelIndicator.FIXED,
                WheelIndicator.colorLabel(wheelColor(), wheelRgb()),
                wheelMode() == WheelIndicator.AUTO,
                this::chooseWheelMode, this::chooseWheelColor);
        wheelModeView = wheel.modeView;
        content.addView(wheel, new LinearLayout.LayoutParams(-1, -2));
        readWheelMode();
    }

    private void chooseWheelMode() {
        int[] modes = {WheelIndicator.AUTO, WheelIndicator.FIXED, WheelIndicator.OFF};
        int selected = -1;
        for (int i = 0; i < modes.length; i++) if (modes[i] == wheelMode()) selected = i;
        showMenuChoices(UiText.get(R.string.hifi_light_mode_0bf899), new String[]{UiText.get(R.string.hifi_auto_by_sample_rate_c56294), UiText.get(R.string.hifi_fixed_color_64f880), UiText.get(R.string.hifi_off_3c151f)},
                selected, which -> {
                    int mode = modes[which];
                    if (mode == WheelIndicator.FIXED) chooseWheelColor();
                    else applyWheelMode(mode, wheelColor(), wheelRgb());
                });
    }

    private void chooseWheelColor() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_light_color_06984c));
        for (int i = 0; i < WheelIndicator.PRESETS.length; i++) {
            int preset = WheelIndicator.PRESETS[i];
            LinearLayout option = menuOption(body, WheelIndicator.names()[i], -1,
                    wheelMode() == WheelIndicator.FIXED && wheelColor() == preset, () -> {
                        dialog.dismiss();
                        applyWheelMode(WheelIndicator.FIXED, preset, wheelRgb());
                    });
            View swatch = new View(this);
            swatch.setBackground(rounded(WheelIndicator.SWATCHES[i], 11));
            swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(22), dp(22));
            size.rightMargin = dp(12);
            option.addView(swatch, 0, size);
        }
        String custom = wheelColor() == WheelIndicator.CUSTOM ? UiText.get(R.string.hifi_custom_rgb_da0249) + WheelIndicator.hex(wheelRgb()) : UiText.get(R.string.hifi_custom_rgb_683a71);
        menuOption(body, custom, LibraryIconView.SETTINGS,
                wheelMode() == WheelIndicator.FIXED && wheelColor() == WheelIndicator.CUSTOM, () -> {
                    dialog.dismiss();
                    chooseCustomWheelColor();
                });
        showMenuSheet(dialog, body);
    }

    private void chooseCustomWheelColor() {
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(UiText.get(R.string.hifi_custom_rgb_color_c95671));
        EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setHint("#RRGGBB");
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(7)});
        hex.setText(WheelIndicator.hex(wheelRgb()));
        addMenuInput(body, hex);
        View swatch = new View(this);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(36));
        size.setMargins(dp(10), 0, dp(10), dp(5));
        body.addView(swatch, size);
        swatch.setBackground(rounded(0xff000000 | wheelRgb(), 8));
        hex.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                int rgb = parseWheelRgb(value.toString());
                if (rgb >= 0) swatch.setBackground(rounded(0xff000000 | rgb, 8));
            }
            @Override public void afterTextChanged(android.text.Editable editable) {}
        });
        menuAction(body, UiText.get(R.string.hifi_apply_e15f96), () -> {
            int rgb = parseWheelRgb(hex.getText().toString());
            if (rgb <= 0) {
                hex.setError(rgb == 0 ? UiText.get(R.string.hifi_for_black_select_off_e000ab) : UiText.get(R.string.hifi_enter_six_hex_digits_775853));
                return;
            }
            dialog.dismiss();
            applyWheelMode(WheelIndicator.FIXED, WheelIndicator.CUSTOM, rgb);
        });
        showMenuSheet(dialog, body);
    }

    private static int parseWheelRgb(String input) {
        String value = input.startsWith("#") ? input.substring(1) : input;
        if (!value.matches("[0-9a-fA-F]{6}")) return -1;
        return Integer.parseInt(value, 16);
    }

    private void applyWheelMode(int mode, int preset, int color) {
        if (wheelBusy) return;
        wheelBusy = true;
        int previousMode = wheelMode(), previousPreset = wheelColor(), previousRgb = wheelRgb();
        helperExecutor.execute(() -> {
            int restoreMode = previousMode == WheelIndicator.UNKNOWN ? WheelIndicator.readMode() : previousMode;
            String result = WheelIndicator.apply(mode, preset, color);
            if ("ok".equals(result)) {
                prefs.edit().putInt(WheelIndicator.MODE_KEY, mode).putInt(WheelIndicator.COLOR_KEY, preset)
                        .putInt(WheelIndicator.RGB_KEY, color).apply();
            } else if (restoreMode != WheelIndicator.UNKNOWN) {
                WheelIndicator.apply(restoreMode, previousPreset, previousRgb);
            }
            uiHandler.post(() -> {
                wheelBusy = false;
                if (isDestroyed()) return;
                if (!"ok".equals(result)) {
                    message(UiText.get(R.string.hifi_could_not_change_wheel_light_check_root_access_in_magisk_d1bb06));
                } else if (page == WHEEL_LIGHT || page == DISPLAY) renderPreservingScroll();
            });
        });
    }

    private void showPhoneControl() {
        backHeader(UiText.get(R.string.hifi_phone_control_d29960));
        PhoneControlContent phone = new PhoneControlContent(this, palette,
                RemoteBluetooth.enabled(this), bluetoothStatus(), enabled -> {
                    prefs.edit().putBoolean(RemoteBluetooth.ENABLED, enabled).apply();
                    if (playerBinder != null) playerBinder.refreshBluetoothRemote();
                    renderPreservingScroll();
                }, () -> openSettingsPage(BLUETOOTH));
        content.addView(phone, new LinearLayout.LayoutParams(-1, -2));
    }

    private void refreshStorageSummary() {
        if (storageSummary == null) return;
        DeviceStatus.Space internal = DeviceStatus.internal(this);
        setTextIfChanged(storageSummary, internal == null ? "—" : internal.shortLabel());
    }

    private void showStorageSettings() {
        backHeader(UiText.get(R.string.hifi_storage_f8f371));
        StorageSettingsContent storage = new StorageSettingsContent(this, palette,
                DeviceStatus.internal(this), DeviceStatus.removable(this),
                () -> openDeviceSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                () -> openSettingsPage(USB_STORAGE));
        content.addView(storage, new LinearLayout.LayoutParams(-1, -2));
    }

    private String usbStorageLabel() {
        if (usbStorageBusy) return UiText.get(R.string.hifi_switching_1cdccb);
        return switch (usbStorageState) {
            case "active" -> UiText.get(R.string.hifi_connected_to_mac_d74f5d);
            case "idle" -> UiText.get(R.string.hifi_available_to_player_ef28f5);
            case "recovery" -> UiText.get(R.string.hifi_recovery_needed_3051c8);
            case "no_card" -> UiText.get(R.string.hifi_no_card_3f6285);
            case "unmounted" -> UiText.get(R.string.hifi_not_mounted_8a83e7);
            default -> UiText.get(R.string.hifi_checking_638f80);
        };
    }

    private String usbStorageError(String code) {
        return switch (code) {
            case "root_required", "root_unavailable" -> UiText.get(R.string.hifi_allow_root_for_hi_fi_control_in_magisk_to_use_this_mode_30c53f);
            case "usb_disconnected" -> UiText.get(R.string.hifi_connect_the_player_to_your_mac_over_usb_dc61d9);
            case "card_busy" -> UiText.get(R.string.hifi_could_not_unmount_the_card_close_apps_using_microsd_a00ba9);
            case "card_unavailable", "no_card" -> UiText.get(R.string.hifi_microsd_unavailable_3ff87c);
            case "needs_recovery" -> UiText.get(R.string.hifi_check_and_return_the_card_to_the_player_first_37b109);
            case "unsupported" -> UiText.get(R.string.hifi_usb_mass_storage_is_unavailable_on_this_device_or_firmware_d8bcfc);
            case "usb_mode" -> UiText.get(R.string.hifi_could_not_select_usb_mode_fb5495);
            case "card_usb_mode" -> UiText.get(R.string.hifi_exit_usb_dac_mode_first_d71dd5);
            case "card_active" -> UiText.get(R.string.hifi_return_the_memory_card_to_the_player_first_a3b57c);
            case "usb_port" -> UiText.get(R.string.hifi_could_not_select_usb_port_mode_0ce4d3);
            case "usb_debug" -> UiText.get(R.string.hifi_could_not_switch_usb_debugging_c29a09);
            case "usb_switch" -> UiText.get(R.string.hifi_the_player_could_not_apply_usb_mode_d13945);
            case "card_mount" -> UiText.get(R.string.hifi_android_could_not_mount_the_card_check_its_state_481636);
            case "timeout" -> UiText.get(R.string.hifi_switching_is_taking_too_long_check_usb_status_a3d9c1);
            default -> UiText.get(R.string.hifi_could_not_switch_usb_mode_2a70d4) + code + ")";
        };
    }

    private void refreshUsbStorageStatus() {
        if (usbStorageChecking || usbStorageBusy) return;
        usbStorageChecking = true;
        helperExecutor.execute(() -> {
            UsbMassStorageBridge.Result result = UsbMassStorageBridge.execute(this, "status");
            uiHandler.post(() -> {
                if (isDestroyed()) return;
                usbStorageChecking = false;
                if (result.success) {
                    usbStorageState = result.code;
                    usbStorageError = "";
                    if (page == USB_STORAGE) renderPreservingScroll();
                    else if (usbStorageSummary != null) setTextIfChanged(usbStorageSummary, usbStorageLabel());
                } else if (page == USB_STORAGE) {
                    usbStorageError = usbStorageError(result.code);
                    renderPreservingScroll();
                }
            });
        });
    }

    private void startUsbStorageAction(String action) {
        if (usbStorageBusy) return;
        usbStorageBusy = true;
        usbStorageError = "";
        if ("enable".equals(action) && playerBinder != null) playerBinder.prepareForUsbStorage();
        renderPreservingScroll();
        helperExecutor.execute(() -> {
            UsbMassStorageBridge.Result result = UsbMassStorageBridge.execute(this, action);
            uiHandler.post(() -> {
                if (isDestroyed()) return;
                usbStorageBusy = false;
                if (result.success) {
                    usbStorageState = result.code;
                    usbStorageError = "";
                    if ("idle".equals(result.code)) loadLibrary();
                } else {
                    usbStorageError = usbStorageError(result.code);
                }
                if (page == USB_STORAGE || page == QUICK) renderPreservingScroll();
                else if (usbStorageSummary != null) setTextIfChanged(usbStorageSummary, usbStorageLabel());
            });
        });
    }

    private void applyUsbControlState(String code) {
        String[] values = code.split("\\|", -1);
        if (values.length != 3) {
            usbControlError = UiText.get(R.string.hifi_could_not_read_usb_state_5fd2e8);
            return;
        }
        usbMode = values[0];
        usbPort = values[1];
        usbDebugEnabled = "1".equals(values[2]);
        usbControlError = "";
    }

    private void refreshUsbControlStatus() {
        if (usbControlBusy || usbControlChecking) return;
        usbControlChecking = true;
        helperExecutor.execute(() -> {
            UsbMassStorageBridge.Result result = UsbMassStorageBridge.execute(this, "usb_status");
            uiHandler.post(() -> {
                if (isDestroyed()) return;
                usbControlChecking = false;
                if (result.success) applyUsbControlState(result.code);
                else usbControlError = usbStorageError(result.code);
                if (page == USB_STORAGE) renderPreservingScroll();
            });
        });
    }

    private void startUsbControlAction(String action) {
        if (usbControlBusy || usbStorageBusy) return;
        boolean vendorAudioMode = "audio".equals(usbMode) || "audio_nopower".equals(usbMode);
        usbControlBusy = true;
        usbControlError = "";
        renderPreservingScroll();
        helperExecutor.execute(() -> {
            UsbMassStorageBridge.Result result = vendorAudioMode
                    ? UsbMassStorageBridge.executeLegacy(this, action) : UsbMassStorageBridge.execute(this, action);
            uiHandler.post(() -> {
                if (isDestroyed()) return;
                usbControlBusy = false;
                if (result.success) applyUsbControlState(result.code);
                else usbControlError = usbStorageError(result.code);
                if (page == USB_STORAGE) renderPreservingScroll();
            });
        });
    }

    private void chooseUsbMode() {
        String[] labels = {UiText.get(R.string.hifi_file_transfer_11a848), UiText.get(R.string.hifi_usb_dac_with_charging_ed0e96), UiText.get(R.string.hifi_usb_dac_without_charging_55b0f8), UiText.get(R.string.hifi_no_data_transfer_91bc79)};
        String[] actions = {"usb_mode_mtp", "usb_mode_audio", "usb_mode_audio_nopower", "usb_mode_charging"};
        String[] modes = {"mtp", "audio", "audio_nopower", "charging"};
        int selected = java.util.Arrays.asList(modes).indexOf(usbMode);
        showMenuChoices(UiText.get(R.string.hifi_usb_mode_68ff4b), labels, selected,
                choice -> startUsbControlAction(actions[choice]));
    }

    private void chooseUsbPort() {
        String[] labels = {UiText.get(R.string.hifi_automatic_353cf5), "OTG", UiText.get(R.string.hifi_device_dba20a)};
        String[] actions = {"usb_port_dual", "usb_port_source", "usb_port_sink"};
        String[] ports = {"dual", "source", "sink"};
        int selected = java.util.Arrays.asList(ports).indexOf(usbPort);
        showMenuChoices(UiText.get(R.string.hifi_usb_port_mode_d5e9a8), labels, selected,
                choice -> startUsbControlAction(actions[choice]));
    }

    private void showUsbStorageSettings() {
        backHeader("USB");
        UsbStorageSettingsContent pageContent = new UsbStorageSettingsContent(this, palette,
                usbStorageState, usbStorageBusy, usbStorageError, usbMode, usbPort,
                usbDebugEnabled, usbControlBusy, usbControlError,
                new UsbStorageSettingsContent.Actions() {
                    @Override public void chooseMode() { chooseUsbMode(); }
                    @Override public void choosePort() { chooseUsbPort(); }
                    @Override public void setDebug(boolean enabled) {
                        startUsbControlAction(enabled ? "usb_debug_on" : "usb_debug_off");
                    }
                    @Override public void enable() { startUsbStorageAction("enable"); }
                    @Override public void disable() {
                        confirmMenuAction(UiText.get(R.string.hifi_return_card_to_player_666e5b),
                                UiText.get(R.string.hifi_eject_musiccard_in_finder_on_your_mac_first_to_finish_writing_fil_1cb814),
                                UiText.get(R.string.hifi_card_ejected_return_c2c151), () -> startUsbStorageAction("disable"));
                    }
                    @Override public void recover() { startUsbStorageAction("recover"); }
                    @Override public void scanLibrary() { openLibraryScanDialog(); }
                });
        content.addView(pageContent, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showBatterySettings() {
        backHeader(UiText.get(R.string.hifi_battery_4ce398));
        batteryContent = new BatterySettingsContent(this, palette, batteryStatus);
        content.addView(batteryContent, new LinearLayout.LayoutParams(-1, -2));
    }

    private void refreshBatteryViews() {
        if (batterySummary != null) setTextIfChanged(batterySummary, batteryStatus.summary());
        if (batteryContent != null) batteryContent.update(batteryStatus);
    }

    private boolean shouldRefreshVolume() {
        return activityVisible && volumeView != null;
    }

    private void scheduleVolumeRefresh() {
        if (shouldRefreshVolume() && !uiHandler.hasCallbacks(volumeRefresh)) uiHandler.post(volumeRefresh);
    }

    private void updateVolumeControls() {
        if (volumeView == null || volumeValueView == null) return;
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (volumeView.getMax() != maximum) volumeView.setMax(maximum);
        if (!volumeView.isPressed() && volumeView.getProgress() != current)
            volumeView.setProgress(current);
        setTextIfChanged(volumeValueView, current + " / " + maximum);
    }

    private void showCompactVolume() {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        boolean remote = selectedOutputRemote && playerBinder != null;
        int maximum = remote ? 100 : audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = remote ? Math.max(0, remoteOutputVolume)
                : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (remote) playerBinder.refreshOutputVolume();
        if (compactVolumePopup == null) {
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(18), dp(12), dp(18), dp(8));
            panel.setBackground(rounded(palette.panel, 14));
            compactVolumeLabel = addText(panel, "", 13, palette.text, true, 0, 0);
            compactVolumeSlider = new SeekBar(this);
            tintSlider(compactVolumeSlider);
            panel.addView(compactVolumeSlider, new LinearLayout.LayoutParams(-1, dp(36)));
            compactVolumeSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    if (fromUser) {
                        if (!remote) {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                            updateVolumeControls();
                        }
                        compactVolumeLabel.setText((remote ? UiText.get(R.string.hifi_output_volume_e3cb3d) : UiText.get(R.string.hifi_volume_77e13b))
                                + " · " + value + " / " + maximum);
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar bar) { uiHandler.removeCallbacks(hideCompactVolume); }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    if (remote && playerBinder != null) {
                        remoteOutputVolume = bar.getProgress();
                        playerBinder.setOutputVolume(remoteOutputVolume);
                    }
                    uiHandler.postDelayed(hideCompactVolume, 1800);
                }
            });
            compactVolumePopup = new PopupWindow(panel, getResources().getDisplayMetrics().widthPixels - dp(32),
                    dp(86), false);
            compactVolumePopup.setBackgroundDrawable(new ColorDrawable(0x00000000));
            compactVolumePopup.setElevation(dp(12));
            compactVolumePopup.setOnDismissListener(() -> {
                compactVolumePopup = null;
                compactVolumeLabel = null;
                compactVolumeSlider = null;
            });
        }
        compactVolumeSlider.setMax(maximum);
        compactVolumeSlider.setProgress(current);
        compactVolumeLabel.setText((remote ? UiText.get(R.string.hifi_output_volume_e3cb3d) : UiText.get(R.string.hifi_volume_77e13b))
                + " · " + current + " / " + maximum);
        if (!compactVolumePopup.isShowing())
            compactVolumePopup.showAtLocation(root, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(48));
        uiHandler.removeCallbacks(hideCompactVolume);
        uiHandler.postDelayed(hideCompactVolume, 1800);
    }

    private void showWifi() {
        backHeader("Wi-Fi");
        WifiSettingsContent wifi = new WifiSettingsContent(this, palette, isWifiEnabled(),
                wifiConnected, wifiLoading, wifiNetworks, wifiError, this::toggleWifi,
                this::requestWifiScan, this::chooseWifi);
        content.addView(wifi, new LinearLayout.LayoutParams(-1, -2));
    }

    private void requestWifiScan() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, WIFI_SCAN_PERMISSION);
        } else {
            loadWifiNetworks(true);
        }
    }

    private void loadWifiNetworks(boolean refresh) {
        wifiLoading = true;
        if (page == WIFI) render();
        helperExecutor.execute(() -> {
            WifiBridge.Snapshot snapshot = WifiBridge.load(this, refresh);
            uiHandler.post(() -> {
                wifiNetworks = snapshot.networks;
                wifiConnected = snapshot.connected;
                wifiError = snapshot.error;
                wifiLoading = false;
                if (page == WIFI) render();
            });
        });
    }

    private void chooseWifi(WifiBridge.Network network) {
        if (network.security.equals("unsupported")) {
            message(UiText.get(R.string.hifi_this_wi_fi_security_type_is_not_supported_yet_cac689));
            return;
        }
        if (network.security.equals("open") || network.security.equals("owe")) {
            confirmMenuAction(network.ssid, UiText.get(R.string.hifi_connect_to_this_network_06c237), UiText.get(R.string.hifi_connect_3af435),
                    () -> connectWifi(network, ""));
            return;
        }
        EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setHint(UiText.get(R.string.hifi_wi_fi_password_f0eada));
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Dialog dialog = new Dialog(this);
        LinearLayout body = menuSheetBody(network.ssid);
        addMenuInput(body, password);
        menuAction(body, UiText.get(R.string.hifi_connect_3af435), () -> {
            dialog.dismiss();
            connectWifi(network, password.getText().toString());
        });
        showMenuSheet(dialog, body);
    }

    private void connectWifi(WifiBridge.Network network, String password) {
        if ((network.security.equals("wpa2") || network.security.equals("wpa3")) && password.length() < 8) {
            message(UiText.get(R.string.hifi_password_must_contain_at_least_8_characters_1ecabc));
            return;
        }
        helperExecutor.execute(() -> {
            boolean requested = WifiBridge.connect(this, network, password);
            WifiBridge.Snapshot snapshot = null;
            if (requested) {
                for (int attempt = 0; attempt < 10; attempt++) {
                    try { Thread.sleep(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                    snapshot = WifiBridge.load(this, false);
                    if (network.ssid.equals(snapshot.connected)) break;
                }
            }
            WifiBridge.Snapshot finalSnapshot = snapshot;
            uiHandler.post(() -> {
                if (finalSnapshot != null) {
                    wifiConnected = finalSnapshot.connected;
                    wifiNetworks = finalSnapshot.networks;
                    wifiError = finalSnapshot.error;
                    if (page == WIFI) render();
                }
                if (!network.ssid.equals(wifiConnected)) message(UiText.get(R.string.hifi_could_not_connect_to_network_e01b58));
            });
        });
    }

    private boolean hasBluetoothPermission() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }

    private void refreshBluetoothDevices() {
        bluetoothDevices.clear();
        if (!hasBluetoothPermission()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        try {
            for (BluetoothDevice device : adapter.getBondedDevices())
                bluetoothDevices.put(device.getAddress(), device);
        } catch (SecurityException ignored) { }
    }

    private void showBluetooth() {
        backHeader("Bluetooth");
        if (BluetoothAdapter.getDefaultAdapter() == null) {
            addText(content, UiText.get(R.string.hifi_bluetooth_is_unavailable_on_this_device_6b5a76), 13, palette.muted, false, 8, 0);
            return;
        }
        if (!hasBluetoothPermission()) {
            action(content, UiText.get(R.string.hifi_allow_bluetooth_access_8e811d), () -> requestPermissions(
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN},
                    BLUETOOTH_PERMISSION), true, -1, 8);
            return;
        }
        boolean enabledNow = isBluetoothEnabled();
        ArrayList<BluetoothDevice> paired = new ArrayList<>();
        ArrayList<BluetoothDevice> available = new ArrayList<>();
        if (enabledNow) for (BluetoothDevice device : bluetoothDevices.values()) {
            try {
                if (device.getBondState() == BluetoothDevice.BOND_BONDED) paired.add(device);
                else if (device.getName() != null && !device.getName().isBlank()) available.add(device);
            } catch (SecurityException ignored) { }
        }
        BluetoothSettingsContent bluetooth = new BluetoothSettingsContent(this, palette, enabledNow,
                bluetoothSinkMode, phoneStatus(), bluetoothScanning, paired, available,
                this::toggleBluetooth, this::chooseBluetoothMode,
                () -> openSettingsPage(PHONE_CONTROL), this::scanBluetoothDevices,
                this::chooseBluetoothDevice);
        content.addView(bluetooth, new LinearLayout.LayoutParams(-1, -2));
    }

    private void scanBluetoothDevices() {
        if (!hasBluetoothPermission()) return;
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        refreshBluetoothDevices();
        try {
            bluetoothScanning = adapter.startDiscovery();
            if (!bluetoothScanning) message(UiText.get(R.string.hifi_could_not_start_bluetooth_discovery_9a75ec));
        } catch (SecurityException e) { message(UiText.get(R.string.hifi_bluetooth_discovery_is_not_permitted_81f92e)); }
        if (page == BLUETOOTH) render();
    }

    private void chooseBluetoothDevice(BluetoothDevice device) {
        if (!hasBluetoothPermission()) return;
        try {
            String name = device.getName() == null ? device.getAddress() : device.getName();
            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
                confirmMenuAction(name,
                        UiText.get(R.string.hifi_device_paired_connecting_its_audio_profile_from_the_launcher_is_n_a6e18e), null, null);
            } else {
                confirmMenuAction(name, UiText.get(R.string.hifi_start_pairing_accac4), UiText.get(R.string.hifi_pair_a16229), () -> {
                    try {
                        if (!device.createBond()) message(UiText.get(R.string.hifi_could_not_start_pairing_7c1b2f));
                    } catch (SecurityException e) { message(UiText.get(R.string.hifi_no_pairing_permission_2cfd42)); }
                });
            }
        } catch (SecurityException e) { message(UiText.get(R.string.hifi_cannot_access_bluetooth_device_ff417d)); }
    }

    private void loadBluetoothMode() {
        helperExecutor.execute(() -> {
            boolean mode = BluetoothBridge.sinkMode();
            uiHandler.post(() -> {
                bluetoothSinkMode = mode;
                if (page == BLUETOOTH) renderPreservingScroll();
                else refreshQuickControls();
            });
        });
    }

    private void chooseBluetoothMode() {
        String[] modes = {UiText.get(R.string.hifi_audio_transmitter_0992b8), UiText.get(R.string.hifi_audio_receiver_214cf9)};
        showMenuChoices(UiText.get(R.string.hifi_bluetooth_mode_305e05), modes, bluetoothSinkMode ? 1 : 0, choice -> {
            boolean sink = choice == 1;
            if (sink == bluetoothSinkMode) return;
            confirmMenuAction(UiText.get(R.string.hifi_restart_bluetooth_c91222),
                    UiText.get(R.string.hifi_current_connections_will_be_interrupted_while_switching_modes_0b32c7), UiText.get(R.string.hifi_switch_6c5a2b),
                    () -> switchBluetoothMode(sink));
        });
    }

    private void switchBluetoothMode(boolean sink) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        boolean wasEnabled = adapter != null && adapter.isEnabled();
        helperExecutor.execute(() -> {
            boolean success = BluetoothBridge.sinkMode(sink, wasEnabled);
            uiHandler.post(() -> {
                if (success) bluetoothSinkMode = sink;
                if (!success) message(UiText.get(R.string.hifi_could_not_change_bluetooth_mode_08e0d0));
                if (page == BLUETOOTH) render();
                if (success && sink) requestBluetoothDiscoverable(20);
            });
        });
    }

    private void requestBluetoothDiscoverable(int attemptsLeft) {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT}, DISCOVERABLE_PERMISSION);
            return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled()) {
            Intent request = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            request.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 0);
            try { startActivity(request); }
            catch (RuntimeException e) {
                message(UiText.get(R.string.hifi_could_not_enable_bluetooth_visibility_376656));
            }
        } else if (attemptsLeft > 0) {
            uiHandler.postDelayed(() -> requestBluetoothDiscoverable(attemptsLeft - 1), 250);
        }
    }

    private void toggleBluetooth(boolean enabled) {
        helperExecutor.execute(() -> {
            boolean success = BluetoothBridge.enabled(enabled);
            uiHandler.post(() -> {
                if (!success) message(UiText.get(R.string.hifi_could_not_switch_bluetooth_c3060b));
                else awaitBluetoothState(enabled, 20);
            });
        });
    }

    private void awaitBluetoothState(boolean enabled, int attemptsLeft) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled() == enabled) {
            if (enabled) refreshBluetoothDevices();
            if (page == BLUETOOTH) render();
        } else if (attemptsLeft > 0) {
            uiHandler.postDelayed(() -> awaitBluetoothState(enabled, attemptsLeft - 1), 250);
        } else {
            message(UiText.get(R.string.hifi_bluetooth_did_not_reach_the_requested_state_e72a90));
            if (page == BLUETOOTH) render();
        }
    }

    private void showAudioSettings() {
        backHeader(UiText.get(R.string.hifi_audio_path_f6fa2a));
        String gain = audioGlobal(GAIN_KEY, "middle");
        String dsd = audioGlobal("vendor.audio.hiby.hw.dsd_filter", "dsd_high");
        String[] filters = {"dsd_low", "dsd_middle", "dsd_high"};
        String[] filterLabels = {"DSD LOW", "DSD MIDDLE", "DSD HIGH"};
        String knob = audioGlobal("is_Knnob_reserve_on", "off");
        String mqa = audioGlobal("mqa_function", "on");
        String maxKey = "yes".equals(Settings.Global.getString(getContentResolver(), "current_out_put_is_preout")) ?
                "max_volume_value_preout" : "max_volume_value";
        AudioSettingsContent.State state = new AudioSettingsContent.State();
        state.dac = dacLabel();
        state.gain = audioChoice(gain, GAIN_VALUES, GAIN_LABELS);
        state.dsd = audioChoice(dsd, filters, filterLabels);
        state.balance = Math.max(-20, Math.min(20,
                Settings.Global.getInt(getContentResolver(), "vendor.audio.hiby.hw.lrbalance", 0)));
        state.maximum = Math.max(0, Math.min(100, Settings.System.getInt(getContentResolver(), maxKey, 100)));
        state.dlnaVolume = dlnaDefaultVolumeLabel();
        state.showWheel = hasWheelIndicator();
        state.wheel = wheelSummary();
        state.knob = "on".equals(knob) ? UiText.get(R.string.hifi_counterclockwise_f827dc) : UiText.get(R.string.hifi_clockwise_aea6e5);
        state.mqa = "on".equals(mqa) ? UiText.get(R.string.hifi_enabled_0b8162) : UiText.get(R.string.hifi_disabled_5a577d);
        state.peq = peqStatus();
        AudioSettingsContent audio = new AudioSettingsContent(this, palette, state,
                new AudioSettingsContent.Actions() {
                    @Override public void selectDac() { chooseDacMode(); }
                    @Override public void selectGain() {
                        selectAudio("Gain", "gain", gain, GAIN_VALUES, GAIN_LABELS);
                    }
                    @Override public void selectDsd() {
                        selectAudio(UiText.get(R.string.hifi_dsd_filter_022fb5), "dsd_filter", dsd, filters, filterLabels);
                    }
                    @Override public void setBalance(int value) {
                        applyAudio("balance", String.valueOf(value));
                    }
                    @Override public void setMaximum(int value) {
                        if (!requireSystemWrite()) return;
                        Settings.System.putInt(getContentResolver(), maxKey, value);
                        AudioManager manager = (AudioManager) getSystemService(AUDIO_SERVICE);
                        if (manager.getStreamVolume(AudioManager.STREAM_MUSIC) > value)
                            manager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                    }
                    @Override public void selectDlnaVolume() { showDlnaDefaultVolume(); }
                    @Override public void selectKnob() {
                        selectAudio(UiText.get(R.string.hifi_wheel_direction_ea05e9), "knob", knob,
                                new String[]{"off", "on"},
                                new String[]{UiText.get(R.string.hifi_clockwise_5f5705), UiText.get(R.string.hifi_counterclockwise_f7d4e0)});
                    }
                    @Override public void selectMqa() {
                        selectAudio(UiText.get(R.string.hifi_mqa_decoder_956863), "mqa", mqa,
                                new String[]{"off", "on"}, new String[]{UiText.get(R.string.hifi_disabled_5a577d), UiText.get(R.string.hifi_enabled_0b8162)});
                    }
                    @Override public void openWheelLight() { openSettingsPage(WHEEL_LIGHT); }
                    @Override public void openPeq() { openSettingsPage(PEQ); }
                });
        content.addView(audio, new LinearLayout.LayoutParams(-1, -2));
        wheelSummary = audio.wheelValue;
        if (state.showWheel) readWheelMode();
        volumeValueView = audio.volumeValue;
        volumeView = audio.volume;
        updateVolumeControls();
    }

    private String audioGlobal(String key, String fallback) {
        String value = Settings.Global.getString(getContentResolver(), key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private String audioChoice(String value, String[] values, String[] labels) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return labels[i];
        return value;
    }

    private void selectAudio(String title, String setting, String current, String[] values, String[] labels) {
        int selected = java.util.Arrays.asList(values).indexOf(current);
        showMenuChoices(title, labels, selected, which -> {
            if (!values[which].equals(current)) applyAudio(setting, values[which]);
        });
    }

    private void applyAudio(String setting, String value) {
        boolean preout = "yes".equals(Settings.Global.getString(getContentResolver(), "current_out_put_is_preout"));
        helperExecutor.execute(() -> {
            String result = RootBridge.audio(setting, value, preout);
            uiHandler.post(() -> {
                if (isFinishing()) return;
                if ("ok".equals(result)) {
                    if (page == AUDIO) renderPreservingScroll();
                    else refreshQuickControls();
                } else if ("error=magisk_permission_required".equals(result)) {
                    message(UiText.get(R.string.hifi_allow_root_for_hi_fi_control_in_magisk_to_change_hardware_setting_d583c3));
                } else message(UiText.get(R.string.hifi_could_not_apply_parameter_58ee5b) + result);
            });
        });
    }

    private boolean requireSystemWrite() {
        if (Settings.System.canWrite(this)) return true;
        startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
        message(UiText.get(R.string.hifi_allow_changes_to_system_settings_c5ba4e));
        return false;
    }

    private void showPeqSettings() {
        backHeader(UiText.get(R.string.hifi_equalizer_352978));
        JSONObject data = CayinPeq.load(this);
        if (!CayinPeq.canEdit(this)) {
            action(content, UiText.get(R.string.hifi_allow_modifying_system_settings_c84fd5), this::requireSystemWrite, true, -1, 8);
            return;
        }
        PeqSettingsContent peq = new PeqSettingsContent(this, palette, data, selectedPeqBand,
                new PeqSettingsContent.Actions() {
                    @Override public void graphChanged(int index, JSONObject changed, boolean moved) {
                        selectedPeqBand = index;
                        if (moved) {
                            try { CayinPeq.saveBand(MainActivity.this, changed, index); }
                            catch (Exception e) { message(UiText.get(R.string.hifi_could_not_save_peq_band_79559c)); }
                        }
                        render();
                    }
                    @Override public void selectBand(int index) {
                        selectedPeqBand = index;
                        int scrollY = scrollView.getScrollY();
                        render();
                        ScrollView restored = scrollView;
                        restored.post(() -> restored.scrollTo(0, scrollY));
                    }
                    @Override public void chooseFilter(JSONObject current, JSONObject band, PeqGraphView graph) {
                        String[] filters = {"Low Shelf", "Peaking", "High Shelf"};
                        showMenuChoices(UiText.get(R.string.hifi_filter_type_5f6151), filters, band.optInt("filter", 1), which -> {
                            try {
                                band.put("filter", which);
                                CayinPeq.saveBand(MainActivity.this, current, selectedPeqBand);
                                graph.invalidate();
                            } catch (Exception e) { message(UiText.get(R.string.hifi_could_not_save_peq_parameter_bb97d9)); }
                            render();
                        });
                    }
                    @Override public void error(String text) { message(text); }
                });
        selectedPeqBand = peq.selectedBand;
        content.addView(peq, new LinearLayout.LayoutParams(-1, -2));
        JSONArray bands = data.optJSONArray("bands");
        if (bands != null && bands.length() > 0 && bands.optJSONObject(selectedPeqBand) != null)
            action(content, UiText.get(R.string.hifi_exact_band_values_89483e), () -> editPeqBand(data, selectedPeqBand), false, -1, 7);
    }

    private void editPeqBand(JSONObject data, int index) {
        JSONObject band = data.optJSONArray("bands").optJSONObject(index);
        if (band == null) return;
        Dialog dialog = new Dialog(this);
        LinearLayout form = menuSheetBody(UiText.get(R.string.hifi_band_78ed8a) + (index + 1));
        EditText freq = peqInput(form, UiText.get(R.string.hifi_frequency_hz_30_20000_4aac10), String.valueOf(band.optInt("freq", 1000)));
        EditText q = peqInput(form, "Q · 0,2–20", String.valueOf(band.optDouble("q", 0.2)));
        EditText gain = peqInput(form, UiText.get(R.string.hifi_gain_db_9_9_d156b4), String.valueOf(band.optDouble("gain", 0)));
        String[] filters = {"Low Shelf", "Peaking", "High Shelf"};
        int[] filter = {Math.max(0, Math.min(2, band.optInt("filter", 1)))};
        TextView filterLabel = text(UiText.get(R.string.hifi_filter_type_abf410) + filters[filter[0]], 15, palette.text, false);
        filterLabel.setPadding(dp(10), 0, dp(10), 0);
        filterLabel.setGravity(Gravity.CENTER_VERTICAL);
        filterLabel.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        form.addView(filterLabel, new LinearLayout.LayoutParams(-1, dp(48)));
        filterLabel.setOnClickListener(view -> showMenuChoices(UiText.get(R.string.hifi_filter_type_5f6151), filters, filter[0], choice -> {
            filter[0] = choice;
            filterLabel.setText(UiText.get(R.string.hifi_filter_type_abf410) + filters[choice]);
        }));
        CheckBox active = new CheckBox(this);
        active.setText(UiText.get(R.string.hifi_band_enabled_f6a993));
        active.setTextColor(palette.text);
        active.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{palette.accent, palette.muted}));
        active.setChecked(band.optInt("enable", 0) == 1);
        form.addView(active);
        menuAction(form, UiText.get(R.string.hifi_save_b4d30c), () -> {
            try {
                double f = Double.parseDouble(freq.getText().toString().replace(',', '.'));
                double quality = Double.parseDouble(q.getText().toString().replace(',', '.'));
                double db = Double.parseDouble(gain.getText().toString().replace(',', '.'));
                if (f < 30 || f > 20000 || quality < 0.2 || quality > 20 || db < -9 || db > 9)
                    throw new IllegalArgumentException();
                band.put("freq", f);
                band.put("q", quality);
                band.put("gain", db);
                band.put("filter", filter[0]);
                band.put("enable", active.isChecked() ? 1 : 0);
                CayinPeq.saveBand(this, data, index);
                dialog.dismiss();
                render();
            } catch (Exception e) { message(UiText.get(R.string.hifi_check_the_frequency_q_and_gain_ranges_ef18ae)); }
        });
        showMenuSheet(dialog, form);
    }

    private EditText peqInput(LinearLayout form, String hint, String value) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(value);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        addMenuInput(form, input);
        return input;
    }

    private SettingsUi settingsUi() {
        if (settingsUi == null) settingsUi = new SettingsUi(this, palette, content);
        return settingsUi;
    }

    private LinearLayout settingsGroup(String title) { return settingsUi().group(title); }

    private TextView settingsRow(LinearLayout group, String title, String value, int icon, Runnable open) {
        return settingsUi().row(group, title, value, icon, open);
    }

    private void tintSlider(SeekBar slider) {
        tintSlider(slider, palette);
    }

    private void tintSlider(SeekBar slider, Palette colors) {
        android.content.res.ColorStateList accent = android.content.res.ColorStateList.valueOf(colors.accent);
        slider.setProgressTintList(accent);
        slider.setThumbTintList(accent);
    }

    private Drawable dividerBackground() {
        android.graphics.drawable.LayerDrawable line = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{new ColorDrawable(palette.line)});
        line.setLayerHeight(0, dp(1));
        line.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
        return line;
    }

    private void deviceRow(String title, String detail, Runnable onClick) {
        deviceRow(content, title, detail, onClick);
    }

    private void deviceRow(LinearLayout parent, String title, String detail, Runnable onClick) {
        deviceRow(parent, title, detail, null, null, onClick);
    }

    private void deviceRow(LinearLayout parent, String title, String detail, Drawable icon, View trailing,
                           Runnable onClick) {
        settingsUi().deviceRow(parent, title, detail, icon, trailing, onClick, isSettingsPage());
    }

    private void openDeviceSettings(String action) {
        try {
            startActivity(new Intent(action).setPackage("com.android.settings"));
        } catch (Exception e) {
            message(UiText.get(R.string.hifi_could_not_open_this_settings_section_f948a0));
        }
    }

    private void openExternalMediaSettings() {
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

    private int miniPlayerSpace() {
        if (libraryIndex.songs.isEmpty()) return page == COLLECTION ? 64 : 0;
        return page == COLLECTION ? 112 : 67;
    }

    private void styleMiniDock() {
        int accent = palette.accent;
        int shade = palette.panel;
        miniDock.setBackground(rounded(shade, 19));
        miniProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
    }

    private void addAppsShortcut(FrameLayout area, int bottomMargin) {
        LinearLayout shortcut = row();
        shortcut.setGravity(Gravity.CENTER);
        shortcut.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable pill = rounded(palette.panel, 7);
        pill.setStroke(dp(1), palette.line);
        shortcut.setBackground(pill);
        shortcut.setContentDescription(UiText.get(R.string.hifi_apps_39c4b4));
        shortcut.setFocusable(true);
        shortcut.setOnClickListener(v -> openPage(APPS));
        LibraryIconView icon = new LibraryIconView(this, LibraryIconView.APPS, Palette.ICON);
        shortcut.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView label = text(UiText.get(R.string.hifi_apps_39c4b4), 12, palette.text, true);
        label.setPadding(dp(5), 0, 0, 0);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shortcut.addView(label);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, dp(44),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(bottomMargin);
        area.addView(shortcut, params);
    }

    private void showMiniPlayer() {
        boolean collection = page == COLLECTION;
        boolean library = page == LIBRARY;
        boolean showDock = !libraryIndex.songs.isEmpty();
        if (!showDock && !collection) return;
        scrollView.setClipToPadding(false);
        scrollView.setPadding(0, 0, 0, dp(miniPlayerSpace()));
        miniPlayerArea = new FrameLayout(this);
        // The floating card has its own surface; the area around it stays transparent.
        int dockAreaHeight = !showDock || library ? miniPlayerSpace() : 151;
        shell.addView(miniPlayerArea, new FrameLayout.LayoutParams(-1, dp(dockAreaHeight), Gravity.BOTTOM));
        if (collection) addAppsShortcut(miniPlayerArea, showDock ? 78 : 12);
        if (!showDock) return;

        LinearLayout container = new MiniPlayerDock(this, () -> openPlayer(false));
        container.setOrientation(LinearLayout.VERTICAL);
        container.setOnClickListener(v -> openPlayer(false));
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        dockParams.setMargins(dp(15), 0, dp(15), dp(9));
        miniPlayerArea.addView(container, dockParams);
        miniDock = container;

        LinearLayout dock = row();
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(8), 0, dp(6), 0);
        container.addView(dock, new LinearLayout.LayoutParams(-1, dp(49)));

        LinearLayout track = row();
        track.setGravity(Gravity.CENTER_VERTICAL);
        dock.addView(track, new LinearLayout.LayoutParams(0, -1, 1));
        miniArtwork = new ImageView(this);
        miniArtwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArtwork.setBackground(rounded(palette.art, 6));
        AlbumArtwork.show(miniArtwork, artBitmap);
        miniArtwork.setClipToOutline(true);
        track.addView(miniArtwork, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(8), 0, 0, 0);
        track.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        miniTitle = addText(labels, localTrackTitle(), 13, palette.text, true, 0, 0);
        miniArtist = addText(labels, localTrackArtist(), 11, palette.muted, false, 2, 0);
        for (TextView label : new TextView[]{miniTitle, miniArtist}) {
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        track.setOnClickListener(v -> openPlayer(false));
        miniPreviousButton = miniTransportButton(dock, TransportButton.PREVIOUS, () -> {
            if (hasExternalMiniPlayer()) {
                ExternalMediaSessions.Session session = externalSession;
                if (session != null && session.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) {
                    session.previous();
                } else if (canSeekExternal(session)) {
                    session.seek(Math.max(0, session.position() - 5000));
                }
            } else if (!trackUri.isEmpty()) {
                sendPlayer(PlayerService.PREVIOUS);
            }
        });
        installHoldSeek(miniPreviousButton, -1);
        miniPlayButton = miniTransportButton(dock, playing ? TransportButton.PAUSE : TransportButton.PLAY,
                this::toggle);
        miniNextButton = miniTransportButton(dock, TransportButton.NEXT, () -> {
            if (externalSession != null) externalSession.next();
            else if (!hasExternalMiniPlayer()) sendPlayer(PlayerService.NEXT);
        });
        miniProgress = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x35ffffff));
        miniProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(2));
        progressParams.setMargins(dp(25), 0, dp(25), dp(3));
        container.addView(miniProgress, progressParams);
        styleMiniDock();
        shell.requestApplyInsets();
    }

    private boolean isSettingsPage() {
        return page == QUICK || page == DISPLAY || page == STORAGE || page == BATTERY || page == PHONE_CONTROL
                || page == WHEEL_LIGHT || page == USB_STORAGE || page == APP_SETTINGS || page == EXTERNAL_PLAYERS
                || page == AUDIO || page == PEQ || page == WIFI || page == BLUETOOTH;
    }

    private boolean hasBackHeader() {
        return isSettingsPage() || (page == LIBRARY && libraryMode >= 0);
    }

    private boolean isSettingsMenu() {
        return isSettingsPage() || menuOverlay != null;
    }

    private void backHeader(String heading) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), 0, dp(20), 0);
        boolean libraryHeader = page == LIBRARY;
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
            View search = addHeaderIcon(row, librarySearchOpen ? LibraryIconView.CLOSE : LibraryIconView.SEARCH,
                    librarySearchOpen ? UiText.get(R.string.hifi_close_search_28b28d) : UiText.get(R.string.hifi_search_library_d844f2), this::toggleLibrarySearch);
            search.setSelected(librarySearchOpen);
        } else {
            row.addView(new View(this), new LinearLayout.LayoutParams(dp(HEADER_BUTTON_SIZE_DP), dp(HEADER_BUTTON_SIZE_DP)));
        }
    }

    private View addHeaderIcon(LinearLayout header, int kind, String label, Runnable action) {
        return addHeaderIcon(header, kind, label, false, action);
    }

    private LibraryIconView menuIcon(int kind) {
        LibraryIconView icon = new LibraryIconView(this, kind, Palette.ICON, true);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private LinearLayout.LayoutParams menuIconSize() {
        return new LinearLayout.LayoutParams(dp(MENU_ICON_SIZE_DP), dp(MENU_ICON_SIZE_DP));
    }

    private View addHeaderIcon(LinearLayout header, int kind, String label, boolean outlined, Runnable action) {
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

    private TextView action(LinearLayout parent, String label, Runnable onClick, boolean accent, int widthDp, int topDp) {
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

    private TransportButton miniTransportButton(LinearLayout parent, int symbol, Runnable onClick) {
        TransportButton button = new TransportButton(this, symbol, Palette.ICON,
                dp(symbol == TransportButton.PLAY || symbol == TransportButton.PAUSE ? 16 : 12));
        button.setBackground(PlaybackDeck.flatKey(palette, dp(20)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(42), dp(45));
        params.leftMargin = params.rightMargin = dp(1);
        parent.addView(button, params);
        button.setFocusable(true);
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    private TextView addText(LinearLayout parent, String value, int sp, int color, boolean bold, int topDp, int bottomDp) {
        TextView view = text(value, sp, color, bold);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        parent.addView(view, lp);
        return view;
    }

    private void setTextIfChanged(TextView view, String value) {
        value = UiText.metadataLabel(value);
        if (view != null && !value.contentEquals(view.getText())) view.setText(value);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(UiText.metadataLabel(value));
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }

    private void selectPlaybackSource() {
        ExternalMediaSessions.Session previous = externalSession;
        if (hasPinnedExternalPlayer()) {
            if (activityVisible) externalSession = externalMedia.selectPinned(preferredMiniPlayer);
        } else if (!preferredMiniPlayer.isEmpty() || playing || localStarting) {
            externalSession = null;
        } else if (activityVisible) {
            externalSession = externalMedia.select(previous, trackUri.isEmpty());
        }
        uiHandler.removeCallbacks(externalProgress);
        if (previous != externalSession) {
            externalArtworkUri = null;
            externalArtwork = null;
        }
        boolean externalScreen = page == HOME && !localPlayerScreen && hasExternalMiniPlayer();
        if (page == HOME && ((externalSource != null) != externalScreen
                || (externalScreen && previous != externalSession))) render();
        else {
            updatePlaybackViews();
        }
        scheduleExternalProgress();
        refreshExternalPlayerRows(false);
    }

    private void updateExternalViews() {
        ExternalMediaSessions.Session session = externalSession;
        updateExternalArtwork(session);
        String app = session == null ? preferredMiniPlayerLabel : session.appLabel;
        String title = session == null ? app : session.title();
        String subtitle = session == null ? UiText.get(R.string.hifi_waiting_for_playback_19f47a) : session.subtitle();
        setTextIfChanged(miniTitle, title);
        setTextIfChanged(miniArtist, subtitle);
        setTextIfChanged(titleView, title);
        setTextIfChanged(artistView, subtitle);
        setTextIfChanged(albumView, session == null ? "" : session.album());
        setTextIfChanged(playerSourceTitle, app);
        if (externalSource != null) setExternalQueueEnabled();
        setTextIfChanged(externalSource, UiText.get(R.string.hifi_open_357df1) + app);

        int symbol = session != null && session.showsPause() ? TransportButton.PAUSE : TransportButton.PLAY;
        if (miniPlayButton != null) miniPlayButton.setSymbol(symbol);
        if (playButton != null) playButton.setSymbol(symbol);
        boolean canToggle = session != null && session.canToggle();
        boolean canSkip = session != null && session.supports(PlaybackState.ACTION_SKIP_TO_NEXT);
        setTransportEnabled(miniPlayButton, canToggle);
        setTransportEnabled(playButton, canToggle);
        setTransportEnabled(miniNextButton, canSkip);
        boolean canGoBack = session != null && session.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS);
        setTransportEnabled(miniPreviousButton, canGoBack || canSeekExternal(session));
        if (miniPreviousButton != null) {
            miniPreviousButton.setContentDescription(canGoBack ? UiText.get(R.string.hifi_previous_track_3fbf9e) : UiText.get(R.string.hifi_seek_backward_d8cd4f));
        }
        setTransportEnabled(externalNext, canSkip || canSeekExternal(session));
        setTransportEnabled(externalPrevious, (session != null && session.supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
                || canSeekExternal(session));
        if (progressView != null) {
            boolean seekable = session != null && session.duration() > 0 && session.supports(PlaybackState.ACTION_SEEK_TO);
            progressView.setEnabled(seekable);
            progressView.setContentDescription(seekable ? UiText.get(R.string.hifi_playback_position_483ce8) : UiText.get(R.string.hifi_playback_progress_3178ab));
        }
        updateExternalProgress();
    }

    private void updateExternalArtwork(ExternalMediaSessions.Session session) {
        if (miniArtwork == null && artworkView == null) return;
        Bitmap bitmap = session == null ? null : session.artwork();
        Uri uri = session == null ? null : session.artworkUri();
        if (bitmap != null || uri == null || !"content".equals(uri.getScheme())) {
            externalArtworkUri = null;
            externalArtwork = bitmap;
        } else if (!uri.equals(externalArtworkUri)) {
            externalArtworkUri = uri;
            externalArtwork = null;
            externalArtworkExecutor.execute(() -> {
                Bitmap decoded = CoverDecoder.content(this, uri, 640);
                if (decoded == null) return;
                uiHandler.post(() -> {
                    if (externalSession != session || !uri.equals(externalArtworkUri) || isDestroyed()) return;
                    externalArtwork = decoded;
                    applyExternalArtwork();
                });
            });
        }
        applyExternalArtwork();
    }

    private void applyExternalArtwork() {
        if (miniArtwork != null) {
            AlbumArtwork.show(miniArtwork, externalArtwork);
            miniShowsExternalArtwork = true;
        }
        if (artworkView != null && externalSource != null) {
            artworkView.setArtwork(externalArtwork);
            applyArtworkColors(externalArtwork);
        }
    }

    private boolean shouldRefreshExternalProgress() {
        return activityVisible && (miniProgress != null || externalSource != null)
                && externalSession != null && externalSession.isPlaying();
    }

    private void scheduleExternalProgress() {
        if (shouldRefreshExternalProgress() && !uiHandler.hasCallbacks(externalProgress))
            uiHandler.postDelayed(externalProgress, 500);
    }

    private void updateExternalProgress() {
        if (miniProgress == null && externalSource == null) return;
        int elapsed = externalSession == null ? 0 : externalSession.position();
        int end = externalSession == null ? 0 : externalSession.duration();
        if (miniProgress != null) {
            miniProgress.setMax(Math.max(1, end));
            miniProgress.setProgress(end > 0 ? elapsed : 0);
        }
        if (progressView != null && !scrubbing) {
            progressView.setMax(Math.max(1, end));
            progressView.setProgress(end > 0 ? elapsed : 0);
            setTextIfChanged(timeView, formatTime(elapsed));
            setTextIfChanged(durationView, end > 0 ? formatTime(end) : "—");
        }
    }

    private boolean canSeekExternal(ExternalMediaSessions.Session session) {
        return session != null && session.duration() > 0 && session.supports(PlaybackState.ACTION_SEEK_TO);
    }

    private void setTransportEnabled(TransportButton button, boolean enabled) {
        if (button == null) return;
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .38f);
    }

    private void updatePlaybackViews() {
        if (externalSource != null || (miniTitle != null && hasExternalMiniPlayer())) {
            updateExternalViews();
            return;
        }
        updateFavoriteButton();
        String title = localTrackTitle();
        String artist = localTrackArtist();
        setTextIfChanged(titleView, title);
        setTextIfChanged(artistView, artist);
        setTextIfChanged(albumView, trackAlbum);
        setTextIfChanged(miniTitle, title);
        setTextIfChanged(miniArtist, artist);
        if (miniArtwork != null && miniShowsExternalArtwork) {
            AlbumArtwork.show(miniArtwork, artBitmap);
            miniShowsExternalArtwork = false;
        }
        if (miniProgress != null) miniProgress.setMax(Math.max(1, duration));
        setTextIfChanged(qualityView, playerFileQuality());
        if (hiResBadge != null) {
            boolean high = isHiResQuality(fileQuality);
            hiResBadge.setVisibility(hasKnownTrackQuality() ? View.VISIBLE : View.GONE);
            hiResBadge.setText(high ? "HR" : "SR");
            hiResBadge.setTextColor(high ? palette.background : palette.text);
            hiResBadge.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    high ? Palette.HI_RES : palette.panel));
        }
        if (repeatButton != null) repeatButton.setSymbol(repeatMode);
        PlaybackDeck.styleModeButton(repeatButton, playerPalette, repeatMode != PlayerService.MODE_NORMAL);
        PlaybackDeck.styleModeButton(shuffleButton, playerPalette, shuffleEnabled);
        if (shuffleButton != null) shuffleButton.setContentDescription(
                shuffleEnabled ? UiText.get(R.string.hifi_shuffle_on_dbfc1e) : UiText.get(R.string.hifi_shuffle_off_baf3cc));
        if (playButton != null) playButton.setSymbol(playing ? TransportButton.PAUSE : TransportButton.PLAY);
        if (miniPlayButton != null) miniPlayButton.setSymbol(playing ? TransportButton.PAUSE : TransportButton.PLAY);
        setTransportEnabled(miniPlayButton, true);
        setTransportEnabled(miniNextButton, true);
        setTransportEnabled(miniPreviousButton, !trackUri.isEmpty());
        if (miniPreviousButton != null && !UiText.get(R.string.hifi_previous_track_3fbf9e).equals(miniPreviousButton.getContentDescription())) {
            miniPreviousButton.setContentDescription(UiText.get(R.string.hifi_previous_track_3fbf9e));
        }
        if (progressView != null && !scrubbing) progressView.setMax(Math.max(1, duration));
        updateLocalProgress();
        if (!scrubbing && !remainingTime) updateDuration(position);
        setTextIfChanged(queuePositionView, queueIndex >= 0 && queueIndex < queueSize
                ? (queueIndex + 1) + UiText.get(R.string.hifi_of_e029cc) + queueSize : "");
    }

    private void updateLocalProgress() {
        if (miniProgress != null) miniProgress.setProgress(position);
        if (scrubbing) return;
        if (progressView != null) progressView.setProgress(position);
        if (timeView != null) setTextIfChanged(timeView, formatTime(position));
        if (remainingTime) updateDuration(position);
    }

    private String localTrackTitle() {
        LibraryStore.Song indexed = libraryIndex.trackByUri.get(trackUri);
        if (indexed != null && (UiText.get(R.string.hifi_audio_file_e5f035).equals(trackTitle) || UiText.get(R.string.hifi_last_track_a8fac9).equals(trackTitle))) {
            return indexed.title;
        }
        return trackTitle;
    }

    private String localTrackArtist() {
        LibraryStore.Song indexed = libraryIndex.trackByUri.get(trackUri);
        if (trackArtist.isEmpty() && indexed != null) return indexed.artist;
        return trackArtist;
    }

    private String playerFileQuality() {
        return trackBitrate > 0 ? fileQuality + " · " + (trackBitrate / 1000) + UiText.get(R.string.hifi_kbps_a662c5) : fileQuality;
    }

    private void updateDuration(int elapsed) {
        if (durationView == null) return;
        String time = formatTime(remainingTime ? duration - elapsed : duration);
        setTextIfChanged(durationView, remainingTime ? "−" + time : time);
        String description = (remainingTime ? UiText.get(R.string.hifi_remaining_d92330) : UiText.get(R.string.hifi_duration_7c1cce)) + time;
        if (!description.contentEquals(durationView.getContentDescription() == null
                ? "" : durationView.getContentDescription())) durationView.setContentDescription(description);
    }

    private String formatTime(int millis) {
        int seconds = Math.max(0, millis / 1000);
        int remainder = seconds % 60;
        return seconds / 60 + (remainder < 10 ? ":0" : ":") + remainder;
    }

    private void updateLocalArtwork() {
        Bitmap bitmap = playerBinder == null ? null : playerBinder.artworkFor(trackUri);
        if (bitmap == artBitmap) return;
        artBitmap = bitmap;
        if (artworkView != null && externalSource == null) {
            artworkView.setArtwork(bitmap);
            if (page == HOME) applyArtworkColors(bitmap);
        }
        if (miniArtwork != null && !hasExternalMiniPlayer()) AlbumArtwork.show(miniArtwork, bitmap);
    }

    private void toggle() {
        if (externalSource != null || (miniPlayButton != null && hasExternalMiniPlayer())) {
            if (externalSession != null) externalSession.toggle();
            return;
        }
        if (trackUri.isEmpty()) { openLibrary(LIBRARY_FOLDERS); return; }
        sendPlayer(PlayerService.TOGGLE);
    }

    private void sendPlayer(String action) {
        startService(new Intent(this, PlayerService.class).setAction(action));
    }

    private void pickFolder() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(picker, PICK_FOLDER);
    }

    private boolean hasFolderAccess() {
        if (treeUri == null) return false;
        for (android.content.UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (treeUri.equals(permission.getUri()) && permission.isReadPermission()) return true;
        }
        return false;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FOLDER) {
            openScanAfterAccess = false;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            treeUri = data.getData();
            try { getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (Exception e) { message(UiText.get(R.string.hifi_folder_access_was_not_saved_deade4)); }
            prefs.edit().putString("tree", treeUri.toString()).apply();
            currentFolder = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            folderStack.clear();
            subfolderName = "";
            filesShown = 100;
            openLibrary(LIBRARY_FOLDERS);
            if (hasFolderAccess()) openLibraryScanDialog(false);
        }
    }

    private void loadEntries() {
        entries.clear();
        if (treeUri == null || currentFolder == null) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,
                DocumentsContract.getDocumentId(currentFolder));
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE};
        try (Cursor cursor = getContentResolver().query(children, columns, null, null, null)) {
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (name == null || name.startsWith(".") || "__MACOSX".equalsIgnoreCase(name)) continue;
                boolean folder = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                if (!folder && !isAudio(name, mime)) continue;
                entries.add(new FileEntry(name, mime, folder,
                        DocumentsContract.buildDocumentUriUsingTree(treeUri, id)));
            }
            entries.sort((a, b) -> {
                if (a.folder != b.folder) return a.folder ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            });
        } catch (Exception e) { message(UiText.get(R.string.hifi_could_not_read_folder_cfc33e)); }
    }

    private boolean isAudio(String name, String mime) {
        if (mime != null && mime.startsWith("audio/")) return true;
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".flac") || lower.endsWith(".wav") || lower.endsWith(".mp3") ||
                lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".ogg") ||
                lower.endsWith(".aiff") || lower.endsWith(".ape") || lower.endsWith(".dsf") || lower.endsWith(".dff");
    }

    private void playFromFolder(FileEntry chosen) {
        ArrayList<String> queue = new ArrayList<>();
        int selected = 0;
        for (FileEntry entry : entries) {
            if (entry.folder) continue;
            if (chosen != null && entry.uri.equals(chosen.uri)) selected = queue.size();
            queue.add(entry.uri.toString());
        }
        playQueue(queue, selected, 0);
    }

    private void toggleWifi(boolean enable) {
        helperExecutor.execute(() -> {
            boolean success = WifiBridge.setEnabled(this, enable);
            uiHandler.post(() -> {
                if (isFinishing()) return;
                if (success) awaitWifiState(enable, 20);
                else message(UiText.get(R.string.hifi_could_not_switch_wi_fi_4e2cc5));
            });
        });
    }

    private void awaitWifiState(boolean enabled, int attemptsLeft) {
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wifi != null && wifi.isWifiEnabled() == enabled) {
            if (page == WIFI && enabled) loadWifiNetworks(true);
            else if (page == QUICK || page == WIFI) render();
        } else if (attemptsLeft > 0) {
            uiHandler.postDelayed(() -> awaitWifiState(enabled, attemptsLeft - 1), 250);
        } else {
            message(UiText.get(R.string.hifi_wi_fi_did_not_reach_the_requested_state_219592));
            if (page == QUICK || page == WIFI) render();
        }
    }

    private void message(String value) { android.widget.Toast.makeText(this, value, android.widget.Toast.LENGTH_SHORT).show(); }


}
