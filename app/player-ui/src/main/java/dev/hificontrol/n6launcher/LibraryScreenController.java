package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Per-Activity library browsing, scan UI, selection and return positions. */
final class LibraryScreenController {
    private final MainActivity host;
    LibraryScreenController(MainActivity host) {
        this.host = host;
        automaticLibraryRefresh = () -> {
            if (host.isFinishing() || host.isDestroyed() || usingLocalLibrary() || !hasLibraryPermission()) return;
            if (this.libraryLoading) automaticLibraryReloadPending = true;
            else loadLibrary();
        };
        mediaLibraryObserver = new android.database.ContentObserver(host.uiHandler) {
            @Override public void onChange(boolean selfChange) { scheduleAutomaticLibraryRefresh(); }
        };
        refreshLibrarySearch = () -> {
            updateLibrarySearchResults();
            if (host.scrollView != null) host.scrollView.scrollTo(0, 0);
        };
    }

    static final int LIBRARY_FOLDERS = 3, LIBRARY_FAVORITES = 4, LIBRARY_PLAYLISTS = 5, LIBRARY_HI_RES = 6, LIBRARY_MY = 7;

    private boolean libraryHiResOnly;

    static final String LIBRARY_SCAN_SETUP = "library_scan_setup";

    static final int SCAN_OFFER_PENDING = 0, SCAN_DEFERRED = 1, SCAN_ENABLED = 2;

    final ArrayDeque<FolderPosition> folderStack = new ArrayDeque<>();

    String subfolderName = "";

    private final ArrayList<FileEntry> entries = new ArrayList<>();

    private Uri entriesTree, entriesFolder;

    private long entriesRevision = -1;

    private long entriesRequest;

    private boolean entriesLoading;

    FolderPosition pendingFolderScroll;

    private int libraryCategoryScrollX;

    private static String[] categoryNames() { return new String[] {UiText.get(R.string.hifi_tracks_042185), UiText.get(R.string.hifi_albums_90c141), UiText.get(R.string.hifi_artists_edcf9d), UiText.get(R.string.hifi_folders_3005c1), UiText.get(R.string.hifi_favorites_e4c1d0), UiText.get(R.string.hifi_playlists_2efea0), "Hi-Res", UiText.get(R.string.hifi_my_music_2a3b5f)}; }

    private static final String CATEGORY_ORDER = "library_category_order";

    private static final String LIBRARY_SORT = "library_sort";

    private final LinkedHashMap<String, SavedMusicStore.Track> chosenTracks = new LinkedHashMap<>();

    boolean selectingTracks;

    TextView selectedTrackCount;

    private boolean automaticLibraryReloadPending;

    final Runnable automaticLibraryRefresh;

    final android.database.ContentObserver mediaLibraryObserver;

    void scheduleAutomaticLibraryRefresh() {
        host.libraryCoordinator.invalidateFolder();
        if (host.navigation.page() == LIBRARY && libraryMode == LIBRARY_FOLDERS) loadEntries();
        if (usingLocalLibrary()) return;
        host.uiHandler.removeCallbacks(automaticLibraryRefresh);
        host.uiHandler.postDelayed(automaticLibraryRefresh, 750);
    }

    Uri treeUri, currentFolder;

    boolean groupOpenedFromCollection;

    final HashSet<String> expandedArtistAlbums = new HashSet<>();

    int filesShown = 100;

    int libraryShown = 100;

    int libraryMode;

    String selectedGroup;

    final ArrayDeque<TrackLocationReturn> trackLocationHistory = new ArrayDeque<>();

    private String revealedTrackUri;

    private boolean revealTrackPending;

    private String librarySearchQuery = "";

    boolean librarySearchOpen, focusLibrarySearch;

    int librarySearchOriginY, librarySearchLimit = 30;

    LibrarySearchReturn librarySearchReturn;

    LinearLayout librarySearchResults;

    EditText librarySearchInput;

    final Runnable refreshLibrarySearch;

    TrackResultsContent trackResultsContainer;

    LinearLayout libraryGroupsContainer;

    List<String> libraryGroupKeys = Collections.emptyList();

    private int libraryGroupsShown;

    LibraryIndex libraryIndex = new LibraryIndex(new ArrayList<>(), new HashMap<>());

    boolean libraryLoading, libraryLoaded;

    boolean scanRunning;

    private int scanProgress;

    Dialog firstLibraryScanDialog;

    Dialog scanDialog;

    private TextView scanDialogStatus;

    private android.widget.ProgressBar scanDialogProgress;

    private View scanDialogDone;

    private boolean scanDialogAwaitingLibrary;

    private boolean scanDialogForMediaStore, scanDialogFinished, mediaScanRequested, mediaScanRunning;

    boolean openScanAfterAccess;

    private int mediaScanDone, mediaScanTotal;

    private String scanError = "";

    void openLibrary(int mode) {
        pendingFolderScroll = null;
        if (mode == LIBRARY_FOLDERS) host.libraryCoordinator.invalidateFolder();
        leaveLibraryEdit();
        clearTrackLocation();
        if (host.navigation.page() != LIBRARY) closeLibrarySearch();
        librarySearchReturn = null;
        libraryMode = mode;
        librarySearchOriginY = 0;
        librarySearchLimit = 30;
        host.savedScreen.selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
        expandedArtistAlbums.clear();
        groupOpenedFromCollection = false;
        selectedGroup = null;
        libraryShown = mode == 1 ? 24 : 30;
        host.navigation.show(LIBRARY);
        host.render();
    }

    private List<Integer> categoryOrder() {
        return java.util.Arrays.asList(0, 1, 2, LIBRARY_FOLDERS, LIBRARY_MY);
    }

    void showLibraryCategories() {
        LibraryCategoryStrip strip = new LibraryCategoryStrip(host, host.palette, categoryOrder(),
                categoryNames(), libraryMode == LIBRARY_FAVORITES || libraryMode == LIBRARY_PLAYLISTS
                        ? LIBRARY_MY : libraryMode == LIBRARY_HI_RES ? 0 : libraryMode,
                libraryCategoryScrollX, this::openLibrary,
                x -> libraryCategoryScrollX = x);
        LinearLayout.LayoutParams panel = new LinearLayout.LayoutParams(-1, host.dp(54));
        panel.bottomMargin = host.dp(8);
        host.content.addView(strip, panel);
    }

    void showLibrary() {
        if (librarySearchOpen) {
            showScopedLibrarySearch();
            return;
        }
        if (libraryMode == -1) { libraryMode = 0; }
        if (libraryMode == LIBRARY_MY) {
            host.backHeader(UiText.get(R.string.hifi_library_0a20dd));
            showLibraryCategories();
            host.addText(host.content, UiText.get(R.string.hifi_saved_5ca9e2), 11, host.palette.muted, true, 16, 10);
            host.settingsRow(host.content, UiText.get(R.string.hifi_favorites_e4c1d0), "", LibraryIconView.HEART, () -> openLibrary(LIBRARY_FAVORITES));
            host.settingsRow(host.content, UiText.get(R.string.hifi_playlists_2efea0), "", LibraryIconView.PLAYLIST, () -> openLibrary(LIBRARY_PLAYLISTS));
            return;
        }
        if (libraryMode == LIBRARY_FOLDERS) {
            showFolders();
            return;
        }
        if (libraryMode == LIBRARY_PLAYLISTS || libraryMode == LIBRARY_FAVORITES) {
            host.savedScreen.showSavedMusic();
            return;
        }
        String label = categoryNames()[libraryMode];
        host.backHeader(selectedGroup == null ? UiText.get(R.string.hifi_library_0a20dd) : selectedGroup.replace("\u001f", " · "));
        if (selectedGroup == null) showLibraryCategories();
        if (!usingLocalLibrary() && !hasLibraryPermission()) {
            host.action(host.content, UiText.get(R.string.hifi_allow_library_access_41a57f), this::requestLibraryPermission, true, -1, 15);
            return;
        }
        if (libraryLoading) {
            host.addText(host.content, UiText.get(R.string.hifi_finding_music_124a84), 13, host.palette.muted, false, 16, 0);
            return;
        }
        if (selectedGroup == null && (libraryMode == 0 || libraryMode == LIBRARY_HI_RES)) {
            List<LibraryStore.Song> tracks = libraryHiResOnly || libraryMode == LIBRARY_HI_RES
                    ? libraryIndex.hiResSongs : libraryIndex.titleSortedSongs;
            showTrackList(host.content, sortedLibraryTracks(tracks), 0, libraryShown);
            return;
        }
        if (libraryMode == 2 && selectedGroup != null) {
            List<LibraryStore.Song> tracks = libraryIndex.artists.get(selectedGroup);
            if (tracks != null && !tracks.isEmpty()) showLibraryActions(host.content, () -> host.playbackScreen.playSongs(tracks, 0, 2));
            showArtistAlbums(selectedGroup);
            return;
        }
        if (libraryMode == 0 || selectedGroup != null) {
            ArrayList<LibraryStore.Song> list = libraryMode == 0 ? libraryIndex.titleSortedSongs :
                    libraryMode == 1 ? libraryIndex.albums.get(selectedGroup) : libraryIndex.artists.get(selectedGroup);
            if (list == null) list = new ArrayList<>();
            List<LibraryStore.Song> queueSongs = host.prefs.getInt(LIBRARY_SORT, 0) == 0
                    ? list : sortedLibraryTracks(list);
            boolean album = libraryMode == 1 && selectedGroup != null && !list.isEmpty();
            java.util.function.Supplier<FrameLayout> cover = album
                    ? () -> albumCover(selectedGroup, queueSongs.get(0)) : null;
            LibraryDetailContent detail = new LibraryDetailContent(host, host.palette, queueSongs,
                    libraryShown, cover, new LibraryDetailContent.Actions() {
                        @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                            return songRow(parent, song);
                        }
                        @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                            bindTrackRow(row, song, play);
                        }
                        @Override public void play(int index) {
                            host.playbackScreen.playSongs(queueSongs, index, libraryMode);
                        }
                        @Override public void playAll(LinearLayout parent) {
                            showLibraryActions(parent, () -> host.playbackScreen.playSongs(queueSongs, 0, 1));
                        }
                        @Override public void more() { libraryShown += 30; host.render(); }
                    });
            host.content.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        } else {
            ArrayList<String> keys = libraryMode == 1 ? libraryIndex.albumKeys : libraryIndex.artistKeys;
            int mode = libraryMode;
            showLibraryActions(host.content, () -> {
                ArrayList<LibraryStore.Song> tracks = new ArrayList<>();
                for (String key : keys) tracks.addAll((mode == 1 ? libraryIndex.albums : libraryIndex.artists).get(key));
                if (!tracks.isEmpty()) host.playbackScreen.playSongs(tracks, 0, mode);
            });
            host.addText(host.content, label + " · " + keys.size(), 12, host.palette.muted, false, 5, 10);
            showLibraryGroups(host.content, keys, libraryShown);
        }
    }

    void toggleLibrarySearch() {
        if (librarySearchOpen) {
            host.onBackPressed();
            return;
        }
        librarySearchOriginY = host.scrollView == null ? 0 : host.scrollView.getScrollY();
        librarySearchOpen = true;
        focusLibrarySearch = true;
        librarySearchLimit = 30;
        librarySearchQuery = "";
        host.render();
    }

    void hideLibraryKeyboard() {
        if (librarySearchInput != null) {
            android.view.inputmethod.InputMethodManager ime = host.getSystemService(android.view.inputmethod.InputMethodManager.class);
            ime.hideSoftInputFromWindow(librarySearchInput.getWindowToken(), 0);
        }
    }

    void closeLibrarySearch() {
        hideLibraryKeyboard();
        librarySearchOpen = false;
        focusLibrarySearch = false;
    }

    private SavedMusicStore.Playlist selectedLibraryPlaylist() {
        if (host.savedScreen.selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            for (SavedMusicStore.Playlist item : host.savedMusic.playlists()) {
                if (item.id == host.savedScreen.selectedPlaylist) return item;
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
        if (selectedGroup != null || host.savedScreen.selectedPlaylist != SavedMusicStore.NO_PLAYLIST) return UiText.get(R.string.hifi_search_tracks_2f1cc4);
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
        host.backHeader(librarySearchHeading());
        LibrarySearchContent screen = new LibrarySearchContent(host, host.palette,
                librarySearchHint(), librarySearchQuery, value -> {
                    librarySearchQuery = value;
                    librarySearchLimit = 30;
                    host.uiHandler.removeCallbacks(refreshLibrarySearch);
                    host.uiHandler.postDelayed(refreshLibrarySearch, 180);
                }, this::hideLibraryKeyboard);
        host.content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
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
                    host.getSystemService(android.view.inputmethod.InputMethodManager.class)
                            .showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void updateLibrarySearchResults() {
        if (librarySearchResults == null) return;
        host.deferredArtwork.clear();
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
            for (SavedMusicStore.Playlist item : host.savedMusic.playlists()) {
                if (item.name.toLowerCase(Locale.ROOT).contains(query)) {
                    host.savedScreen.playlistRow(librarySearchResults, item, () -> {
                        closeLibrarySearch();
                        libraryMode = LIBRARY_PLAYLISTS;
                        host.savedScreen.selectedPlaylist = item.id;
                        host.render();
                    });
                }
            }
            ArrayList<LibraryStore.Song> matching = new ArrayList<>();
            for (SavedMusicStore.Track track : host.savedMusic.tracks(SavedMusicStore.FAVORITES)) {
                LibraryStore.Song song = libraryIndex.trackByUri.get(track.uri);
                if (song != null && song.matchesSearch(query)) matching.add(song);
            }
            if (!matching.isEmpty()) showTrackList(librarySearchResults, sortedLibraryTracks(matching), 0, librarySearchLimit);
        } else if (libraryMode == LIBRARY_PLAYLISTS && host.savedScreen.selectedPlaylist == SavedMusicStore.NO_PLAYLIST) {
            ArrayList<SavedMusicStore.Playlist> matching = new ArrayList<>();
            for (SavedMusicStore.Playlist item : host.savedMusic.playlists()) {
                if (item.name.toLowerCase(Locale.ROOT).contains(query)) matching.add(item);
            }
            addSearchCount(matching.size());
            for (int i = 0; i < Math.min(librarySearchLimit, matching.size()); i++) {
                SavedMusicStore.Playlist item = matching.get(i);
                host.savedScreen.playlistRow(librarySearchResults, item, () -> {
                    closeLibrarySearch();
                    host.savedScreen.selectedPlaylist = item.id;
                    libraryShown = 30;
                    host.render();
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
                long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : host.savedScreen.selectedPlaylist;
                ArrayList<LibraryStore.Song> savedTracks = new ArrayList<>();
                for (SavedMusicStore.Track track : host.savedMusic.tracks(id)) {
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
        if (host.scrollView != null) host.scrollView.post(host::scheduleVisibleArtwork);
    }

    private void addSearchCount(int count) {
        host.addText(librarySearchResults, count == 0 ? UiText.get(R.string.hifi_no_results_480fae) : UiText.get(R.string.hifi_found_2a2f47) + count,
                12, host.palette.muted, false, 12, 10);
    }

    private void showMoreSearchMatches(int count) {
        if (count > librarySearchLimit) host.action(librarySearchResults, UiText.get(R.string.hifi_show_more_c6826c), () -> {
            librarySearchLimit += 30;
            int y = host.scrollView.getScrollY();
            updateLibrarySearchResults();
            host.scrollView.post(() -> host.scrollView.scrollTo(0, y));
        }, false, -1, 4);
    }

    private List<LibraryStore.Song> sortedLibraryTracks(List<LibraryStore.Song> source) {
        int sort = host.prefs.getInt(LIBRARY_SORT, 0);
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
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_library_actions_d30dcc));
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_select_tracks_78c6e8), LibraryIconView.LIBRARY, () -> {
            dialog.dismiss();
            selectingTracks = true;
            host.renderPreservingScroll();
        });
        if (libraryMode <= 0 || selectedGroup != null || librarySearchOpen) {
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_sort_tracks_08759c), LibraryIconView.OPTIONS, () -> {
                dialog.dismiss();
                host.menuUi.showMenuChoices(UiText.get(R.string.hifi_sort_tracks_08759c),
                        new String[]{UiText.get(R.string.hifi_by_title_ca87c2), UiText.get(R.string.hifi_by_artist_fde0d4), UiText.get(R.string.hifi_by_album_127fea), UiText.get(R.string.hifi_by_file_date_91771d)},
                        host.prefs.getInt(LIBRARY_SORT, 0), which -> {
                            host.prefs.edit().putInt(LIBRARY_SORT, which).apply();
                            host.renderPreservingScroll();
                        });
            });
        }

        host.menuUi.showMenuSheet(dialog, body);
    }

    void showLibraryActions(LinearLayout parent, Runnable playAll) {
        if (selectingTracks) {
            selectedTrackCount = host.addText(parent, selectionCount(), 14, host.palette.accent, true, 5, 5);
            LinearLayout actions = host.row();
            parent.addView(actions, new LinearLayout.LayoutParams(-1, -2));
            for (String name : new String[]{UiText.get(R.string.hifi_all_215816), UiText.get(R.string.hifi_to_queue_4f8186), UiText.get(R.string.hifi_to_playlist_9a529d), UiText.get(R.string.hifi_done_ef05d5)}) {
                TextView button = host.text(name, 12, host.palette.text, true);
                button.setGravity(Gravity.CENTER);
                button.setBackground(PlaybackDeck.flatKey(host.palette, host.dp(8)));
                actions.addView(button, new LinearLayout.LayoutParams(0, host.dp(46), 1));
                button.setOnClickListener(v -> applySelectedTracks(name));
            }
            if (host.savedScreen.selectedPlaylist != SavedMusicStore.NO_PLAYLIST || libraryMode == LIBRARY_FAVORITES) {
                host.action(parent, UiText.get(R.string.hifi_remove_from_list_328e74), this::removeSelectedSavedTracks, false, -1, 0);
            }
            return;
        }
        LinearLayout actions = host.row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(actions, new LinearLayout.LayoutParams(-1, host.dp(48)));
        TextView play = host.text(UiText.get(R.string.hifi_play_all_a30052), 13, host.palette.text, true);
        play.setGravity(Gravity.CENTER);
        play.setBackground(host.rounded(host.palette.panel, 10));
        actions.addView(play, new LinearLayout.LayoutParams(0, host.dp(39), 1));
        play.setOnClickListener(v -> {
            hideLibraryKeyboard();
            playAll.run();
        });
        if (libraryMode == 0 || libraryMode == LIBRARY_HI_RES) {
            TextView filter = host.text("Hi-Res", 12, libraryHiResOnly ? host.palette.accent : host.palette.muted, true);
            filter.setGravity(Gravity.CENTER);
            filter.setSelected(libraryHiResOnly);
            filter.setBackground(libraryHiResOnly ? PlaybackDeck.selectedKey(host.palette, host.dp(6))
                    : host.rounded(host.palette.panel, 6));
            LinearLayout.LayoutParams filterSize = new LinearLayout.LayoutParams(host.dp(64), host.dp(39));
            filterSize.leftMargin = host.dp(6);
            actions.addView(filter, filterSize);
            filter.setOnClickListener(v -> {
                libraryHiResOnly = !libraryHiResOnly;
                libraryShown = 30;
                host.render();
            });
        }
        host.addHeaderIcon(actions, LibraryIconView.OPTIONS, UiText.get(R.string.hifi_library_actions_d30dcc), this::showLibraryOptions);
    }

    private String selectionCount() { return UiText.get(R.string.hifi_selected_0a2e3c) + chosenTracks.size(); }

    void leaveLibraryEdit() {
        selectingTracks = host.savedScreen.editingSaved = false;
        chosenTracks.clear();
        selectedTrackCount = null;
    }

    private void selectAllTracks() {
        if (librarySearchOpen && trackResultsContainer == null) return;
        if (trackResultsContainer != null) {
            for (LibraryStore.Song song : trackResultsContainer.tracks()) addToSelection(song.uri.toString(), song.title);
        } else if (libraryMode == LIBRARY_FOLDERS) {
            for (FileEntry entry : entries) if (!entry.folder) addToSelection(entry.uri.toString(), entry.name);
        } else if (host.savedScreen.selectedPlaylist != SavedMusicStore.NO_PLAYLIST || libraryMode == LIBRARY_FAVORITES) {
            long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : host.savedScreen.selectedPlaylist;
            for (SavedMusicStore.Track track : host.savedMusic.tracks(id)) addToSelection(track.uri, track.title);
        } else {
            List<LibraryStore.Song> tracks = selectedGroup == null ? libraryIndex.titleSortedSongs
                    : libraryMode == 1 ? libraryIndex.albums.get(selectedGroup) : libraryIndex.artists.get(selectedGroup);
            if (tracks != null) for (LibraryStore.Song song : tracks) addToSelection(song.uri.toString(), song.title);
        }
        host.renderPreservingScroll();
    }

    private void addToSelection(String uri, String title) {
        chosenTracks.put(uri, new SavedMusicStore.Track(uri, title));
    }

    private void applySelectedTracks(String action) {
        if (!host.savedMusic.ready()) { host.savedMusic.whenReady(() -> applySelectedTracks(action)); return; }
        if (UiText.get(R.string.hifi_all_215816).equals(action)) { selectAllTracks(); return; }
        if (UiText.get(R.string.hifi_done_ef05d5).equals(action)) {
            leaveLibraryEdit();
            host.renderPreservingScroll();
            return;
        }
        if (chosenTracks.isEmpty()) return;
        ArrayList<SavedMusicStore.Track> tracks = new ArrayList<>(chosenTracks.values());
        if (UiText.get(R.string.hifi_to_queue_4f8186).equals(action)) {
            ArrayList<String> uris = new ArrayList<>(chosenTracks.keySet());
            if (host.playbackScreen.playerBinder == null) host.message(UiText.get(R.string.hifi_could_not_save_queue_01b0f4));
            else host.playbackScreen.playerBinder.enqueueAll(uris).thenAccept(saved ->
                    host.playbackScreen.showQueueEditResult(saved, UiText.get(R.string.hifi_added_to_queue_76fa97) + uris.size()));
        } else {
            ArrayList<SavedMusicStore.Playlist> playlists = host.savedMusic.playlists();
            if (playlists.isEmpty()) { host.message(UiText.get(R.string.hifi_create_a_playlist_first_1f83f8)); return; }
            String[] labels = new String[playlists.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = playlists.get(i).name;
            host.menuUi.showMenuChoices(UiText.get(R.string.hifi_add_to_playlist_e94c4c), labels, -1, i -> {
                host.savedScreen.changeSavedMusic(store -> store.addAll(playlists.get(i).id, tracks), clearSavedSelectionOnSuccess());
            });
        }
    }

    private Runnable clearSavedSelectionOnSuccess() {
        ArrayList<String> selection = new ArrayList<>(chosenTracks.keySet());
        int mode = libraryMode;
        long playlist = host.savedScreen.selectedPlaylist;
        return () -> {
            if (libraryMode == mode && host.savedScreen.selectedPlaylist == playlist
                    && selection.equals(new ArrayList<>(chosenTracks.keySet()))) leaveLibraryEdit();
        };
    }

    private void removeSelectedSavedTracks() {
        if (chosenTracks.isEmpty()) return;
        long id = libraryMode == LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : host.savedScreen.selectedPlaylist;
        if (id == SavedMusicStore.NO_PLAYLIST) return;
        ArrayList<String> uris = new ArrayList<>(chosenTracks.keySet());
        host.savedScreen.changeSavedMusic(store -> store.removeAll(id, uris), clearSavedSelectionOnSuccess());
    }

    void bindTrackRow(View row, LibraryStore.Song song, Runnable play) {
        row.setOnClickListener(v -> {
            if (!selectingTracks) {
                play.run();
                return;
            }
            String uri = song.uri.toString();
            if (chosenTracks.containsKey(uri)) chosenTracks.remove(uri);
            else addToSelection(uri, song.title);
            updateSelectedTrackRow((LinearLayout) v, song);
            host.setTextIfChanged(selectedTrackCount, selectionCount());
        });
    }

    private void updateSelectedTrackRow(LinearLayout row, LibraryStore.Song song) {
        boolean checked = chosenTracks.containsKey(song.uri.toString());
        row.setBackground(checked ? host.rounded(host.palette.panel, 8) : host.dividerBackground());
        row.setSelected(checked);
        row.setContentDescription(song.title + (checked ? UiText.get(R.string.hifi_selected_2f3af3) : UiText.get(R.string.hifi_not_selected_8ebc4c)));
        ((TextView) row.getChildAt(0)).setText(checked ? "✓" : "□");
    }

    private void showTrackList(LinearLayout parent, List<LibraryStore.Song> tracks, int playbackMode, int visible) {
        trackResultsContainer = new TrackResultsContent(host, tracks, playbackMode,
                new TrackResultsContent.Rows() {
                    @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                        return songRow(parent, song);
                    }
                    @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                        bindTrackRow(row, song, play);
                    }
                    @Override public void play(List<LibraryStore.Song> songs, int index, int mode) {
                        host.playbackScreen.playSongs(songs, index, mode);
                    }
                    @Override public void hideKeyboard() { hideLibraryKeyboard(); }
                    @Override public void artworkChanged() { host.scheduleVisibleArtwork(); }
                });
        parent.addView(trackResultsContainer);
        if (!tracks.isEmpty()) showLibraryActions(trackResultsContainer,
                () -> host.playbackScreen.playSongs(tracks, 0, playbackMode));
        host.addText(trackResultsContainer, UiText.tracks(tracks.size()), 12, host.palette.muted, false, 8, 10);
        appendTrackSearchResults(visible);
    }

    private void appendTrackSearchResults(int count) {
        if (trackResultsContainer == null) return;
        trackResultsContainer.append(count);
        int end = trackResultsContainer.shown();
        if (librarySearchOpen) librarySearchLimit = Math.max(30, end);
        else libraryShown = end;
    }

    void maybeLoadMoreTracks() {
        if (trackResultsContainer == null || !trackResultsContainer.hasMore()) return;
        View child = host.scrollView.getChildAt(0);
        if (child != null && host.scrollView.getScrollY() + host.scrollView.getHeight() >= child.getHeight() - host.dp(500))
            appendTrackSearchResults(30);
    }

    private void showLibraryGroups(LinearLayout parent, List<String> keys, int initialCount) {
        libraryGroupsContainer = parent;
        libraryGroupKeys = keys;
        libraryGroupsShown = 0;
        appendLibraryGroups(initialCount);
    }

    void maybeLoadMoreLibraryGroups() {
        if (libraryGroupsContainer == null || libraryGroupsShown >= libraryGroupKeys.size()) return;
        View child = host.scrollView.getChildAt(0);
        if (child != null && host.scrollView.getScrollY() + host.scrollView.getHeight() >= child.getHeight() - host.dp(500)) {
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
        if (host.scrollView != null) host.scrollView.post(host::scheduleVisibleArtwork);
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
                        host.scrollView == null ? 0 : host.scrollView.getScrollY(), librarySearchOriginY, libraryShown)
                : null;
        closeLibrarySearch();
        selectedGroup = key;
        expandedArtistAlbums.clear();
        libraryShown = 30;
        host.render();
    }

    void restoreLibrarySearch() {
        LibrarySearchReturn previous = librarySearchReturn;
        librarySearchReturn = null;
        librarySearchOpen = true;
        focusLibrarySearch = false;
        librarySearchQuery = previous.query;
        librarySearchLimit = previous.limit;
        librarySearchOriginY = previous.originY;
        libraryShown = previous.libraryShown;
        host.render();
        ScrollView results = host.scrollView;
        if (results != null) results.post(() -> results.scrollTo(0, previous.scrollY));
    }

    static final class LibrarySearchReturn {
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
        item.addView(artistCollage(albums, host.dp(60), collageLoad, null),
                new LinearLayout.LayoutParams(host.dp(60), host.dp(60)));
        LinearLayout labels = new LinearLayout(host);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(host.dp(12), 0, 0, 0);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        host.addText(labels, artist, 14, host.palette.text, true, 0, 3).setMaxLines(2);
        host.addText(labels, UiText.tracks(trackCount), 12, host.palette.muted, false, 0, 0).setMaxLines(1);
        addLibraryChevron(item, LibraryIconView.CHEVRON_RIGHT);
        return item;
    }

    FrameLayout artistCollage(List<LibraryStore.Song> albums, int side, CoverLoad load,
                                      java.util.function.Consumer<Bitmap> artworkReady) {
        FrameLayout collage = new FrameLayout(host);
        collage.setBackground(host.rounded(host.palette.panel, 7));
        collage.setClipToOutline(true);
        int count = Math.min(4, albums.size());
        int gap = host.dp(2);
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
        ArtistAlbumsContent screen = new ArtistAlbumsContent(host, host.palette, albums,
                libraryIndex, expandedArtistAlbums, this::albumCover,
                (parent, tracks) -> appendArtistAlbumTracks(parent, tracks, 0));
        host.content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
    }

    private void appendArtistAlbumTracks(LinearLayout parent, List<LibraryStore.Song> tracks, int start) {
        int end = Math.min(Math.max(start + 30, highlightedTrackLimit(tracks)), tracks.size());
        for (int i = start; i < end; i++) {
            int index = i;
            LibraryStore.Song song = tracks.get(i);
            bindTrackRow(songRow(parent, song), song, () -> host.playbackScreen.playSongs(tracks, index, 2));
        }
        if (end < tracks.size()) {
            host.action(parent, UiText.get(R.string.hifi_show_more_c6826c), () -> {
                parent.removeViewAt(parent.getChildCount() - 1);
                appendArtistAlbumTracks(parent, tracks, end);
            }, false, -1, 4);
        }
        parent.post(host::scheduleVisibleArtwork);
    }

    private void showAlbumGrid(LinearLayout parent, List<String> keys, int start, int end) {
        LibraryAlbumGrid.append(parent, keys, start, end, libraryIndex, host.palette,
                this::albumCover, this::openLibraryGroup);
    }

    enum CoverLoad { FULL, PREVIEW, CACHED }

    FrameLayout albumCover(String albumKey, LibraryStore.Song song) {
        return albumCover(albumKey, song, CoverLoad.FULL, null);
    }

    FrameLayout albumCover(String albumKey, LibraryStore.Song song, CoverLoad load,
                                   java.util.function.Consumer<Bitmap> artworkReady) {
        ArrayList<LibraryStore.Song> albumSongs = libraryIndex.albums.get(albumKey);
        LibraryStore.Song artSong = albumSongs == null || albumSongs.isEmpty() ? song : albumSongs.get(0);
        String cacheKey = host.artworkKey(albumKey, artSong);
        FrameLayout cover = new FrameLayout(host);
        cover.setBackground(host.rounded(host.palette.panel, 5));
        cover.setClipToOutline(true);
        ImageView image = new ImageView(host);
        image.setTag(artworkReady);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AlbumArtwork.show(image, null);
        cover.addView(image, new FrameLayout.LayoutParams(-1, -1));
        host.requestAlbumArtwork(cacheKey, artSong, libraryIndex.albumArtUris.get(albumKey), image, load);
        return cover;
    }

    private LinearLayout libraryRow(LinearLayout parent) {
        LinearLayout item = host.row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(host.dp(8), host.dp(7), host.dp(8), host.dp(7));
        item.setBackground(host.dividerBackground());
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.bottomMargin = host.dp(6);
        parent.addView(item, spacing);
        return item;
    }

    private View addLibraryChevron(LinearLayout parent, int kind) {
        View icon = new LibraryIconView(host, kind, Palette.ICON);
        parent.addView(icon, new LinearLayout.LayoutParams(host.dp(20), host.dp(20)));
        return icon;
    }

    View songRow(LinearLayout parent, LibraryStore.Song song) {
        LinearLayout item = libraryRow(parent);
        if (selectingTracks) {
            TextView check = host.text("", 19, Palette.ICON, true);
            check.setGravity(Gravity.CENTER);
            item.addView(check, new LinearLayout.LayoutParams(host.dp(29), host.dp(48)));
        }
        item.addView(albumCover(LibraryIndex.albumKey(song), song), new LinearLayout.LayoutParams(host.dp(54), host.dp(54)));
        LinearLayout labels = new LinearLayout(host);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(host.dp(11), 0, 0, 0);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = host.addText(labels, song.title, 14, host.palette.text, true, 0, 3);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String subtitle = song.artist.isEmpty() ? song.album : song.album.isEmpty()
                ? song.artist : song.artist + " · " + song.album;
        TextView detail = host.addText(labels, subtitle.isEmpty() ? UiText.get(R.string.hifi_audio_file_e5f035) : subtitle, 12, host.palette.muted, false, 0, 0);
        detail.setMaxLines(1);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        item.addView(trackQualityBadge(song), new LinearLayout.LayoutParams(host.dp(32), host.dp(22)));
        if (selectingTracks) updateSelectedTrackRow(item, song);
        else host.savedScreen.addTrackMenu(item, song.uri.toString(), song.title, -1, 0, 0);
        if (!selectingTracks && song.uri.toString().equals(revealedTrackUri)) {
            GradientDrawable highlight = host.rounded(host.palette.art, 12);
            highlight.setStroke(host.dp(1), host.palette.accent);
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

    TextView trackQualityBadge(LibraryStore.Song song) {
        TextView badge = host.text("", 10, host.palette.muted, true);
        badge.setGravity(Gravity.CENTER);
        bindTrackQualityBadge(badge, song);
        return badge;
    }

    void bindTrackQualityBadge(TextView badge, LibraryStore.Song song) {
        int quality = song == null ? 0 : song.qualityClass;
        badge.setText(quality == 2 ? "HR" : quality == 1 ? "SR" : "?");
        badge.setTextColor(quality == 2 ? host.palette.background : host.palette.muted);
        GradientDrawable shape = host.rounded(quality == 2 ? Palette.HI_RES : host.palette.background, 5);
        if (quality != 2) shape.setStroke(host.dp(1), host.palette.line);
        badge.setBackground(shape);
        badge.setContentDescription(quality == 2 ? "Hi-Res" : quality == 1 ?
                UiText.get(R.string.hifi_standard_quality_b27243) : UiText.get(R.string.hifi_quality_not_determined_yet_0d8105));
    }

    private String libraryPermission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasLibraryPermission() {
        return host.checkSelfPermission(libraryPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    boolean usingLocalLibrary() {
        return treeUri != null && host.prefs.getString("library_source", "").equals(treeUri.toString());
    }

    private void requestLibraryPermission() {
        host.requestPermissions(new String[]{libraryPermission()}, MainActivity.LIBRARY_PERMISSION);
    }

    void loadLibrary() {
        loadLibrary(true);
    }

    void loadLibrary(boolean fillMediaCache) {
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
        host.libraryCoordinator.load(source, prepared -> {
                if (host.isFinishing() || host.isDestroyed()) return;
                libraryLoading = false;
                String currentSource = usingLocalLibrary() ? treeUri.toString() : null;
                if (!Objects.equals(source, currentSource)) {
                    loadLibrary();
                    return;
                }
                host.shellScreen.collectionSelector = null;
                libraryIndex = prepared;
                host.shellScreen.followTrackAlbum();
                libraryLoaded = true;
                if (host.navigation.page() == COLLECTION || host.navigation.page() == HOME || host.navigation.page() == LIBRARY || host.navigation.page() == QUEUE) host.renderPreservingScroll();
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
                boolean autoScanEnabled = host.prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) == SCAN_ENABLED;
                if (!localIndex && !mediaScanRunning
                        && (mediaScanRequested || (fillMediaCache && autoScanEnabled))) {
                    mediaScanRequested = false;
                    startMediaCacheFill(prepared);
                }
                if (automaticLibraryReloadPending) {
                    automaticLibraryReloadPending = false;
                    scheduleAutomaticLibraryRefresh();
                }
        }, error -> {
            libraryLoading = false;
            mediaScanRequested = scanDialogAwaitingLibrary = false;
            updateScanDialog(scanDialogForMediaStore, 0, 0, true, UiText.get(R.string.hifi_could_not_load_library_f7be0c));
        });
    }

    void cancelMediaCacheFill() {
        mediaScanRunning = false;
        host.libraryCoordinator.cancelFill();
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
        host.libraryCoordinator.fill(snapshot, new MediaLibraryCoordinator.FillListener() {
            @Override public void progress(int processed, boolean finished) {
                if (!mediaScanRunning) return;
                mediaScanDone = Math.max(mediaScanDone, processed);
                mediaScanRunning = !finished;
                if (finished && scanDialog != null && scanDialogForMediaStore) awaitScannedLibrary();
                else updateScanDialog(true, mediaScanDone, mediaScanTotal, finished, "");
            }
            @Override public void metadataChanged() {
                if (!usingLocalLibrary()) loadLibrary(false);
            }
        });
    }

    private void startQualityBackfill(String source) {
        host.libraryCoordinator.backfillQuality(source, () -> {
            if (treeUri != null && source.equals(treeUri.toString())) loadLibrary();
        });
    }

    void offerFirstLibraryScan() {
        if (firstLibraryScanDialog != null || host.isFinishing()
                || host.prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) != SCAN_OFFER_PENDING) return;
        Dialog dialog = new Dialog(host);
        firstLibraryScanDialog = dialog;
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_scan_the_library_885180));
        host.addText(body, UiText.get(R.string.hifi_hi_fi_control_will_prepare_tags_quality_information_and_artwork_f_a44ff3),
                15, host.palette.muted, false, 8, 12);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_scan_75168b), () -> {
            host.prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED).apply();
            dialog.dismiss();
            openLibraryScanDialog();
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_later_7996f7), dialog::dismiss);
        dialog.setOnDismissListener(ignored -> {
            if (firstLibraryScanDialog != dialog) return;
            firstLibraryScanDialog = null;
            if (host.prefs.getInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED) == SCAN_OFFER_PENDING)
                host.prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_DEFERRED).apply();
        });
        host.menuUi.showMenuSheet(dialog, body);
    }

    void openLibraryScanDialog() {
        openLibraryScanDialog(!scanRunning && !usingLocalLibrary());
    }

    void openLibraryScanDialog(boolean automatic) {
        if (scanDialog != null) return;
        host.shellScreen.closeMainMenu();
        if (automatic ? !hasLibraryPermission() : !hasFolderAccess()) {
            openScanAfterAccess = true;
            if (automatic) requestLibraryPermission();
            else pickFolder();
            return;
        }
        Dialog dialog = new Dialog(host);
        scanDialog = dialog;
        scanDialogForMediaStore = automatic;
        scanDialogFinished = false;
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_library_scan_ad8b51));
        scanDialogStatus = host.addText(body, "", 15, host.palette.text, false, 8, 12);
        scanDialogStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        scanDialogProgress = new android.widget.ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        scanDialogProgress.setProgressTintList(ColorStateList.valueOf(host.palette.accent));
        scanDialogProgress.setIndeterminateTintList(ColorStateList.valueOf(host.palette.accent));
        body.addView(scanDialogProgress, new LinearLayout.LayoutParams(-1, host.dp(12)));
        scanDialogDone = host.menuUi.menuOption(body, UiText.get(R.string.hifi_done_ef05d5), -1, false, dialog::dismiss);
        scanDialogDone.setVisibility(View.GONE);
        dialog.setOnDismissListener(ignored -> {
            if (scanDialog != dialog) return;
            scanDialog = null;
            scanDialogStatus = null;
            scanDialogProgress = null;
            scanDialogDone = null;
            scanDialogAwaitingLibrary = false;
        });
        host.menuUi.showMenuSheet(dialog, body, false);
        if (automatic && mediaScanRunning) {
            updateScanDialog(true, mediaScanDone, mediaScanTotal, false, "");
        } else if (!automatic && scanRunning) {
            updateScanDialog(false, scanProgress, 0, false, "");
        } else {
            updateScanDialog(automatic, 0, 0, false, "");
            if (automatic) {
                host.prefs.edit().putInt(LIBRARY_SCAN_SETUP, SCAN_ENABLED).apply();
                mediaScanRequested = true;
                loadLibrary();
            } else {
                startLibraryScan();
            }
        }
    }

    private void awaitScannedLibrary() {
        scanDialogAwaitingLibrary = true;
        host.setTextIfChanged(scanDialogStatus, UiText.get(R.string.hifi_updating_library_b6d2c8));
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
        host.setTextIfChanged(scanDialogStatus, heading + UiText.get(R.string.hifi_tracks_scanned_575667) + countLabel);
        scanDialogProgress.setVisibility(finished ? View.GONE : View.VISIBLE);
        scanDialogProgress.setIndeterminate(total <= 0);
        if (total > 0) {
            scanDialogProgress.setMax(total);
            scanDialogProgress.setProgress(count);
        }
    }

    private void startLibraryScan() {
        host.libraryCoordinator.invalidateFolder();
        if (scanRunning || !hasFolderAccess()) return;
        cancelMediaCacheFill();
        host.libraryCoordinator.cancelQuality();
        Uri selectedTree = treeUri;
        scanRunning = true;
        scanProgress = 0;
        scanError = "";
        host.render();
        host.libraryCoordinator.scan(selectedTree, progress -> {
                            if (!selectedTree.equals(treeUri) || host.isFinishing()) return;
                            scanProgress = progress;
                            updateScanDialog(false, progress, 0, false, "");
                            if (host.navigation.page() == LIBRARY && (libraryMode == -1
                                    || (libraryMode == LIBRARY_FOLDERS && folderStack.isEmpty())) && progress % 200 == 0) host.render();
        }, count -> {
                    if (host.isFinishing()) return;
                    scanRunning = false;
                    if (!selectedTree.equals(treeUri)) {
                        loadLibrary();
                        return;
                    }
                    host.prefs.edit().putString("library_source", selectedTree.toString()).apply();
                    scanProgress = count;
                    updateScanDialog(false, count, 0, true, "");
                    libraryLoaded = false;
                    host.artworkLoader.invalidate();
                    loadLibrary();
                    host.render();
        }, e -> {
                    if (host.isFinishing()) return;
                    scanRunning = false;
                    if (!selectedTree.equals(treeUri)) {
                        loadLibrary();
                        return;
                    }
                    scanError = UiText.get(R.string.hifi_scan_incomplete_23612f) + e.getMessage();
                    updateScanDialog(false, scanProgress, 0, true, scanError);
                    host.render();
        });
    }

    void clearTrackLocation() {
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

    String trackFolderId(Uri track) {
        if (!hasFolderAccess() || !java.util.Objects.equals(treeUri.getAuthority(), track.getAuthority())
                || !DocumentsContract.isDocumentUri(host, track)) return null;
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

    void openTrackLocation(String uri, int mode, LibraryStore.Song song, String folderId) {
        trackLocationHistory.push(new TrackLocationReturn());
        hideLibraryKeyboard();
        closeLibrarySearch();
        librarySearchReturn = null;
        host.navigation.show(LIBRARY);
        libraryMode = mode;
        libraryShown = 30;
        selectedGroup = null;
        host.savedScreen.selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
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
        host.render();
    }

    private String documentFolderName(String folderId) {
        int split = Math.max(folderId.lastIndexOf('/'), folderId.lastIndexOf(':'));
        return split + 1 == folderId.length() ? UiText.get(R.string.hifi_folders_3005c1) : folderId.substring(split + 1);
    }

    final class TrackLocationReturn {
        final int sourcePage = host.navigation.page(), sourceMode = libraryMode, visible = libraryShown, visibleFiles = filesShown;
        final String group = selectedGroup, query = librarySearchQuery, folderName = subfolderName, highlight = revealedTrackUri;
        final long playlist = host.savedScreen.selectedPlaylist;
        final Uri folder = currentFolder;
        final ArrayDeque<FolderPosition> folders = new ArrayDeque<>(folderStack);
        final HashSet<String> expanded = new HashSet<>(expandedArtistAlbums);
        final LibrarySearchReturn previousSearch = librarySearchReturn;
        final boolean search = librarySearchOpen;
        final int searchLimit = librarySearchLimit, searchOrigin = librarySearchOriginY;
        final int scrollY = host.scrollView == null ? 0 : host.scrollView.getScrollY();

        void restore() {
            host.navigation.show(sourcePage);
            libraryMode = sourceMode;
            libraryShown = visible;
            selectedGroup = group;
            host.savedScreen.selectedPlaylist = playlist;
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
            host.render();
            ScrollView restored = host.scrollView;
            if (restored != null) restored.post(() -> restored.scrollTo(0, scrollY));
        }
    }

    private void showFolders() {
        boolean atRoot = folderStack.isEmpty() && subfolderName.isEmpty();
        host.backHeader(atRoot ? UiText.get(R.string.hifi_library_0a20dd) : subfolderName);
        if (atRoot) showLibraryCategories();
        if (treeUri == null || !hasFolderAccess()) {
            host.addText(host.content, UiText.get(R.string.hifi_choose_a_music_folder_in_internal_storage_or_on_microsd_d91441),
                    13, host.palette.muted, false, 12, 8);
            host.action(host.content, UiText.get(R.string.hifi_choose_folder_88d4b0), this::pickFolder, true, -1, 4);
            return;
        }
        loadEntries();
        if (entries.stream().anyMatch(entry -> !entry.folder))
            showLibraryActions(host.content, () -> playFromFolder(null));
        FolderBrowserContent folders = new FolderBrowserContent(host, host.palette, atRoot,
                entries, filesShown, revealedTrackUri, scanRunning, scanProgress, scanError,
                this::showFolderActions, entry -> {
                    closeLibrarySearch();
                    folderStack.push(new FolderPosition(currentFolder, subfolderName,
                            filesShown, host.scrollView.getScrollY()));
                    pendingFolderScroll = null;
            currentFolder = entry.uri;
                    subfolderName = entry.name;
                    filesShown = 100;
                    host.render();
                }, (parent, entry) -> {
                    LibraryStore.Song song = libraryIndex.trackByUri.get(entry.uri.toString());
                    if (song == null) song = new LibraryStore.Song(entry.uri, entry.name,
                            "", "", entry.name, 0, 0);
                    bindTrackRow(songRow(parent, song), song, () -> playFromFolder(entry));
                }, () -> {
                    int y = host.scrollView.getScrollY();
                    filesShown += 100;
                    host.render();
                    ScrollView restored = host.scrollView;
                    restored.post(() -> restored.scrollTo(0, y));
                });
        host.content.addView(folders, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showFolderActions() {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_music_folder_963432));
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_change_folder_ca85f0), () -> {
            dialog.dismiss();
            pickFolder();
        });
        host.menuUi.menuAction(body, scanRunning ? UiText.get(R.string.hifi_scanning_3839a1) : UiText.get(R.string.hifi_refresh_library_215294), () -> {
            dialog.dismiss();
            openLibraryScanDialog(false);
        });

        host.menuUi.showMenuSheet(dialog, body);
    }

    private void addLibraryThumbnail(LinearLayout item, int kind) {
        FrameLayout thumbnail = new FrameLayout(host);
        thumbnail.setBackground(host.rounded(host.palette.background, 8));
        item.addView(thumbnail, new LinearLayout.LayoutParams(host.dp(54), host.dp(54)));
        thumbnail.addView(new LibraryIconView(host, kind, Palette.ICON),
                new FrameLayout.LayoutParams(host.dp(28), host.dp(28), Gravity.CENTER));
    }

    private void showFolderRow(LinearLayout parent, FileEntry entry) {
        LinearLayout item = libraryRow(parent);
        addLibraryThumbnail(item, LibraryIconView.FOLDER);
        TextView label = host.text(entry.name, 14, host.palette.text, true);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.setMargins(host.dp(11), 0, host.dp(8), 0);
        item.addView(label, labelParams);
        addLibraryChevron(item, LibraryIconView.CHEVRON_RIGHT);
        item.setOnClickListener(v -> {
            closeLibrarySearch();
            folderStack.push(new FolderPosition(currentFolder, subfolderName,
                    filesShown, host.scrollView.getScrollY()));
            pendingFolderScroll = null;
            currentFolder = entry.uri;
            subfolderName = entry.name;
            filesShown = 100;
            host.render();
        });
    }

    static final class FolderPosition {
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

    private void pickFolder() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        host.startActivityForResult(picker, MainActivity.PICK_FOLDER);
    }

    boolean hasFolderAccess() {
        if (treeUri == null) return false;
        for (android.content.UriPermission permission : host.getContentResolver().getPersistedUriPermissions()) {
            if (treeUri.equals(permission.getUri()) && permission.isReadPermission()) return true;
        }
        return false;
    }

    private void loadEntries() {
        Uri tree = treeUri, folder = currentFolder;
        if (tree == null || folder == null) { entries.clear(); return; }
        long revision = host.libraryCoordinator.folderRevision();
        if (Objects.equals(entriesTree, tree) && Objects.equals(entriesFolder, folder)
                && entriesRevision == revision) return;
        boolean changedFolder = !Objects.equals(entriesTree, tree) || !Objects.equals(entriesFolder, folder);
        entriesTree = tree; entriesFolder = folder; entriesRevision = revision;
        if (changedFolder) entries.clear();
        entriesLoading = true;
        long request = ++entriesRequest;
        host.libraryCoordinator.folder(tree, folder, found -> {
            if (!tree.equals(treeUri) || !folder.equals(currentFolder) || request != entriesRequest
                    || revision != host.libraryCoordinator.folderRevision()) return;
            entriesLoading = false;
            entries.clear(); entries.addAll(found);
            if (host.navigation.page() == LIBRARY && libraryMode == LIBRARY_FOLDERS) {
                if (pendingFolderScroll != null) host.render();
                else host.renderPreservingScroll();
            }
        }, error -> {
            if (tree.equals(treeUri) && folder.equals(currentFolder) && request == entriesRequest
                    && revision == host.libraryCoordinator.folderRevision()) {
                entriesLoading = false;
                pendingFolderScroll = null;
                entriesRevision = -1;
                host.message(UiText.get(R.string.hifi_could_not_read_folder_cfc33e));
            }
        });
    }

    void restorePendingFolderScroll() {
        FolderPosition position = pendingFolderScroll;
        if (position == null || entriesLoading || host.navigation.page() != LIBRARY
                || libraryMode != LIBRARY_FOLDERS || !position.uri.equals(currentFolder)
                || !Objects.equals(entriesFolder, currentFolder)) return;
        pendingFolderScroll = null;
        ScrollView target = host.scrollView;
        target.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                target.removeOnLayoutChangeListener(this);
                if (host.scrollView == target && position.uri.equals(currentFolder)
                        && host.navigation.page() == LIBRARY && libraryMode == LIBRARY_FOLDERS) {
                    target.scrollTo(0, position.scrollY);
                    host.scheduleVisibleArtwork();
                }
            }
        });
    }

    private void playFromFolder(FileEntry chosen) {
        ArrayList<String> queue = new ArrayList<>();
        int selected = 0;
        for (FileEntry entry : entries) {
            if (entry.folder) continue;
            if (chosen != null && entry.uri.equals(chosen.uri)) selected = queue.size();
            queue.add(entry.uri.toString());
        }
        host.playbackScreen.playQueue(queue, selected, 0);
    }
}
