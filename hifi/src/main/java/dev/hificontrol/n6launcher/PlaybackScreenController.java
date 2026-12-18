package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.app.Dialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.IBinder;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/** Per-Activity playback view binding, transport and queue UI; PlayerService remains the authority. */
final class PlaybackScreenController {
    private final MainActivity host;
    PlaybackScreenController(MainActivity host) {
        this.host = host;
        externalProgress = new Runnable() {
            @Override public void run() {
                if (!shouldRefreshExternalProgress()) return;
                updateExternalProgress();
                host.uiHandler.postDelayed(this, 500);
            }
        };
        heldSeek = new Runnable() {
            @Override public void run() {
                if (heldSeekDirection == 0 || !host.activityVisible) return;
                if (heldSeekSession != null) {
                    if (heldSeekSession != externalSession) {
                        stopHeldSeek();
                        return;
                    }
                    heldSeekSession.seek(Math.max(0, heldSeekSession.position() + heldSeekDirection * 5000));
                } else {
                    Intent command = new Intent(host, PlayerService.class).setAction(PlayerService.SEEK_BY);
                    command.putExtra(PlayerService.POSITION, heldSeekDirection * 5000);
                    host.startService(command);
                }
                host.uiHandler.postDelayed(this, 250);
            }
        };
        playerConnection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) {
                playerBinder = (PlayerService.LocalBinder) service;
                playerBinder.requestState();
                if (host.navigation.page() == QUEUE) host.render();
            }
            @Override public void onServiceDisconnected(ComponentName name) { playerBinder = null; }
        };
        playerReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                long version = intent.getLongExtra("state_version", -1);
                if (PlayerService.PROGRESS.equals(intent.getAction())) {
                    if (playbackStateVersion != version || version < 0) return;
                    position = intent.getIntExtra("position", position);
                    if (externalSource == null && (miniTitle == null || !host.shellScreen.hasExternalMiniPlayer())) {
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
                    if (host.settingsScreen.compactVolumeSlider != null && !host.settingsScreen.compactVolumeSlider.isPressed()
                            && selectedOutputRemote) {
                        host.settingsScreen.compactVolumeSlider.setProgress(reportedVolume);
                        host.settingsScreen.compactVolumeLabel.setText(UiText.get(R.string.hifi_output_volume_0d7b5b) + reportedVolume + " / 100");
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
                if (!trackUri.equals(previousTrackUri)) host.shellScreen.followedTrackUri = "";
                if (localStarting && (playing || !trackError.isEmpty())) {
                    localStarting = false;
                    host.uiHandler.removeCallbacks(finishLocalStart);
                }
                updateLocalArtwork();
                host.shellScreen.followTrackAlbum();
                selectPlaybackSource();
                if (host.navigation.page() == QUEUE) updateQueue();
            }
        };
    }

    FrameLayout miniPlayerArea;

    View miniDock;

    View playerQueueButton;

    View queueEditButton;

    TextView playerSourceTitle;

    boolean editingQueue;

    private int trackBitrate;

    TextView titleView, artistView, albumView, miniTitle, timeView, durationView, qualityView, hiResBadge;

    TransportButton playButton, miniPreviousButton, miniPlayButton, miniNextButton;

    ExternalMediaSessions externalMedia;

    ExternalMediaSessions.Session externalSession;

    boolean localPlayerScreen;

    TextView externalSource;

    private Uri externalArtworkUri;

    private Bitmap externalArtwork;

    TransportButton externalPrevious, externalNext;

    final Runnable externalProgress;

    private boolean localStarting;

    final Runnable finishLocalStart = () -> {
        localStarting = false;
        selectPlaybackSource();
    };

    PlayerSideButton repeatButton, shuffleButton;

    SeekBar progressView;

    RecordArtwork artworkView;

    private Bitmap artBitmap;

    ImageView miniArtwork;

    boolean miniShowsExternalArtwork;

    TextView miniArtist;

    android.widget.ProgressBar miniProgress;

    boolean audioOpenedFromPlayer;

    String trackTitle = UiText.get(R.string.hifi_nothing_playing_449c4b), trackArtist = "", trackAlbum = "";

    String trackUri = "", trackError = "";

    private String fileQuality = UiText.get(R.string.hifi_no_file_selected_698489);

    private boolean playing;

    String selectedOutputName = UiText.get(R.string.hifi_this_player_3fde8d);

    int remoteOutputVolume = -1;

    boolean selectedOutputRemote;

    TextView queuePositionView;

    private int position, duration, queueSize, queueIndex = -1;

    int repeatMode, heldSeekDirection;

    private ExternalMediaSessions.Session heldSeekSession;

    boolean shuffleEnabled, remainingTime;

    private final Runnable heldSeek;

    boolean scrubbing;

    QueueListContent queueList;

    QueueHeaderContent queueHeader;

    int queueScrollPosition = -1, queueScrollOffset;

    private long queueRevision;

    PlayerService.LocalBinder playerBinder;

    boolean bindingStarted;

    final ServiceConnection playerConnection;

    long playbackStateVersion = -1;

    final BroadcastReceiver playerReceiver;

    private void openPlayer(boolean local) {
        localPlayerScreen = local;
        if (host.navigation.page() != HOME && host.navigation.page() != QUEUE) {
            if (host.libraryScreen.librarySearchOpen) host.libraryScreen.hideLibraryKeyboard();
            host.navigation.rememberPlayerReturn(host.scrollView == null ? 0 : host.scrollView.getScrollY());
        }
        host.openPage(HOME);
    }

    void closePlayer() {
        NavigationState.ReturnPoint destination = host.navigation.playerReturn();
        host.openPage(destination.page());
        ScrollView restored = host.scrollView;
        if (restored != null) restored.post(() -> restored.scrollTo(0, destination.scroll()));
    }

    void playSongs(List<LibraryStore.Song> selectedSongs, int index, int sourceMode) {
        ArrayList<String> queue = new ArrayList<>();
        for (LibraryStore.Song song : selectedSongs) queue.add(song.uri.toString());
        playQueue(queue, index, sourceMode);
    }

    void playQueue(ArrayList<String> queue, int index, int sourceMode) {
        if (queue.isEmpty() || index < 0 || index >= queue.size()) return;
        if (playerBinder == null) {
            host.message(UiText.get(R.string.hifi_please_wait_the_player_is_starting_c66e4e));
            return;
        }
        // All queue writes go through the service, including replacing an existing queue.
        host.startService(new Intent(host, PlayerService.class));
        int originPage = host.navigation.page();
        playerBinder.replaceQueue(queue, index).thenAccept(saved -> {
            if (host.isFinishing() || host.isDestroyed()) return;
            if (!saved) {
                showQueueEditResult(false, null);
                return;
            }
            host.shellScreen.followedTrackUri = "";
            localStarting = true;
            host.uiHandler.removeCallbacks(finishLocalStart);
            host.uiHandler.postDelayed(finishLocalStart, 4000);
            selectPlaybackSource();
            host.shellScreen.collectionMode = sourceMode;
            host.prefs.edit().putInt("collection_mode", sourceMode).apply();
            if (host.navigation.page() == originPage && host.navigation.page() != LIBRARY) openPlayer(true);
        });
    }

    void showOutputPicker() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_output_75cd24));
        DlnaDiscovery.Renderer connected = playerBinder == null ? null : playerBinder.currentOutput();
        host.menuUi.menuOption(body, UiText.get(R.string.hifi_this_player_3fde8d), -1, connected == null, () -> {
            dialog.dismiss();
            if (playerBinder != null) playerBinder.selectOutput(null);
        });
        if (connected != null) {
            host.menuUi.menuOption(body, connected.name, -1, true, dialog::dismiss);
            host.menuUi.menuOption(body, UiText.get(R.string.hifi_output_volume_0d7b5b) + connected.name, LibraryIconView.VOLUME,
                    false, () -> { dialog.dismiss(); host.settingsScreen.showCompactVolume(); });
            final View[] refresh = new View[1];
            refresh[0] = host.menuUi.menuOption(body, UiText.get(R.string.hifi_refresh_list_163a01), LibraryIconView.SEARCH,
                    false, () -> {
                        body.removeView(refresh[0]);
                        searchOutputsInMenu(dialog, body, connected.udn);
                    });
            host.menuUi.showMenuSheet(dialog, body);
        } else {
            host.menuUi.showMenuSheet(dialog, body);
            searchOutputsInMenu(dialog, body, "");
        }
    }

    private void searchOutputsInMenu(Dialog dialog, LinearLayout body, String shownUdn) {
        LinearLayout searching = host.row();
        searching.setGravity(Gravity.CENTER_VERTICAL);
        searching.setPadding(host.dp(14), host.dp(7), host.dp(10), host.dp(7));
        searching.setMinimumHeight(host.dp(49));
        android.widget.ProgressBar spinner = new android.widget.ProgressBar(host, null,
                android.R.attr.progressBarStyleSmall);
        searching.addView(spinner, new LinearLayout.LayoutParams(host.dp(22), host.dp(22)));
        TextView searchLabel = host.text(UiText.get(R.string.hifi_searching_for_devices_0e6462), 15, host.palette.muted, false);
        LinearLayout.LayoutParams labelSize = new LinearLayout.LayoutParams(-2, -2);
        labelSize.leftMargin = host.dp(12);
        searching.addView(searchLabel, labelSize);
        body.addView(searching, new LinearLayout.LayoutParams(-1, -2));
        if (playerBinder == null) {
            spinner.setVisibility(View.GONE);
            searchLabel.setText(UiText.get(R.string.hifi_the_player_is_still_starting_911557));
            return;
        }
        playerBinder.discoverOutputs(found -> {
            if (host.isFinishing() || !dialog.isShowing()) return;
            body.removeView(searching);
            int added = 0;
            for (DlnaDiscovery.Renderer renderer : found) {
                if (renderer.udn.equals(shownUdn)) continue;
                added++;
                host.menuUi.menuOption(body, renderer.name, -1, false, () -> {
                    dialog.dismiss();
                    if (playerBinder != null) playerBinder.selectOutput(renderer);
                });
            }
            if (added == 0) host.menuUi.menuOption(body,
                    shownUdn.isEmpty() ? UiText.get(R.string.hifi_no_devices_found_84854d) : UiText.get(R.string.hifi_no_other_devices_d1ae00),
                    -1, false, null);
        }, failure -> {
            if (host.isFinishing() || !dialog.isShowing()) return;
            spinner.setVisibility(View.GONE);
            searchLabel.setText(UiText.get(R.string.hifi_search_failed_4d688f) + failure);
        });
    }

    private void showPlayerHeader(boolean external) {
        PlayerHeaderContent header = new PlayerHeaderContent(host, host.palette,
                external && externalSession != null ? externalSession.appLabel : selectedOutputName,
                this::closePlayer, external ? this::showExternalQueue : this::openQueue);
        host.content.addView(header, new LinearLayout.LayoutParams(-1, host.dp(MainActivity.HEADER_ROW_HEIGHT_DP)));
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
        host.menuUi.showMenuChoices(UiText.get(R.string.hifi_queue_dc2332) + session.appLabel, titles, -1, selectable ? i -> {
            if (session == externalSession) session.skipTo(queue.get(i).getQueueId());
        } : null);
    }

    void openPlayerAudioSettings() {
        audioOpenedFromPlayer = true;
        host.navigation.show(AUDIO);
        host.render();
    }

    void showHome() {
        host.applyArtworkColors(artBitmap);
        showPlayerHeader(false);
        NowPlayingContent.State state = new NowPlayingContent.State(artBitmap,
                localTrackTitle(), localTrackArtist(), trackAlbum, playerFileQuality(),
                formatTime(position), formatTime(duration), trackError,
                isHiResQuality(fileQuality), hasKnownTrackQuality(), playing, repeatMode);
        NowPlayingContent screen = new NowPlayingContent(host, host.palette, host.playerPalette, state,
                new NowPlayingContent.Callbacks() {
                    @Override public void onLyrics() { showLyrics(); }
                    @Override public void onFavorite() { host.savedScreen.toggleFavorite(); }
                    @Override public void onOutput() { showOutputPicker(); }
                    @Override public void onMore() {
                        if (!trackUri.isEmpty()) host.savedScreen.showTrackMenu(trackUri, trackTitle, -1, 0, 0);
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
                        Intent command = new Intent(host, PlayerService.class)
                                .setAction(PlayerService.SEEK);
                        command.putExtra(PlayerService.POSITION, value);
                        host.startService(command);
                    }
                    @Override public void onRemainingTime() {
                        remainingTime = !remainingTime;
                        host.prefs.edit().putBoolean("remaining_time", remainingTime).apply();
                        updateDuration(position);
                    }
                    @Override public void onRepeat() { cycleRepeat(); }
                    @Override public void onPrevious() { sendPlayer(PlayerService.PREVIOUS); }
                    @Override public void onPlayPause() { toggle(); }
                    @Override public void onNext() { sendPlayer(PlayerService.NEXT); }
                    @Override public void onShuffle() { toggleShuffle(); }
                });
        host.content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        artworkView = screen.artwork;
        host.savedScreen.favoriteButton = screen.favorite;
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
            if (artworkView != screen.artwork || host.scrollView == null) return;
            int surroundingHeight = host.content.getHeight() - screen.getHeight();
            screen.fitToHeight(host.scrollView.getHeight() - surroundingHeight);
        });
    }

    void showExternalPlayer() {
        host.applyArtworkColors(externalArtwork);
        showPlayerHeader(true);
        ExternalPlayerContent screen = new ExternalPlayerContent(host, host.palette, host.playerPalette,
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
        host.content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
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
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(externalSession == null ? UiText.get(R.string.hifi_source_56e469) : externalSession.appLabel);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_open_source_app_37920a), () -> { dialog.dismiss(); openExternalApp(); });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_cayin_audio_path_597450), LibraryIconView.SETTINGS, () -> { dialog.dismiss(); openPlayerAudioSettings(); });

        host.menuUi.showMenuSheet(dialog, body);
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
        String packageName = externalSession == null ? host.shellScreen.preferredMiniPlayer : externalSession.controller.getPackageName();
        Intent launch = host.getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch == null) {
            host.message(UiText.get(R.string.hifi_could_not_open_player_e42fac));
            return;
        }
        try { host.startActivity(launch); }
        catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            host.message(UiText.get(R.string.hifi_could_not_open_player_e42fac));
        }
    }

    private void showLyrics() {
        if (trackUri.isEmpty()) return;
        Uri uri = Uri.parse(trackUri);
        Uri tree = host.libraryScreen.treeUri;
        String folder = host.libraryScreen.trackFolderId(uri);
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_lyrics_94172b));
        host.addText(body, trackTitle, 14, host.palette.accent, true, 0, 8);
        TextView lyrics = host.addText(body, UiText.get(R.string.hifi_reading_lyrics_ce5057), 15, host.palette.text, false, 4, 8);
        lyrics.setLineSpacing(host.dp(5), 1);
        lyrics.setTextIsSelectable(true);

        host.menuUi.showMenuSheet(dialog, body);
        host.libraryCoordinator.execute(() -> {
            String found = TrackLyrics.read(host, uri, tree, folder);
            host.libraryCoordinator.deliver(() -> {
                if (dialog.isShowing()) lyrics.setText(found.isEmpty()
                        ? UiText.get(R.string.hifi_this_track_has_no_embedded_lyrics_or_adjacent_lrc_file_b426e6) : found);
            });
        });
    }

    private void showCurrentAlbum() {
        LibraryStore.Song current = host.libraryScreen.libraryIndex.trackByUri.get(trackUri);
        if (current == null) {
            host.message(host.libraryScreen.libraryLoaded ? UiText.get(R.string.hifi_track_not_found_in_library_d29bbe) : UiText.get(R.string.hifi_library_is_still_loading_61de83));
            return;
        }
        String artist = current.artist;
        ArrayList<LibraryStore.Song> artistSongs = host.libraryScreen.libraryIndex.artists.get(artist);
        if (artistSongs == null || artistSongs.isEmpty()) return;

        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(artist);
        host.addText(body, UiText.get(R.string.hifi_artist_albums_77cad9), 14, host.palette.accent, true, 8, 8);
        HorizontalScrollView albumScroll = new HorizontalScrollView(host);
        albumScroll.setHorizontalScrollBarEnabled(false);
        body.addView(albumScroll);
        LinearLayout albumStrip = host.row();
        albumScroll.addView(albumStrip);
        TextView tracksHeading = host.addText(body, "", 15, host.palette.accent, true, 16, 8);
        LinearLayout tracks = new LinearLayout(host);
        tracks.setOrientation(LinearLayout.VERTICAL);
        body.addView(tracks);

        LinkedHashMap<String, LibraryStore.Song> albums = new LinkedHashMap<>();
        for (LibraryStore.Song song : artistSongs)
            albums.putIfAbsent(LibraryIndex.albumKey(song), song);
        ArrayList<String> keys = new ArrayList<>(albums.keySet());
        keys.sort(String.CASE_INSENSITIVE_ORDER);
        for (String key : keys) {
            LibraryStore.Song representative = albums.get(key);
            LinearLayout tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(host.dp(3), host.dp(3), host.dp(3), host.dp(3));
            LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(host.dp(108), -2);
            tileLp.rightMargin = host.dp(6);
            albumStrip.addView(tile, tileLp);
            tile.addView(host.libraryScreen.albumCover(key, representative),
                    new LinearLayout.LayoutParams(host.dp(96), host.dp(96)));
            TextView name = host.addText(tile, representative.album, 11, host.palette.text, true, 5, 0);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.setOnClickListener(v -> showAlbumTracks(dialog, key, tracksHeading, tracks));
        }

        showAlbumTracks(dialog, LibraryIndex.albumKey(current), tracksHeading, tracks);
        ScrollView details = host.menuUi.showMenuSheet(dialog, body);
        host.artworkViewport = details;
        details.setOnScrollChangeListener((view, x, y, oldX, oldY) -> host.scheduleVisibleArtwork());
        albumScroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> host.scheduleVisibleArtwork());
        dialog.setOnDismissListener(v -> {
            host.deferredArtwork.clear();
            host.artworkViewport = host.scrollView;
        });
        details.post(() -> {
            details.requestFocus();
            details.scrollTo(0, 0);
            host.scheduleVisibleArtwork();
        });
    }

    private void showAlbumTracks(Dialog dialog, String albumKey, TextView heading, LinearLayout parent) {
        ArrayList<LibraryStore.Song> albumSongs = host.libraryScreen.libraryIndex.albums.get(albumKey);
        if (albumSongs == null) return;
        String albumName = albumKey.split("\u001f", 2)[0];
        heading.setText(UiText.get(R.string.hifi_tracks_fa2c44) + albumName);
        parent.removeAllViews();
        for (int i = 0; i < albumSongs.size(); i++) {
            int selected = i;
            LibraryStore.Song song = albumSongs.get(i);
            LinearLayout item = host.row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(host.dp(8), host.dp(7), host.dp(8), host.dp(7));
            item.setBackground(host.rounded(song.uri.toString().equals(trackUri) ? host.palette.art : host.palette.background, 6));
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, host.dp(44));
            itemLp.bottomMargin = host.dp(3);
            parent.addView(item, itemLp);
            TextView number = host.text(String.valueOf(i + 1), 11, host.palette.muted, false);
            number.setGravity(Gravity.CENTER);
            item.addView(number, new LinearLayout.LayoutParams(host.dp(30), -1));
            TextView title = host.text(song.title, 12,
                    song.uri.toString().equals(trackUri) ? host.palette.accent : host.palette.text, false);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            host.savedScreen.addTrackMenu(item, song.uri.toString(), song.title, -1, 0, 0);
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
        Intent command = new Intent(host, PlayerService.class).setAction(PlayerService.SET_MODE);
        command.putExtra(PlayerService.MODE, (repeatMode + 1) % 3);
        host.startService(command);
    }

    private void toggleShuffle() {
        Intent command = new Intent(host, PlayerService.class).setAction(PlayerService.SET_MODE);
        command.putExtra(PlayerService.SHUFFLE, !shuffleEnabled);
        host.startService(command);
    }

    private void installHoldSeek(View button, int direction) {
        button.setOnLongClickListener(v -> {
            boolean external = button == externalPrevious || button == externalNext
                    || (button == miniPreviousButton && host.shellScreen.hasExternalMiniPlayer());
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

    void stopHeldSeek() {
        heldSeekDirection = 0;
        heldSeekSession = null;
        host.uiHandler.removeCallbacks(heldSeek);
    }

    void toggleQueueEditing() {
        if (queueList == null || queueHeader == null) return;
        editingQueue = !editingQueue;
        if (queueEditButton != null) {
            queueEditButton.setSelected(editingQueue);
            queueEditButton.setContentDescription(editingQueue ? UiText.get(R.string.hifi_finish_editing_fcd769) : UiText.get(R.string.hifi_edit_queue_9e0b19));
            queueEditButton.setBackground(editingQueue ? PlaybackDeck.selectedKey(host.palette, host.dp(10))
                    : PlaybackDeck.flatKey(host.palette, host.dp(10)));
        }
        queueList.setEditing(editingQueue);
    }

    private void openQueue() {
        editingQueue = false;
        queueScrollPosition = -1;
        queueScrollOffset = 0;
        host.navigation.show(QUEUE);
        host.render();
    }

    void showQueue() {
        host.content = new LinearLayout(host);
        host.content.setOrientation(LinearLayout.VERTICAL);
        host.content.setPadding(host.dp(20), 0, host.dp(20), host.dp(12));
        host.root.addView(host.content);
        host.backHeader(UiText.get(R.string.hifi_queue_cb297d));
        LinearLayout queueToolbar = (LinearLayout) host.root.getChildAt(0);
        queueToolbar.removeViewAt(queueToolbar.getChildCount() - 1);
        queueEditButton = host.addHeaderIcon(queueToolbar, LibraryIconView.EDIT,
                editingQueue ? UiText.get(R.string.hifi_finish_editing_fcd769) : UiText.get(R.string.hifi_edit_queue_9e0b19), this::toggleQueueEditing);
        queueEditButton.setSelected(editingQueue);
        if (editingQueue) queueEditButton.setBackground(PlaybackDeck.selectedKey(host.palette, host.dp(10)));
        if (playerBinder == null) {
            host.addText(host.content, UiText.get(R.string.hifi_loading_list_f77d38), 13, host.palette.muted, false, 4, 0);
            return;
        }
        ArrayList<String> items = playerBinder.queueSnapshot();
        long revision = playerBinder.queueRevision();
        if (items.isEmpty()) {
            host.addText(host.content, UiText.get(R.string.hifi_the_list_is_empty_choose_music_from_the_library_56a3e7), 13, host.palette.muted, false, 4, 12);
            host.action(host.content, UiText.get(R.string.hifi_open_library_7b792d), () -> { host.navigation.show(LIBRARY); host.libraryScreen.libraryMode = -1; host.render(); }, false, -1, 0);
            return;
        }
        queueHeader = new QueueHeaderContent(host, host.palette, () -> {
            if (queueList != null) queueList.scrollToCurrent();
        });
        host.content.addView(queueHeader, new LinearLayout.LayoutParams(-1, -2));
        QueueListContent list = new QueueListContent(host, host.palette, items, host.libraryScreen.libraryIndex,
                revision, queueIndex, editingQueue, queueScrollPosition, queueScrollOffset,
                new QueueListContent.Actions() {
                    @Override public TextView newQualityBadge() { return host.libraryScreen.trackQualityBadge(null); }
                    @Override public void bindQuality(TextView badge, LibraryStore.Song song) {
                        host.libraryScreen.bindTrackQualityBadge(badge, song);
                    }
                    @Override public void bindCover(ImageView image, LibraryStore.Song song) {
                        bindQueueCover(image, song);
                    }
                    @Override public void openMenu(String uri, String title, int index,
                                                   int size, long revision) {
                        host.savedScreen.showTrackMenu(uri, title, index, size, revision);
                    }
                    @Override public void move(int from, int to, long revision) {
                        if (queueRevisionMatches(revision)) moveQueueTrack(from, to, revision);
                        else host.render();
                    }
                    @Override public void play(int index, long revision) {
                        playQueueIndex(index, revision);
                    }
                    @Override public void artworkChanged() { host.scheduleVisibleArtwork(); }
                });
        queueList = list;
        host.artworkViewport = list;
        host.root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.restorePosition();
        updateQueueHeader();
    }

    private void updateQueue() {
        if (playerBinder == null || playerBinder.queueRevision() != queueRevision) return;
        if (queueList == null || queueSize == 0) {
            if (queueList != null || queueSize > 0) host.render();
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
                host.deferredArtwork.removeIf(request -> request.image == cover);
                cover.setTag(R.id.hifi_artwork_key, null);
                AlbumArtwork.show(cover, null);
            }
            return;
        }
        String albumKey = LibraryIndex.albumKey(song);
        ArrayList<LibraryStore.Song> albumSongs = host.libraryScreen.libraryIndex.albums.get(albumKey);
        LibraryStore.Song artSong = albumSongs == null || albumSongs.isEmpty() ? song : albumSongs.get(0);
        String key = host.artworkKey(albumKey, artSong);
        if (!key.equals(cover.getTag(R.id.hifi_artwork_key))) {
            // Recycled rows must not display an old cover while the new request is pending.
            host.deferredArtwork.removeIf(request -> request.image == cover);
            AlbumArtwork.show(cover, null);
            host.requestAlbumArtwork(key, artSong, host.libraryScreen.libraryIndex.albumArtUris.get(albumKey),
                    cover, LibraryScreenController.CoverLoad.FULL);
            return;
        }
        Bitmap cached = host.artworkLoader.full(key);
        if (cached != null) {
            host.displayCover(cover, cached);
            return;
        }
        if (host.artworkLoader.missing(key) || queueCoverRequestPending(key, cover)) return;
        host.requestAlbumArtwork(key, artSong, host.libraryScreen.libraryIndex.albumArtUris.get(albumKey),
                cover, LibraryScreenController.CoverLoad.FULL);
    }

    private boolean queueCoverRequestPending(String key, ImageView cover) {
        for (MainActivity.ArtworkRequest request : host.deferredArtwork) {
            if (request.image == cover && key.equals(request.key)) return true;
        }
        return host.artworkLoader.pending(key, cover);
    }

    void enqueueTrack(String uri, boolean next) {
        if (playerBinder == null) {
            host.message(UiText.get(R.string.hifi_please_wait_the_player_is_starting_c66e4e));
            return;
        }
        host.startService(new Intent(host, PlayerService.class));
        playerBinder.enqueue(uri, next).thenAccept(saved ->
                showQueueEditResult(saved, next ? UiText.get(R.string.hifi_added_to_play_next_4f5d66) : UiText.get(R.string.hifi_added_to_end_of_queue_faead3)));
    }

    void showQueueEditResult(boolean saved, String confirmation) {
        if (host.isFinishing() || host.isDestroyed()) return;
        if (!saved) host.message(UiText.get(R.string.hifi_could_not_save_queue_01b0f4));
        else if (confirmation != null) host.message(confirmation);
    }

    boolean queueRevisionMatches(long revision) {
        if (playerBinder != null && playerBinder.queueRevision() == revision) return true;
        host.message(UiText.get(R.string.hifi_queue_changed_open_the_track_menu_again_49b647));
        return false;
    }

    void moveQueueTrack(int from, int to, long revision) {
        if (queueRevisionMatches(revision)) {
            playerBinder.move(from, to, revision).thenAccept(saved -> showQueueEditResult(saved, null));
        }
    }

    void chooseQueuePosition(int index, int size, long revision) {
        EditText position = new EditText(host);
        position.setInputType(InputType.TYPE_CLASS_NUMBER);
        position.setSingleLine(true);
        position.setHint(UiText.get(R.string.hifi_from_1_to_32cf10) + size);
        position.setText(Integer.toString(index + 1));
        position.selectAll();
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_queue_position_672c7b));
        host.menuUi.addMenuInput(body, position);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_move_af45ec), () -> {
            try {
                int target = Integer.parseInt(position.getText().toString());
                if (target < 1 || target > size) throw new NumberFormatException();
                moveQueueTrack(index, target - 1, revision);
                dialog.dismiss();
            } catch (NumberFormatException e) {
                position.setError(UiText.get(R.string.hifi_enter_a_number_from_1_to_ac86ee) + size);
            }
        });
        host.menuUi.showMenuSheet(dialog, body);
    }

    private void playQueueIndex(int index, long revision) {
        if (playerBinder == null || !playerBinder.playQueueIndex(index, revision)) {
            host.message(UiText.get(R.string.hifi_queue_changed_open_the_track_list_again_76d14a));
            return;
        }
        host.startService(new Intent(host, PlayerService.class));
        host.navigation.show(HOME);
        host.render();
    }

    int miniPlayerSpace() {
        if (host.libraryScreen.libraryIndex.songs.isEmpty()) return host.navigation.page() == COLLECTION ? 64 : 0;
        return host.navigation.page() == COLLECTION ? 112 : 67;
    }

    void styleMiniDock() {
        int accent = host.palette.accent;
        int shade = host.palette.panel;
        miniDock.setBackground(host.rounded(shade, 19));
        miniProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
    }

    void showMiniPlayer() {
        boolean collection = host.navigation.page() == COLLECTION;
        boolean library = host.navigation.page() == LIBRARY;
        boolean showDock = !host.libraryScreen.libraryIndex.songs.isEmpty();
        if (!showDock && !collection) return;
        host.scrollView.setClipToPadding(false);
        host.scrollView.setPadding(0, 0, 0, host.dp(miniPlayerSpace()));
        miniPlayerArea = new FrameLayout(host);
        // The floating card has its own surface; the area around it stays transparent.
        int dockAreaHeight = !showDock || library ? miniPlayerSpace() : 151;
        host.shell.addView(miniPlayerArea, new FrameLayout.LayoutParams(-1, host.dp(dockAreaHeight), Gravity.BOTTOM));
        if (collection) host.shellScreen.addAppsShortcut(miniPlayerArea, showDock ? 78 : 12);
        if (!showDock) return;

        LinearLayout container = new MiniPlayerDock(host, () -> openPlayer(false));
        container.setOrientation(LinearLayout.VERTICAL);
        container.setOnClickListener(v -> openPlayer(false));
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        dockParams.setMargins(host.dp(15), 0, host.dp(15), host.dp(9));
        miniPlayerArea.addView(container, dockParams);
        miniDock = container;

        LinearLayout dock = host.row();
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(host.dp(8), 0, host.dp(6), 0);
        container.addView(dock, new LinearLayout.LayoutParams(-1, host.dp(49)));

        LinearLayout track = host.row();
        track.setGravity(Gravity.CENTER_VERTICAL);
        dock.addView(track, new LinearLayout.LayoutParams(0, -1, 1));
        miniArtwork = new ImageView(host);
        miniArtwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArtwork.setBackground(host.rounded(host.palette.art, 6));
        AlbumArtwork.show(miniArtwork, artBitmap);
        miniArtwork.setClipToOutline(true);
        track.addView(miniArtwork, new LinearLayout.LayoutParams(host.dp(38), host.dp(38)));
        LinearLayout labels = new LinearLayout(host);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(host.dp(8), 0, 0, 0);
        track.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        miniTitle = host.addText(labels, localTrackTitle(), 13, host.palette.text, true, 0, 0);
        miniArtist = host.addText(labels, localTrackArtist(), 11, host.palette.muted, false, 2, 0);
        for (TextView label : new TextView[]{miniTitle, miniArtist}) {
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        track.setOnClickListener(v -> openPlayer(false));
        miniPreviousButton = miniTransportButton(dock, TransportButton.PREVIOUS, () -> {
            if (host.shellScreen.hasExternalMiniPlayer()) {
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
            else if (!host.shellScreen.hasExternalMiniPlayer()) sendPlayer(PlayerService.NEXT);
        });
        miniProgress = new android.widget.ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        miniProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x35ffffff));
        miniProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, host.dp(2));
        progressParams.setMargins(host.dp(25), 0, host.dp(25), host.dp(3));
        container.addView(miniProgress, progressParams);
        styleMiniDock();
        host.shell.requestApplyInsets();
    }

    private TransportButton miniTransportButton(LinearLayout parent, int symbol, Runnable onClick) {
        TransportButton button = new TransportButton(host, symbol, Palette.ICON,
                host.dp(symbol == TransportButton.PLAY || symbol == TransportButton.PAUSE ? 16 : 12));
        button.setBackground(PlaybackDeck.flatKey(host.palette, host.dp(20)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(host.dp(42), host.dp(45));
        params.leftMargin = params.rightMargin = host.dp(1);
        parent.addView(button, params);
        button.setFocusable(true);
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    void selectPlaybackSource() {
        ExternalMediaSessions.Session previous = externalSession;
        if (host.shellScreen.hasPinnedExternalPlayer()) {
            if (host.activityVisible) externalSession = externalMedia.selectPinned(host.shellScreen.preferredMiniPlayer);
        } else if (!host.shellScreen.preferredMiniPlayer.isEmpty() || playing || localStarting) {
            externalSession = null;
        } else if (host.activityVisible) {
            externalSession = externalMedia.select(previous, trackUri.isEmpty());
        }
        host.uiHandler.removeCallbacks(externalProgress);
        if (previous != externalSession) {
            externalArtworkUri = null;
            externalArtwork = null;
        }
        boolean externalScreen = host.navigation.page() == HOME && !localPlayerScreen && host.shellScreen.hasExternalMiniPlayer();
        if (host.navigation.page() == HOME && ((externalSource != null) != externalScreen
                || (externalScreen && previous != externalSession))) host.render();
        else {
            updatePlaybackViews();
        }
        scheduleExternalProgress();
        host.shellScreen.refreshExternalPlayerRows(false);
    }

    private void updateExternalViews() {
        ExternalMediaSessions.Session session = externalSession;
        updateExternalArtwork(session);
        String app = session == null ? host.shellScreen.preferredMiniPlayerLabel : session.appLabel;
        String title = session == null ? app : session.title();
        String subtitle = session == null ? UiText.get(R.string.hifi_waiting_for_playback_19f47a) : session.subtitle();
        host.setTextIfChanged(miniTitle, title);
        host.setTextIfChanged(miniArtist, subtitle);
        host.setTextIfChanged(titleView, title);
        host.setTextIfChanged(artistView, subtitle);
        host.setTextIfChanged(albumView, session == null ? "" : session.album());
        host.setTextIfChanged(playerSourceTitle, app);
        if (externalSource != null) setExternalQueueEnabled();
        host.setTextIfChanged(externalSource, UiText.get(R.string.hifi_open_357df1) + app);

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
            host.artworkLoader.external(uri, decoded -> {
                if (externalSession != session || !uri.equals(externalArtworkUri) || host.isDestroyed()) return;
                externalArtwork = decoded;
                applyExternalArtwork();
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
            host.applyArtworkColors(externalArtwork);
        }
    }

    private boolean shouldRefreshExternalProgress() {
        return host.activityVisible && (miniProgress != null || externalSource != null)
                && externalSession != null && externalSession.isPlaying();
    }

    void scheduleExternalProgress() {
        if (shouldRefreshExternalProgress() && !host.uiHandler.hasCallbacks(externalProgress))
            host.uiHandler.postDelayed(externalProgress, 500);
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
            host.setTextIfChanged(timeView, formatTime(elapsed));
            host.setTextIfChanged(durationView, end > 0 ? formatTime(end) : "—");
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

    void updatePlaybackViews() {
        if (externalSource != null || (miniTitle != null && host.shellScreen.hasExternalMiniPlayer())) {
            updateExternalViews();
            return;
        }
        host.savedScreen.updateFavoriteButton();
        String title = localTrackTitle();
        String artist = localTrackArtist();
        host.setTextIfChanged(titleView, title);
        host.setTextIfChanged(artistView, artist);
        host.setTextIfChanged(albumView, trackAlbum);
        host.setTextIfChanged(miniTitle, title);
        host.setTextIfChanged(miniArtist, artist);
        if (miniArtwork != null && miniShowsExternalArtwork) {
            AlbumArtwork.show(miniArtwork, artBitmap);
            miniShowsExternalArtwork = false;
        }
        if (miniProgress != null) miniProgress.setMax(Math.max(1, duration));
        host.setTextIfChanged(qualityView, playerFileQuality());
        if (hiResBadge != null) {
            boolean high = isHiResQuality(fileQuality);
            hiResBadge.setVisibility(hasKnownTrackQuality() ? View.VISIBLE : View.GONE);
            hiResBadge.setText(high ? "HR" : "SR");
            hiResBadge.setTextColor(high ? host.palette.background : host.palette.text);
            hiResBadge.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    high ? Palette.HI_RES : host.palette.panel));
        }
        if (repeatButton != null) repeatButton.setSymbol(repeatMode);
        PlaybackDeck.styleModeButton(repeatButton, host.playerPalette, repeatMode != PlayerService.MODE_NORMAL);
        PlaybackDeck.styleModeButton(shuffleButton, host.playerPalette, shuffleEnabled);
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
        host.setTextIfChanged(queuePositionView, queueIndex >= 0 && queueIndex < queueSize
                ? (queueIndex + 1) + UiText.get(R.string.hifi_of_e029cc) + queueSize : "");
    }

    private void updateLocalProgress() {
        if (miniProgress != null) miniProgress.setProgress(position);
        if (scrubbing) return;
        if (progressView != null) progressView.setProgress(position);
        if (timeView != null) host.setTextIfChanged(timeView, formatTime(position));
        if (remainingTime) updateDuration(position);
    }

    private String localTrackTitle() {
        LibraryStore.Song indexed = host.libraryScreen.libraryIndex.trackByUri.get(trackUri);
        if (indexed != null && (UiText.get(R.string.hifi_audio_file_e5f035).equals(trackTitle) || UiText.get(R.string.hifi_last_track_a8fac9).equals(trackTitle))) {
            return indexed.title;
        }
        return trackTitle;
    }

    private String localTrackArtist() {
        LibraryStore.Song indexed = host.libraryScreen.libraryIndex.trackByUri.get(trackUri);
        if (trackArtist.isEmpty() && indexed != null) return indexed.artist;
        return trackArtist;
    }

    private String playerFileQuality() {
        return trackBitrate > 0 ? fileQuality + " · " + (trackBitrate / 1000) + UiText.get(R.string.hifi_kbps_a662c5) : fileQuality;
    }

    private void updateDuration(int elapsed) {
        if (durationView == null) return;
        String time = formatTime(remainingTime ? duration - elapsed : duration);
        host.setTextIfChanged(durationView, remainingTime ? "−" + time : time);
        String description = (remainingTime ? UiText.get(R.string.hifi_remaining_d92330) : UiText.get(R.string.hifi_duration_7c1cce)) + time;
        if (!description.contentEquals(durationView.getContentDescription() == null
                ? "" : durationView.getContentDescription())) durationView.setContentDescription(description);
    }

    String formatTime(int millis) {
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
            if (host.navigation.page() == HOME) host.applyArtworkColors(bitmap);
        }
        if (miniArtwork != null && !host.shellScreen.hasExternalMiniPlayer()) AlbumArtwork.show(miniArtwork, bitmap);
    }

    private void toggle() {
        if (externalSource != null || (miniPlayButton != null && host.shellScreen.hasExternalMiniPlayer())) {
            if (externalSession != null) externalSession.toggle();
            return;
        }
        if (trackUri.isEmpty()) { host.libraryScreen.openLibrary(LibraryScreenController.LIBRARY_FOLDERS); return; }
        sendPlayer(PlayerService.TOGGLE);
    }

    private void sendPlayer(String action) {
        host.startService(new Intent(host, PlayerService.class).setAction(action));
    }
}
