package dev.hificontrol.n6launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.Consumer;

/** Collection cover carousel and its browsing gestures. */
final class CollectionCarouselContent {
    enum CoverQuality { FULL, PREVIEW, CACHED }

    interface Actions {
        void addCover(FrameLayout parent, int mode, int index, int size, int offset,
                      float alpha, CoverQuality quality, Consumer<Bitmap> artworkReady);
        void selected(int index);
        void open(int index);
        void applyColors(Bitmap bitmap);
        int accent();
        void scheduleArtwork();
        void prepareCovers(int mode, int index, int direction);
        boolean coverReady(int mode, int index);
        boolean isActive();
        boolean isForeground();
        void dragging(boolean value);
    }

    final LinearLayout stage;
    final FrameLayout carousel;
    private final Context context;
    private final LibraryIndex library;
    private final int mode, count, size, sideSize, offset;
    private final boolean showRecord;
    private final Handler handler;
    private final Actions actions;
    private final TextView title, artist;
    private final FrameLayout sides, covers;
    private final CollectionRecord record;
    private final SeekBar browse;
    private final Selection selection;
    private boolean dragging;
    private boolean settling;
    private int gestureVersion;
    private ValueAnimator deckAnimator;
    private boolean sliderBusy;
    private View previousSide, nextSide;

    CollectionCarouselContent(Context context, LinearLayout parent, LibraryIndex library,
                              int mode, Palette palette, Drawable backdrop, int recordAccent,
                              Handler handler, Actions actions) {
        this.context = context;
        this.library = library;
        this.mode = mode;
        this.handler = handler;
        this.actions = actions;
        this.count = mode == 0 ? library.titleSortedSongs.size()
                : mode == 2 ? library.artistKeys.size() : library.albumKeys.size();
        this.showRecord = mode == 1;
        int available = context.getResources().getDisplayMetrics().widthPixels - dp(40);
        // Keep the cover center and browse bar at the same height in every tab.
        size = Math.min(dp(265), Math.round(available * .72f));
        sideSize = Math.round(size * .77f);
        offset = Math.round(size * (showRecord ? 1.03f : .88f));
        title = addLabel(parent, 21, palette.text, true, 4, 0);
        artist = addLabel(parent, 14, palette.muted, false, 3, 0);
        if (mode == 2) artist.setVisibility(View.INVISIBLE);
        parent.setClipToPadding(false);
        stage = new LinearLayout(context);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setPadding(dp(20), 0, dp(20), dp(20));
        stage.setClipToPadding(false);
        if (backdrop != null) stage.setBackground(backdrop);
        LinearLayout.LayoutParams stageSize = new LinearLayout.LayoutParams(-1, -2);
        stageSize.setMargins(-dp(20), dp(12), -dp(20), 0);
        parent.addView(stage, stageSize);
        carousel = new FrameLayout(context);
        stage.addView(carousel, new LinearLayout.LayoutParams(-1, size));
        sides = new FrameLayout(context);
        carousel.addView(sides, new FrameLayout.LayoutParams(-1, -1));
        record = showRecord ? new CollectionRecord(context, recordAccent) : null;
        if (record != null) {
            int recordSize = Math.round(size * .94f);
            record.setTranslationX(size * .245f);
            carousel.addView(record, new FrameLayout.LayoutParams(recordSize, recordSize, Gravity.CENTER));
        }
        covers = new FrameLayout(context);
        carousel.addView(covers, new FrameLayout.LayoutParams(-1, -1));
        browse = new CollectionSeekBar(context);
        browse.setMax(count - 1);
        browse.setContentDescription(UiText.get(R.string.hifi_collection_position_de39d8));
        LinearLayout.LayoutParams browseSize = new LinearLayout.LayoutParams(-1, dp(46));
        // The capsule outline aligns with the floating mini-player's 15dp edges.
        // Stage padding is 20dp; the stroked capsule adds a 2.5dp inner inset.
        browseSize.setMargins(-dp(7.5f), dp(8), -dp(7.5f), 0);
        stage.addView(browse, browseSize);
        selection = new Selection();
        browse.setOnSeekBarChangeListener(selection);
        carousel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) {
                handler.removeCallbacks(selection.drawPreview);
                handler.removeCallbacks(selection.expirePreview);
                ++gestureVersion;
                if (deckAnimator != null) deckAnimator.cancel();
                deckAnimator = null;
                settling = dragging = sliderBusy = false;
                selection.tracking = selection.returning = false;
                if (actions.isActive()) actions.dragging(false);
            }
        });
        carousel.setClipChildren(false);
        covers.setClipChildren(false);
        carousel.setContentDescription(mode == 0 ? UiText.get(R.string.hifi_play_track_2922b4)
                : mode == 2 ? UiText.get(R.string.hifi_open_artist_dec019) : UiText.get(R.string.hifi_open_album_a041aa));
        carousel.setOnClickListener(v -> actions.open(browse.getProgress()));
        addSwipe(carousel, direction -> select(browse.getProgress() + direction), x -> {
            float relative = x - carousel.getWidth() / 2f;
            float left = -size / 2f - (showRecord ? dp(17) : 0);
            float right = size * (showRecord ? .715f : .5f);
            if (relative < left) select(browse.getProgress() - 1);
            else if (relative > right) select(browse.getProgress() + 1);
            else carousel.performClick();
        });
    }

    void select(int index) {
        if (!dragging && !settling) selection.show(index, false);
    }

    void artworkReady() {
        if (!actions.isActive() || settling) return;
        selection.refreshSides();
        if (sliderBusy && selection.waitingForArtwork) selection.requestPreview();
    }

    private View addSide(int index, int x, Consumer<Bitmap> ready) {
        actions.addCover(sides, mode, index, sideSize, x, .58f, CoverQuality.CACHED, ready);
        return sides.getChildAt(sides.getChildCount() - 1);
    }

    private TextView addLabel(LinearLayout parent, int sp, int color, boolean bold,
                              int top, int bottom) {
        TextView label = new TextView(context);
        label.setTextSize(sp);
        label.setTextColor(color);
        if (bold) label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setMinHeight(dp(sp == 21 ? 34 : 24));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(label, params);
        return label;
    }

    private final class Selection implements SeekBar.OnSeekBarChangeListener {
        private int displayedIndex = -1;
        private int pendingIndex;
        private boolean showingPreview, previewDeckDirty;
        private boolean tracking, returning, waitingForArtwork;
        private int motionTarget;
        private long lastPreviewAt;
        private final Runnable drawPreview = () -> {
            if (!sliderBusy) return;
            if (!carousel.isAttachedToWindow() || !actions.isActive() || !actions.isForeground()) {
                finishSlider();
                return;
            }
            advanceSlider();
        };

        private final Runnable expirePreview = () -> {
            if (!waitingForArtwork || tracking || !sliderBusy) return;
            // A broken provider must not leave the collection permanently busy.
            pendingIndex = displayedIndex;
            finishSlider();
        };

        void show(int index, boolean preview) { show(index, preview, null); }

        private void show(int index, boolean preview, View incoming) {
            if (index < 0 || index >= count || (index == displayedIndex && preview == showingPreview && !previewDeckDirty)) return;
            displayedIndex = index;
            showingPreview = preview;
            previewDeckDirty = false;
            LibraryStore.Song song = song(index);
            String heading = mode == 0 ? song.title : mode == 2 ? library.artistKeys.get(index) : song.album;
            String detail = mode == 0 ? song.artist + " · " + song.album
                    : mode == 2 ? "" : song.artist;
            actions.selected(index);
            if (!preview) browse.setProgress(index);
            setText(title, heading);
            setText(artist, detail);
            if (incoming != null) sides.removeView(incoming);
            covers.removeAllViews();
            sides.removeAllViews();
            previousSide = nextSide = null;
            refreshSides();
            if (incoming != null) {
                // Keep the actual incoming view and its in-flight image request.
                // Keep its layout size too: artist collages have fixed inner tiles.
                incoming.setTranslationX(showRecord ? -dp(17) : 0);
                incoming.setScaleX(size / (float) sideSize);
                incoming.setScaleY(size / (float) sideSize);
                incoming.setAlpha(1);
                incoming.setElevation(dp(5));
                covers.addView(incoming, new FrameLayout.LayoutParams(sideSize, sideSize, Gravity.CENTER));
            } else {
                actions.addCover(covers, mode, index, size, showRecord ? -dp(17) : 0, 1f,
                        preview ? CoverQuality.PREVIEW : CoverQuality.FULL, bitmap -> {
                            if (!actions.isActive() || displayedIndex != index || showingPreview != preview
                                    || (preview && bitmap == null)) return;
                            actions.applyColors(bitmap);
                            if (record != null) record.setLabelColor(actions.accent());
                        });
            }
            if (!sliderBusy) actions.prepareCovers(mode, index, 0);
            carousel.post(actions::scheduleArtwork);
        }

        private void refreshSides() {
            int index = displayedIndex;
            if (index < 0) return;
            if (previousSide == null && index > 0 && actions.coverReady(mode, index - 1))
                previousSide = addSide(index - 1, -offset, null);
            if (nextSide == null && index + 1 < count && actions.coverReady(mode, index + 1))
                nextSide = addSide(index + 1, offset, null);
        }

        private void requestPreview() {
            if (!handler.hasCallbacks(drawPreview)) {
                long remaining = 72 - (SystemClock.uptimeMillis() - lastPreviewAt);
                handler.postDelayed(drawPreview, Math.max(0, remaining));
            }
        }

        private void advanceSlider() {
            if (settling) return;
            if (pendingIndex == displayedIndex) {
                if (!tracking) finishSlider();
                return;
            }
            int target = pendingIndex;
            if (target < 0 || target >= count) return;
            int direction = Integer.compare(target, displayedIndex);
            actions.prepareCovers(mode, target, direction);
            if (!actions.coverReady(mode, target)) {
                waitingForArtwork = true;
                if (!tracking && !handler.hasCallbacks(expirePreview)) handler.postDelayed(expirePreview, 3000);
                return;
            }
            waitingForArtwork = false;
            handler.removeCallbacks(expirePreview);
            motionTarget = target;
            lastPreviewAt = SystemClock.uptimeMillis();
            // A large slider jump is one visual transition to the newest target,
            // not thousands of queued single-album animations.
            previewDeckDirty = true;
            sides.removeAllViews();
            Bitmap[] incomingArtwork = {null};
            Consumer<Bitmap> incomingReady = bitmap -> {
                incomingArtwork[0] = bitmap;
                if (bitmap == null || !actions.isActive() || displayedIndex != target || !showingPreview) return;
                actions.applyColors(bitmap);
                if (record != null) record.setLabelColor(actions.accent());
            };
            previousSide = nextSide = null;
            if (displayedIndex > 0 && (direction < 0 || actions.coverReady(mode, displayedIndex - 1)))
                previousSide = addSide(direction < 0 ? target : displayedIndex - 1, -offset,
                        direction < 0 ? incomingReady : null);
            if (displayedIndex + 1 < count && (direction > 0 || actions.coverReady(mode, displayedIndex + 1)))
                nextSide = addSide(direction > 0 ? target : displayedIndex + 1, offset,
                        direction > 0 ? incomingReady : null);
            View incoming = direction < 0 ? previousSide : nextSide;
            carousel.post(actions::scheduleArtwork);
            animateCovers(-direction * offset, 96, () -> {
                moveCovers(0);
                settling = false;
                if (!actions.isActive()) { finishSlider(); return; }
                show(target, true, incoming);
                if (incomingArtwork[0] != null) incomingReady.accept(incomingArtwork[0]);
                if (pendingIndex != displayedIndex) requestPreview();
                else if (!tracking) finishSlider();
            });
        }

        private void returnToSelection() {
            if (returning) return;
            returning = true;
            animateCovers(0, 96, () -> {
                moveCovers(0);
                settling = returning = false;
                requestPreview();
            });
        }

        private void finishSlider() {
            handler.removeCallbacks(drawPreview);
            handler.removeCallbacks(expirePreview);
            waitingForArtwork = false;
            ++gestureVersion;
            if (deckAnimator != null) deckAnimator.cancel();
            deckAnimator = null;
            moveCovers(0);
            settling = dragging = sliderBusy = tracking = returning = false;
            if (!actions.isActive()) return;
            View retained = pendingIndex == displayedIndex && showingPreview && covers.getChildCount() == 1
                    ? covers.getChildAt(0) : null;
            show(pendingIndex, false, retained);
            actions.dragging(false);
            actions.scheduleArtwork();
        }

        @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            if (!fromUser) return;
            if (!sliderBusy) { show(value, false); return; }
            pendingIndex = value;
            int direction = Integer.compare(value, displayedIndex);
            actions.prepareCovers(mode, value, direction);
            if (settling && !returning && direction != Integer.compare(motionTarget, displayedIndex)) {
                returnToSelection();
            } else if (!settling) requestPreview();
        }
        @Override public void onStartTrackingTouch(SeekBar bar) {
            handler.removeCallbacks(expirePreview);
            tracking = sliderBusy = dragging = true;
            actions.dragging(true);
            pendingIndex = bar.getProgress();
            lastPreviewAt = 0;
            if (settling) returnToSelection();
        }
        @Override public void onStopTrackingTouch(SeekBar bar) {
            tracking = false;
            pendingIndex = bar.getProgress();
            handler.removeCallbacks(drawPreview);
            if (!settling) advanceSlider();
        }
    }

    private LibraryStore.Song song(int index) {
        if (mode == 0) return library.titleSortedSongs.get(index);
        if (mode == 2) return library.artistCovers.get(library.artistKeys.get(index)).get(0);
        return library.albums.get(library.albumKeys.get(index)).get(0);
    }

    private void addSwipe(View view, java.util.function.IntConsumer onSwipe,
                          java.util.function.IntConsumer onTap) {
        int[] tapX = {-1};
        view.setOnClickListener(target -> onTap.accept(tapX[0] >= 0 ? tapX[0] : target.getWidth() / 2));
        float[] start = new float[2];
        boolean[] horizontal = new boolean[1];
        boolean[] ignoreTouch = new boolean[1];
        view.setOnTouchListener((target, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) ignoreTouch[0] = settling || sliderBusy;
            if (ignoreTouch[0]) return true;
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    if (settling) return true;
                    start[0] = event.getX();
                    start[1] = event.getY();
                    horizontal[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (settling) return true;
                    float moveX = event.getX() - start[0];
                    float moveY = event.getY() - start[1];
                    if (!horizontal[0] && Math.abs(moveX) > dp(12) && Math.abs(moveX) > Math.abs(moveY)) {
                        horizontal[0] = true;
                        dragging = true;
                        actions.dragging(true);
                        target.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (horizontal[0]) {
                        int index = browse.getProgress();
                        boolean edge = moveX > 0 && index == 0 || moveX < 0 && index == count - 1;
                        moveCovers(edge ? moveX * .25f : moveX);
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                    if (horizontal[0]) settleCovers(0);
                    ignoreTouch[0] = true;
                    target.getParent().requestDisallowInterceptTouchEvent(false);
                    horizontal[0] = false;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (settling) return true;
                    float dx = event.getX() - start[0];
                    float dy = event.getY() - start[1];
                    target.getParent().requestDisallowInterceptTouchEvent(false);
                    if (horizontal[0]) {
                        int direction = Math.abs(dx) > size * .22f ? (dx < 0 ? 1 : -1) : 0;
                        int next = browse.getProgress() + direction;
                        if (next < 0 || next >= count) direction = 0;
                        settleCovers(direction);
                    } else if (Math.abs(dx) < dp(12) && Math.abs(dy) < dp(12)) {
                        tapX[0] = Math.round(event.getX());
                        try { target.performClick(); } finally { tapX[0] = -1; }
                    }
                    horizontal[0] = false;
                    return true;
                default: return true;
            }
        });
    }

    private void moveCovers(float dx) {
        covers.setTranslationX(dx);
        sides.setTranslationX(dx);
        moveIncoming(dx);
        if (record != null) {
            float exposed = Math.max(0, 1 - Math.abs(dx) / Math.max(1, size));
            record.setTranslationX(dx + size * .245f * exposed);
            record.setAlpha(.55f + .45f * exposed);
        }
    }

    private void moveIncoming(float dx) {
        float fraction = Math.min(1, Math.abs(dx) / Math.max(1, offset));
        for (int i = 0; i < sides.getChildCount(); i++) {
            View cover = sides.getChildAt(i);
            boolean previous = cover == previousSide;
            boolean incoming = dx > 0 ? previous : dx < 0 && !previous;
            float amount = incoming ? fraction : 0;
            float scale = 1 + (size / (float) sideSize - 1) * amount;
            float x = (previous ? -offset : offset) - (showRecord ? dp(17) * amount : 0);
            float alpha = .58f + .42f * amount;
            cover.setTranslationX(x);
            cover.setScaleX(scale);
            cover.setScaleY(scale);
            cover.setAlpha(alpha);
        }
    }

    /** The same geometry drives finger drags, slider previews and release settling. */
    private void animateCovers(float target, long duration, Runnable complete) {
        int version = ++gestureVersion;
        if (deckAnimator != null) deckAnimator.cancel();
        settling = true;
        ValueAnimator animator = ValueAnimator.ofFloat(covers.getTranslationX(), target);
        deckAnimator = animator;
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(value -> {
            if (version == gestureVersion) moveCovers((Float) value.getAnimatedValue());
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (cancelled || version != gestureVersion) return;
                deckAnimator = null;
                complete.run();
            }
        });
        animator.start();
    }

    private void settleCovers(int direction) {
        int targetIndex = browse.getProgress() + direction;
        animateCovers(direction == 0 ? 0 : -direction * offset, 160, () -> {
            moveCovers(0);
            dragging = settling = false;
            if (!actions.isActive()) return;
            actions.dragging(false);
            if (direction != 0) selection.show(targetIndex, false);
            actions.scheduleArtwork();
        });
    }

    private void setText(TextView label, String value) {
        if (!value.contentEquals(label.getText())) label.setText(value);
    }

    private int dp(float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }
}
