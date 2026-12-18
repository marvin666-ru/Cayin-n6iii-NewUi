package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Folder-browser toolbar and visible rows. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class FolderBrowserContent extends LinearLayout {
    private TextView scanStatus;

    void updateScanProgress(int count) {
        if (scanStatus == null) return;
        String text = UiText.get(R.string.hifi_scanning_0b7b69) + UiText.files(count);
        if (!TextUtils.equals(scanStatus.getText(), text)) scanStatus.setText(text);
    }

    FolderBrowserContent(Context context, Palette palette, boolean atRoot,
                         List<FileEntry> entries, int requestedVisible, String revealedUri,
                         boolean scanning, int scanProgress, String scanError,
                         Runnable showActions, Consumer<FileEntry> openFolder,
                         BiConsumer<LinearLayout, FileEntry> showTrack,
                         Runnable showMore) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        if (atRoot) {
            LinearLayout toolbar = new LinearLayout(context);
            toolbar.setOrientation(HORIZONTAL);
            toolbar.setGravity(Gravity.CENTER_VERTICAL);
            addView(toolbar, new LayoutParams(-1, dp(48)));
            TextView count = new TextView(context);
            count.setText(UiText.format(R.string.hifi_folder_contents_573729, entries.size()));
            count.setTextSize(12);
            count.setTextColor(palette.muted);
            toolbar.addView(count, new LayoutParams(0, -2, 1));
            FrameLayout options = new FrameLayout(context);
            LibraryIconView icon = new LibraryIconView(context, LibraryIconView.OPTIONS, Palette.ICON);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            options.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            options.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
            toolbar.addView(options, new LayoutParams(dp(48), dp(48)));
            options.setContentDescription(UiText.get(R.string.hifi_music_folder_actions_2f792b));
            options.setFocusable(true);
            options.setOnClickListener(v -> showActions.run());
            if (scanning) {
                scanStatus = ui.addText(this, "", 12, palette.muted, false, 0, 8);
                updateScanProgress(scanProgress);
            }
            if (!scanError.isEmpty()) ui.addText(this, scanError, 12, 0xffe38f85, false, 0, 8);
        } else ui.addText(this, UiText.format(R.string.hifi_folder_contents_573729, entries.size()),
                12, palette.muted, false, 8, 12);
        if (entries.isEmpty()) ui.addText(this, UiText.get(R.string.hifi_no_accessible_audio_files_in_this_folder_523de3),
                13, palette.muted, false, 10, 0);
        int visible = Math.min(requestedVisible, entries.size());
        if (revealedUri != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (revealedUri.equals(entries.get(i).uri.toString())) {
                    visible = Math.max(visible, i + 1);
                    break;
                }
            }
        }
        for (int i = 0; i < visible; i++) {
            FileEntry entry = entries.get(i);
            if (entry.folder) folderRow(palette, entry, openFolder);
            else showTrack.accept(this, entry);
        }
        if (visible < entries.size()) {
            TextView more = new TextView(context);
            more.setText(UiText.format(R.string.hifi_show_more_2b95a0, entries.size() - visible));
            more.setTextSize(13);
            more.setTextColor(palette.text);
            more.setTypeface(null, android.graphics.Typeface.BOLD);
            more.setGravity(Gravity.CENTER);
            GradientDrawable background = new GradientDrawable();
            background.setColor(palette.panel);
            background.setCornerRadius(dp(8));
            more.setBackground(background);
            LayoutParams size = new LayoutParams(-1, dp(48));
            size.topMargin = dp(5);
            size.rightMargin = dp(6);
            addView(more, size);
            more.setOnClickListener(v -> showMore.run());
        }
    }

    private void folderRow(Palette palette, FileEntry entry, Consumer<FileEntry> openFolder) {
        LinearLayout item = new LinearLayout(getContext());
        item.setOrientation(HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(8), dp(7), dp(8), dp(7));
        LayerDrawable divider = new LayerDrawable(new Drawable[]{new ColorDrawable(palette.line)});
        divider.setLayerHeight(0, dp(1));
        divider.setLayerGravity(0, Gravity.FILL_HORIZONTAL | Gravity.BOTTOM);
        item.setBackground(divider);
        LayoutParams spacing = new LayoutParams(-1, -2);
        spacing.bottomMargin = dp(6);
        addView(item, spacing);
        FrameLayout thumbnail = new FrameLayout(getContext());
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(palette.background);
        surface.setCornerRadius(dp(8));
        thumbnail.setBackground(surface);
        item.addView(thumbnail, new LayoutParams(dp(54), dp(54)));
        thumbnail.addView(new LibraryIconView(getContext(), LibraryIconView.FOLDER, Palette.ICON),
                new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        TextView label = new TextView(getContext());
        label.setText(entry.name);
        label.setTextSize(14);
        label.setTextColor(palette.text);
        label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams labelSize = new LayoutParams(0, -2, 1);
        labelSize.setMargins(dp(11), 0, dp(8), 0);
        item.addView(label, labelSize);
        item.addView(new LibraryIconView(getContext(), LibraryIconView.CHEVRON_RIGHT, Palette.ICON),
                new LayoutParams(dp(20), dp(20)));
        item.setOnClickListener(v -> openFolder.accept(entry));
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
