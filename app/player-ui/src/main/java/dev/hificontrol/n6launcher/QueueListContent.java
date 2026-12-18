package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/** Queue rows and recycling. Playback and artwork requests stay in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class QueueListContent extends ListView {
    interface Actions {
        TextView newQualityBadge();
        void bindQuality(TextView badge, LibraryStore.Song song);
        void bindCover(ImageView image, LibraryStore.Song song);
        void openMenu(String uri, String title, int index, int size, long revision);
        void move(int from, int to, long revision);
        void play(int index, long revision);
        void artworkChanged();
    }

    private final Palette palette;
    private List<String> items;
    private LibraryIndex library;
    private long revision;
    private int currentIndex;
    private boolean editing;
    private final Actions actions;
    private final int scrollPosition, scrollOffset;

    QueueListContent(Context context, Palette palette, List<String> initialItems,
                     LibraryIndex library, long revision, int currentIndex,
                     boolean editing, int scrollPosition, int scrollOffset, Actions actions) {
        super(context);
        this.palette = palette;
        items = initialItems;
        this.library = library;
        this.revision = revision;
        this.currentIndex = currentIndex;
        this.editing = editing;
        this.actions = actions;
        this.scrollPosition = scrollPosition;
        this.scrollOffset = scrollOffset;
        setPadding(dp(20), dp(7), dp(20), dp(7));
        setClipToPadding(false);
        setDivider(new ColorDrawable(palette.line));
        setDividerHeight(dp(1));
        setCacheColorHint(palette.background);
        setSelector(new ColorDrawable(0x00000000));
        setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View unused, ViewGroup parent) {
                String uri = items.get(position);
                LibraryStore.Song song = library.trackByUri.get(uri);
                String title = song == null ? LibraryStore.fallbackTitle(Uri.parse(uri)) : song.title;
                Row holder = unused != null && unused.getTag() instanceof Row
                        ? (Row) unused.getTag() : createRow();
                bind(holder, position, song, title, uri);
                return holder.row;
            }
        });
        setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {
                actions.artworkChanged();
            }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                actions.artworkChanged();
            }
        });
    }

    void scrollToCurrent() {
        if (currentIndex >= 0 && currentIndex < items.size()) {
            setSelectionFromTop(currentIndex, getPaddingTop());
            post(actions::artworkChanged);
        }
    }

    void restorePosition() {
        if (scrollPosition >= 0 && !items.isEmpty())
            setSelectionFromTop(Math.min(scrollPosition, items.size() - 1), scrollOffset);
        else setSelection(Math.max(0, currentIndex - 4));
        post(actions::artworkChanged);
    }

    void replaceLibrary(LibraryIndex library) {
        this.library = library;
        refreshRows();
    }

    void replaceItems(List<String> newItems, long newRevision, int newIndex) {
        items = newItems;
        revision = newRevision;
        currentIndex = newIndex;
        refreshRows();
    }

    void setEditing(boolean editing) {
        if (this.editing == editing) return;
        this.editing = editing;
        refreshRows();
    }

    private void refreshRows() {
        int first = getFirstVisiblePosition();
        int offset = scrollOffset();
        ((BaseAdapter) getAdapter()).notifyDataSetChanged();
        if (!items.isEmpty()) setSelectionFromTop(Math.min(first, items.size() - 1), offset);
        post(actions::artworkChanged);
    }

    int scrollOffset() {
        View row = getChildAt(0);
        return row == null ? 0 : row.getTop() - getPaddingTop();
    }

    void setCurrentIndex(int index) {
        if (index == currentIndex) return;
        int previous = currentIndex;
        currentIndex = index;
        updateVisibleHighlight(previous, false);
        updateVisibleHighlight(index, true);
    }

    private void updateVisibleHighlight(int index, boolean current) {
        int childIndex = index - getFirstVisiblePosition();
        View child = childIndex >= 0 ? getChildAt(childIndex) : null;
        if (child != null && child.getTag() instanceof Row holder && holder.index == index) {
            setHighlighted(holder, current);
        }
    }

    long revision() { return revision; }

    private Row createRow() {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(5), dp(7), dp(5));
        row.setLayoutParams(new AbsListView.LayoutParams(-1, dp(62)));
        TextView number = text("", 11, palette.muted);
        number.setGravity(Gravity.CENTER);
        row.addView(number, new LinearLayout.LayoutParams(dp(27), -1));
        FrameLayout coverFrame = new FrameLayout(context);
        coverFrame.setBackground(rounded(palette.panel, 5));
        coverFrame.setClipToOutline(true);
        ImageView cover = new ImageView(context);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AlbumArtwork.show(cover, null);
        coverFrame.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        row.addView(coverFrame, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(10), 0, dp(4), 0);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = text("", 13, palette.text);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleSize = new LinearLayout.LayoutParams(-2, -2);
        titleSize.bottomMargin = dp(2);
        labels.addView(title, titleSize);
        TextView detail = text("", 11, palette.muted);
        detail.setSingleLine(true);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(detail);
        TextView quality = actions.newQualityBadge();
        row.addView(quality, new LinearLayout.LayoutParams(dp(32), dp(22)));
        TextView menu = text("⋮", 22, Palette.ICON);
        menu.setGravity(Gravity.CENTER);
        menu.setContentDescription(UiText.get(R.string.hifi_track_actions_f37454));
        menu.setFocusable(false);
        row.addView(menu, new LinearLayout.LayoutParams(dp(42), dp(44)));
        TextView handle = text("≡", 23, Palette.ICON);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription(UiText.get(R.string.hifi_move_af45ec));
        row.addView(handle, new LinearLayout.LayoutParams(dp(38), dp(46)));
        Row holder = new Row(row, number, title, detail, quality, menu, handle, cover);
        row.setTag(holder);
        return holder;
    }

    private void bind(Row holder, int index, LibraryStore.Song song, String fallback, String uri) {
        holder.index = index;
        setHighlighted(holder, index == currentIndex);
        holder.row.setAlpha(1f);
        holder.number.setText(String.format(Locale.getDefault(), "%d", index + 1));
        holder.title.setText(song == null ? fallback : song.title);
        holder.detail.setText(song == null ? "" : UiText.metadataLabel(song.artist));
        actions.bindQuality(holder.quality, song);
        actions.bindCover(holder.cover, song);
        long rowRevision = revision;
        int rowCount = items.size();
        holder.menu.setContentDescription(UiText.get(R.string.hifi_track_actions_f1af62) + fallback);
        holder.menu.setOnClickListener(v -> actions.openMenu(uri, fallback, index, rowCount, rowRevision));
        holder.row.setOnLongClickListener(v -> {
            actions.openMenu(uri, fallback, index, rowCount, rowRevision);
            return true;
        });
        holder.handle.setVisibility(editing ? View.VISIBLE : View.GONE);
        if (editing) {
            holder.row.setOnClickListener(null);
            attachReorder(holder.row, holder.handle, index, rowRevision);
        } else {
            holder.handle.setOnLongClickListener(null);
            holder.row.setOnDragListener(null);
            holder.row.setOnClickListener(v -> actions.play(index, rowRevision));
        }
    }

    private void setHighlighted(Row holder, boolean current) {
        holder.row.setBackground(current ? PlaybackDeck.selectedKey(palette, dp(7)) : null);
        holder.number.setTextColor(current ? palette.accent : palette.muted);
        holder.title.setTextColor(current ? palette.accent : palette.text);
        Typeface style = current ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        holder.number.setTypeface(style);
        holder.title.setTypeface(style);
    }

    private void attachReorder(View row, View handle, int index, long rowRevision) {
        handle.setOnLongClickListener(v -> row.startDragAndDrop(null,
                new View.DragShadowBuilder(row), new DraggedRow(index, rowRevision), 0));
        row.setOnDragListener((view, event) -> {
            if (!(event.getLocalState() instanceof DraggedRow from)) return false;
            if (event.getAction() == DragEvent.ACTION_DRAG_ENTERED) view.setAlpha(.68f);
            if (event.getAction() == DragEvent.ACTION_DRAG_EXITED
                    || event.getAction() == DragEvent.ACTION_DRAG_ENDED) view.setAlpha(1f);
            if (event.getAction() == DragEvent.ACTION_DROP) {
                view.setAlpha(1f);
                if (from.revision() == rowRevision && from.index() != index) {
                    actions.move(from.index(), index, rowRevision);
                }
            }
            return true;
        });
    }

    private TextView text(String text, int sp, int color) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(sp);
        label.setTextColor(color);
        return label;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }

    private record DraggedRow(int index, long revision) { }

    private static final class Row {
        int index;
        final LinearLayout row;
        final TextView number, title, detail, quality, menu, handle;
        final ImageView cover;
        Row(LinearLayout row, TextView number, TextView title, TextView detail,
            TextView quality, TextView menu, TextView handle, ImageView cover) {
            this.row = row;
            this.number = number;
            this.title = title;
            this.detail = detail;
            this.quality = quality;
            this.menu = menu;
            this.handle = handle;
            this.cover = cover;
        }
    }
}
