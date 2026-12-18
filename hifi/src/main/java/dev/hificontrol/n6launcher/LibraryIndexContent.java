package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Library landing summary, scan action, and artist-list container. */
final class LibraryIndexContent extends LinearLayout {
    final TextView summary;
    final LinearLayout artists;

    LibraryIndexContent(Context context, Palette palette, String summaryText,
                        String scanLabel, String scanError, Runnable scan,
                        int artistCount) {
        super(context);
        setOrientation(VERTICAL);
        SettingsUi ui = new SettingsUi(context, palette, this);
        summary = ui.addText(this, summaryText, 12, palette.muted, false, 5, 0);
        TextView button = new TextView(context);
        button.setText(scanLabel);
        button.setTextSize(13);
        button.setTextColor(palette.text);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(palette.panel);
        background.setCornerRadius(dp(8));
        button.setBackground(background);
        LayoutParams size = new LayoutParams(-1, dp(48));
        size.topMargin = dp(15);
        size.rightMargin = dp(6);
        addView(button, size);
        button.setOnClickListener(v -> scan.run());
        if (!scanError.isEmpty()) ui.addText(this, scanError, 12, 0xffe38f85, false, 5, 0);
        if (artistCount > 0) {
            ui.addText(this, UiText.get(R.string.hifi_artists_80071e) + artistCount, 15,
                    palette.text, true, 23, 8);
            artists = new LinearLayout(context);
            artists.setOrientation(VERTICAL);
            addView(artists);
        } else artists = null;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
