package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Owns queue UI/edit state; playback and the authoritative queue stay in PlayerService. */
final class QueueScreenController {
    record State(int size, int index, long revision, Bitmap artwork, String title, String artist) { }
    interface PlaybackAccess {
        PlayerService.LocalBinder binder();
        State queueState();
    }
    private final MainActivity host;
    private final PlaybackAccess playback;
    View queueEditButton;
    boolean editingQueue;
    QueueListContent queueList;
    QueueHeaderContent queueHeader;
    int queueScrollPosition = -1, queueScrollOffset;

    QueueScreenController(MainActivity host, PlaybackAccess playback) {
        this.host = host;
        this.playback = playback;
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

    void openQueue() {
        editingQueue = false;
        queueScrollPosition = -1;
        queueScrollOffset = 0;
        host.navigation.show(QUEUE);
        host.render();
    }

    void showQueue() {
        State state = playback.queueState();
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
        if (playback.binder() == null) {
            host.addText(host.content, UiText.get(R.string.hifi_loading_list_f77d38), 13, host.palette.muted, false, 4, 0);
            return;
        }
        ArrayList<String> items = playback.binder().queueSnapshot();
        long revision = playback.binder().queueRevision();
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
                revision, state.index(), editingQueue, queueScrollPosition, queueScrollOffset,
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

    void refreshQueueLibrary() {
        if (queueList != null) queueList.replaceLibrary(host.libraryScreen.libraryIndex);
    }

    void updateQueue() {
        State state = playback.queueState();
        if (playback.binder() == null || playback.binder().queueRevision() != state.revision()) return;
        if (queueList == null || state.size() == 0) {
            if (queueList != null || state.size() > 0) host.render();
            return;
        }
        if (queueList.revision() != state.revision()) {
            queueList.replaceItems(playback.binder().queueSnapshot(), state.revision(), state.index());
        } else {
            queueList.setCurrentIndex(state.index());
        }
        updateQueueHeader();
    }

    private void updateQueueHeader() {
        State state = playback.queueState();
        queueHeader.update(state.artwork(), state.title(), state.artist(), queueList.getCount(), state.index());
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
        if (playback.binder() == null) {
            host.message(UiText.get(R.string.hifi_please_wait_the_player_is_starting_c66e4e));
            return;
        }
        host.startService(new Intent(host, PlayerService.class));
        playback.binder().enqueue(uri, next).thenAccept(saved ->
                showQueueEditResult(saved, next ? UiText.get(R.string.hifi_added_to_play_next_4f5d66) : UiText.get(R.string.hifi_added_to_end_of_queue_faead3)));
    }

    void showQueueEditResult(boolean saved, String confirmation) {
        if (host.isFinishing() || host.isDestroyed()) return;
        if (!saved) host.message(UiText.get(R.string.hifi_could_not_save_queue_01b0f4));
        else if (confirmation != null) host.message(confirmation);
    }

    boolean queueRevisionMatches(long revision) {
        if (playback.binder() != null && playback.binder().queueRevision() == revision) return true;
        host.message(UiText.get(R.string.hifi_queue_changed_open_the_track_menu_again_49b647));
        return false;
    }

    void removeQueueTrack(int index, long revision) {
        if (queueRevisionMatches(revision)) {
            playback.binder().remove(index, revision).thenAccept(saved -> showQueueEditResult(saved, null));
        }
    }

    void moveQueueTrack(int from, int to, long revision) {
        if (queueRevisionMatches(revision)) {
            playback.binder().move(from, to, revision).thenAccept(saved -> showQueueEditResult(saved, null));
        }
    }

    void chooseQueuePosition(int index, int size, long revision) {
        EditText position = new EditText(host);
        position.setInputType(InputType.TYPE_CLASS_NUMBER);
        position.setSingleLine(true);
        position.setHint(UiText.format(R.string.hifi_from_1_to_32cf10, size));
        position.setText(UiText.number(index + 1));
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
        if (playback.binder() == null || !playback.binder().playQueueIndex(index, revision)) {
            host.message(UiText.get(R.string.hifi_queue_changed_open_the_track_list_again_76d14a));
            return;
        }
        host.startService(new Intent(host, PlayerService.class));
        host.navigation.show(HOME);
        host.render();
    }

}
