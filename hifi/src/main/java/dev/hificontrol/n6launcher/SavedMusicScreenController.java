package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.app.Dialog;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;

/** Per-Activity favorites, playlists and track action menus; persistence stays in SavedMusicRepository. */
final class SavedMusicScreenController {
    private final MainActivity host;
    SavedMusicScreenController(MainActivity host) {
        this.host = host;
    }

    long selectedPlaylist = SavedMusicStore.NO_PLAYLIST;

    ImageView favoriteButton;

    private String favoriteStateUri;

    private boolean currentFavorite;

    boolean editingSaved;

    void addTrackMenu(LinearLayout row, String uri, String title, int index, int size, long revision) {
        Runnable open = () -> showTrackMenu(uri, title, index, size, revision);
        TextView menu = host.headerButton(row, "⋮", UiText.get(R.string.hifi_track_actions_f1af62) + title, open);
        menu.setFocusable(false);
        menu.setLayoutParams(new LinearLayout.LayoutParams(host.dp(42), host.dp(44)));
        row.setOnLongClickListener(v -> { open.run(); return true; });
    }

    void showTrackMenu(String uri, String title, int index, int size, long revision) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(title);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_play_next_9b682e), LibraryIconView.NEXT_QUEUE, () -> {
            dialog.dismiss();
            host.playbackScreen.enqueueTrack(uri, true);
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_add_to_end_7af741), LibraryIconView.END_QUEUE, () -> {
            dialog.dismiss();
            host.playbackScreen.enqueueTrack(uri, false);
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_add_to_playlist_e94c4c), LibraryIconView.PLAYLIST, () -> {
            dialog.dismiss();
            choosePlaylist(new SavedMusicStore.Track(uri, title));
        });
        if (host.navigation.page() == LIBRARY && (host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES
                || (host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_PLAYLISTS && selectedPlaylist != SavedMusicStore.NO_PLAYLIST))) {
            long playlistId = host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES ? SavedMusicStore.FAVORITES : selectedPlaylist;
            host.menuUi.menuAction(body, host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES ? UiText.get(R.string.hifi_remove_from_favorites_334c32) : UiText.get(R.string.hifi_remove_from_playlist_8e7a26), () -> {
                dialog.dismiss();
                changeSavedMusic(store -> store.remove(playlistId, uri));
            });
        }
        if (index >= 0) {
            if (index > 0) host.menuUi.menuAction(body, UiText.get(R.string.hifi_move_up_one_position_65872a), LibraryIconView.MOVE_UP, () -> {
                dialog.dismiss();
                host.playbackScreen.moveQueueTrack(index, index - 1, revision);
            });
            if (index + 1 < size) host.menuUi.menuAction(body, UiText.get(R.string.hifi_move_down_one_position_4f5077), LibraryIconView.CHEVRON_DOWN, () -> {
                dialog.dismiss();
                host.playbackScreen.moveQueueTrack(index, index + 1, revision);
            });
            if (size > 2) host.menuUi.menuAction(body, UiText.get(R.string.hifi_move_to_position_d82310), () -> {
                dialog.dismiss();
                host.playbackScreen.chooseQueuePosition(index, size, revision);
            });
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_remove_from_queue_1063db), LibraryIconView.TRASH, () -> {
                dialog.dismiss();
                if (host.playbackScreen.queueRevisionMatches(revision)) {
                    host.playbackScreen.playerBinder.remove(index, revision).thenAccept(saved -> host.playbackScreen.showQueueEditResult(saved, null));
                }
            });
        }
        LibraryStore.Song indexedTrack = host.libraryScreen.libraryIndex.trackByUri.get(uri);
        if (indexedTrack != null) {
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_open_album_a041aa), LibraryIconView.ALBUM, () -> {
                dialog.dismiss();
                host.libraryScreen.openTrackLocation(uri, 1, indexedTrack, null);
            });
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_open_artist_dec019), LibraryIconView.ARTIST, () -> {
                dialog.dismiss();
                host.libraryScreen.openTrackLocation(uri, 2, indexedTrack, null);
            });
        }
        String folderId = host.libraryScreen.trackFolderId(Uri.parse(uri));
        if (folderId != null) {
            host.menuUi.menuAction(body, UiText.get(R.string.hifi_open_folder_cfbf34), LibraryIconView.FOLDER, () -> {
                dialog.dismiss();
                host.libraryScreen.openTrackLocation(uri, LibraryScreenController.LIBRARY_FOLDERS, indexedTrack, folderId);
            });
        }
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_file_information_b36b5b), LibraryIconView.INFO, () -> {
            dialog.dismiss();
            showTrackFileInfo(Uri.parse(uri), title);
        });
        if (host.navigation.page() == HOME) host.menuUi.menuAction(body, UiText.get(R.string.hifi_cayin_audio_path_597450), LibraryIconView.SETTINGS, () -> {
            dialog.dismiss();
            host.playbackScreen.openPlayerAudioSettings();
        });

        host.menuUi.showMenuSheet(dialog, body);
    }

    void updateFavoriteButton() {
        if (favoriteButton == null) return;
        if (!host.playbackScreen.trackUri.equals(favoriteStateUri)) {
            currentFavorite = !host.playbackScreen.trackUri.isEmpty() && host.savedMusic.contains(SavedMusicStore.FAVORITES, host.playbackScreen.trackUri);
            favoriteStateUri = host.playbackScreen.trackUri;
        }
        int icon = currentFavorite ? R.drawable.player_heart_filled : R.drawable.player_heart_outline;
        if (!Integer.valueOf(icon).equals(favoriteButton.getTag())) {
            favoriteButton.setImageResource(icon);
            favoriteButton.setTag(icon);
        }
        favoriteButton.setContentDescription(currentFavorite ? UiText.get(R.string.hifi_remove_from_favorites_334c32) : UiText.get(R.string.hifi_add_to_favorites_2a6b5f));
        favoriteButton.setSelected(currentFavorite);
        favoriteButton.setEnabled(!host.playbackScreen.trackUri.isEmpty());
    }

    void toggleFavorite() {
        if (host.playbackScreen.trackUri.isEmpty()) return;
        String uri = host.playbackScreen.trackUri;
        String title = host.playbackScreen.trackTitle;
        changeSavedMusic(store -> {
            if (store.contains(SavedMusicStore.FAVORITES, uri)) store.remove(SavedMusicStore.FAVORITES, uri);
            else store.add(SavedMusicStore.FAVORITES, uri, title);
        });
    }

    void changeSavedMusic(java.util.function.Consumer<SavedMusicStore> change) {
        changeSavedMusic(change, () -> { });
    }

    void changeSavedMusic(java.util.function.Consumer<SavedMusicStore> change, Runnable done) {
        host.savedMusic.write(store -> { change.accept(store); return null; }, ignored -> done.run(),
                error -> host.message(UiText.get(R.string.hifi_could_not_save_changes_9225d5)));
    }

    void savedMusicChanged() {
        favoriteStateUri = null;
        updateFavoriteButton();
        if (host.navigation.page() == LIBRARY && (host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_MY || host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES
                || host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_PLAYLISTS)) host.renderPreservingScroll();
    }

    private void choosePlaylist(SavedMusicStore.Track track) {
        if (!host.savedMusic.ready()) { host.savedMusic.whenReady(() -> choosePlaylist(track)); return; }
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_add_to_playlist_e94c4c));
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_create_playlist_7a0943), LibraryIconView.PLAYLIST, () -> {
            dialog.dismiss();
            editPlaylistName(null, track);
        });
        for (SavedMusicStore.Playlist playlist : host.savedMusic.playlists()) {
            host.menuUi.menuAction(body, playlist.name, () -> {
                dialog.dismiss();
                host.savedMusic.write(store -> store.add(playlist.id, track.uri, track.title), added ->
                        host.message(added ? UiText.get(R.string.hifi_added_to_2152aa) + playlist.name + UiText.get(R.string.hifi_close_quote)
                                : UiText.get(R.string.hifi_track_already_in_241086) + playlist.name + UiText.get(R.string.hifi_close_quote)),
                        error -> host.message(UiText.get(R.string.hifi_could_not_save_changes_9225d5)));
            });
        }

        host.menuUi.showMenuSheet(dialog, body);
    }

    private void editPlaylistName(SavedMusicStore.Playlist playlist, SavedMusicStore.Track firstTrack) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(playlist == null ? UiText.get(R.string.hifi_new_playlist_38aa13) : UiText.get(R.string.hifi_rename_playlist_c26218));
        EditText name = new EditText(host);
        name.setSingleLine(true);
        name.setTextColor(host.palette.text);
        name.setHintTextColor(host.palette.muted);
        name.setHint(UiText.get(R.string.hifi_playlist_name_717012));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        if (playlist != null) name.setText(playlist.name);
        host.menuUi.addMenuInput(body, name);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_save_b4d30c), () -> {
            String entered = name.getText().toString().trim();
            if (entered.isEmpty()) {
                name.setError(UiText.get(R.string.hifi_enter_a_name_bce24a));
                return;
            }
            host.savedMusic.write(store -> {
                if (playlist == null) store.create(entered, firstTrack);
                else store.rename(playlist.id, entered);
                return null;
            }, ignored -> {
                dialog.dismiss();
                if (firstTrack != null) host.message(UiText.get(R.string.hifi_added_to_2152aa) + entered + UiText.get(R.string.hifi_close_quote));
            }, error -> {
                if (error instanceof android.database.sqlite.SQLiteConstraintException)
                    name.setError(UiText.get(R.string.hifi_a_playlist_with_this_name_already_exists_541f8f));
                else host.message(UiText.get(R.string.hifi_could_not_save_playlist_0f4416));
            });
        });

        host.menuUi.showMenuSheet(dialog, body);
    }

    void showSavedMusic() {
        if (!host.savedMusic.ready()) {
            host.backHeader(UiText.get(R.string.hifi_library_0a20dd));
            host.addText(host.content, UiText.get(R.string.hifi_loading_list_f77d38), 13, host.palette.muted, false, 4, 12);
            return;
        }
        boolean favorites = host.libraryScreen.libraryMode == LibraryScreenController.LIBRARY_FAVORITES;
        ArrayList<SavedMusicStore.Playlist> playlists = host.savedMusic.playlists();
        SavedMusicStore.Playlist current = null;
        if (!favorites && selectedPlaylist != SavedMusicStore.NO_PLAYLIST) {
            for (SavedMusicStore.Playlist item : playlists) {
                if (item.id == selectedPlaylist) { current = item; break; }
            }
        }
        host.backHeader(favorites ? UiText.get(R.string.hifi_favorites_e4c1d0) : current == null ? UiText.get(R.string.hifi_playlists_2efea0) : current.name);
        if (favorites || current == null) host.libraryScreen.showLibraryCategories();
        if (favorites) {
            showSavedTracks(SavedMusicStore.FAVORITES);
        } else if (current != null) {
            SavedMusicStore.Playlist playlist = current;
            host.action(host.content, UiText.get(R.string.hifi_playlist_actions_bac405), () -> showPlaylistActions(playlist), false, -1, 0);
            showSavedTracks(playlist.id);
        } else {
            PlaylistListContent list = new PlaylistListContent(host, host.palette, playlists,
                    () -> editPlaylistName(null, null), item -> {
                        selectedPlaylist = item.id;
                        host.libraryScreen.libraryShown = 30;
                        host.render();
                    });
            host.content.addView(list, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    void playlistRow(LinearLayout parent, SavedMusicStore.Playlist playlist, Runnable open) {
        PlaylistListContent.addRow(parent, host.palette, playlist, open);
    }

    private void showPlaylistActions(SavedMusicStore.Playlist playlist) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(playlist.name);
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_rename_194306), LibraryIconView.EDIT, () -> {
            dialog.dismiss();
            editPlaylistName(playlist, null);
        });
        host.menuUi.menuAction(body, UiText.get(R.string.hifi_delete_playlist_1dd775), LibraryIconView.TRASH, () -> {
            dialog.dismiss();
            host.menuUi.confirmMenuAction(UiText.get(R.string.hifi_delete_e5e1e8) + playlist.name + UiText.get(R.string.hifi_close_quote) + "?", UiText.get(R.string.hifi_music_files_will_be_kept_29a886),
                    UiText.get(R.string.hifi_delete_be99b1), () -> changeSavedMusic(store -> store.delete(playlist.id),
                            () -> {
                                if (selectedPlaylist == playlist.id) selectedPlaylist = SavedMusicStore.NO_PLAYLIST;
                            }));
        });

        host.menuUi.showMenuSheet(dialog, body);
    }

    private void showSavedTracks(long playlistId) {
        ArrayList<SavedMusicStore.Track> tracks = host.savedMusic.tracks(playlistId);
        if (tracks.isEmpty()) {
            host.addText(host.content, playlistId == SavedMusicStore.FAVORITES
                            ? UiText.get(R.string.hifi_tap_the_heart_on_the_now_playing_screen_f4d56a) : UiText.get(R.string.hifi_add_a_track_using_the_menu_fbe40c),
                    13, host.palette.muted, false, 14, 0);
            return;
        }
        ArrayList<String> queue = new ArrayList<>(tracks.size());
        for (SavedMusicStore.Track track : tracks) queue.add(track.uri);
        host.libraryScreen.showLibraryActions(host.content, () -> host.playbackScreen.playQueue(queue, 0, 0));
        if (playlistId != SavedMusicStore.FAVORITES && !host.libraryScreen.selectingTracks) {
            host.action(host.content, editingSaved ? UiText.get(R.string.hifi_done_ef05d5) : UiText.get(R.string.hifi_change_order_93f7d7), () -> {
                editingSaved = !editingSaved;
                host.renderPreservingScroll();
            }, false, -1, 0);
        }
        SavedTracksContent list = new SavedTracksContent(host, host.palette, tracks,
                host.libraryScreen.libraryIndex, host.libraryScreen.libraryShown, editingSaved, new SavedTracksContent.Rows() {
                    @Override public View create(LinearLayout parent, LibraryStore.Song song) {
                        return host.libraryScreen.songRow(parent, song);
                    }
                    @Override public void bind(View row, LibraryStore.Song song, Runnable play) {
                        host.libraryScreen.bindTrackRow(row, song, play);
                    }
                    @Override public void reorder(LinearLayout row, int index) {
                        host.attachReorder(row, index, (from, to) -> {
                            host.savedMusic.write(store -> store.move(playlistId, tracks, from, to), moved -> {
                                if (!moved) host.message(UiText.get(R.string.hifi_the_list_has_changed_abfc98));
                            }, error -> host.message(UiText.get(R.string.hifi_could_not_save_order_4aa9e3)));
                        });
                    }
                    @Override public void play(int index) { host.playbackScreen.playQueue(queue, index, 0); }
                    @Override public void more() {
                        host.libraryScreen.libraryShown += 30;
                        int y = host.scrollView.getScrollY();
                        host.render();
                        ScrollView next = host.scrollView;
                        next.post(() -> next.scrollTo(0, y));
                    }
                });
        host.content.addView(list, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showTrackFileInfo(Uri uri, String fallbackTitle) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = host.menuUi.menuSheetBody(UiText.get(R.string.hifi_file_information_b36b5b));
        TextView details = host.addText(body, UiText.get(R.string.hifi_reading_metadata_238120), 13, host.palette.text, false, 0, 8);

        host.menuUi.showMenuSheet(dialog, body);
        host.libraryCoordinator.execute(() -> {
            TrackMetadataStore.Track track = host.libraryCoordinator.track(uri);
            String path = uri.getPath();
            if (DocumentsContract.isDocumentUri(host, uri)) path = DocumentsContract.getDocumentId(uri);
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
                    host.playbackScreen.formatTime((int) Math.min(track.duration, Integer.MAX_VALUE)));
            if (track.bitrate > 0) fileInfoLine(result, UiText.get(R.string.hifi_bitrate_2d4b7f), (track.bitrate / 1000) + UiText.get(R.string.hifi_kbps_a662c5));
            if (track.size >= 0) fileInfoLine(result, UiText.get(R.string.hifi_size_572095),
                    android.text.format.Formatter.formatFileSize(host, track.size));
            fileInfoLine(result, UiText.get(R.string.hifi_location_a70a9f), path);
            host.libraryCoordinator.deliver(() -> { if (dialog.isShowing()) details.setText(result.toString()); });
        });
    }

    private void fileInfoLine(StringBuilder text, String label, String value) {
        if (value == null || value.isEmpty()) return;
        if (text.length() > 0) text.append("\n");
        text.append(label).append(": ").append(value);
    }
}
