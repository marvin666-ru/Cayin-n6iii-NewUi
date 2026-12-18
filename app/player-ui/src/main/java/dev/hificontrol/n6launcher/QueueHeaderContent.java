package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Current-track summary and edit control above the queue. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class QueueHeaderContent extends LinearLayout {
    private final TextView titleView, artistView, summary, edit;
    private final ImageView artwork;
    private Bitmap shownCover;

    QueueHeaderContent(Context context, Palette palette, Runnable scrollToCurrent) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        LinearLayout current = new LinearLayout(context);
        current.setOrientation(HORIZONTAL);
        current.setGravity(Gravity.CENTER_VERTICAL);
        current.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(palette.panel);
        surface.setCornerRadius(dp(10));
        current.setBackground(surface);
        addView(current, new LayoutParams(-1, -2));
        artwork = new ImageView(context);
        AlbumArtwork.show(artwork, null);
        artwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        current.addView(artwork, new LayoutParams(dp(48), dp(48)));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        labels.setPadding(dp(10), 0, 0, 0);
        current.addView(labels, new LayoutParams(0, -2, 1));
        titleView = ui.addText(labels, "", 15, palette.text, true, 0, 2);
        titleView.setSingleLine(true);
        artistView = ui.addText(labels, "", 12, palette.muted, false, 0, 2);
        artistView.setSingleLine(true);
        summary = ui.addText(labels, "", 11, palette.muted, false, 0, 0);
        edit = new TextView(context);
        edit.setText(UiText.get(R.string.hifi_go_to_current_2317bc));
        edit.setTextSize(13);
        edit.setTextColor(palette.accent);
        edit.setTypeface(null, android.graphics.Typeface.BOLD);
        edit.setGravity(Gravity.CENTER);
        GradientDrawable button = new GradientDrawable();
        button.setColor(0xff3b2e26);
        button.setCornerRadius(dp(8));
        edit.setBackground(button);
        LayoutParams editSize = new LayoutParams(dp(96), dp(38));
        editSize.topMargin = dp(3);
        editSize.rightMargin = dp(6);
        current.addView(edit, editSize);
        edit.setOnClickListener(v -> scrollToCurrent.run());
    }

    void update(Bitmap cover, String title, String artist, int count, int index) {
        if (shownCover != cover) {
            AlbumArtwork.show(artwork, cover);
            shownCover = cover;
        }
        if (!title.contentEquals(titleView.getText())) titleView.setText(title);
        if (!artist.contentEquals(artistView.getText())) artistView.setText(artist);
        String label = UiText.tracks(count) + " · " + UiText.get(R.string.hifi_current) + " " + (index + 1);
        if (!label.contentEquals(summary.getText())) summary.setText(label);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
