package dev.hificontrol.n6launcher;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared local and external full-player header. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PlayerHeaderContent extends LinearLayout {
    final TextView sourceTitle;
    final View queueButton;

    PlayerHeaderContent(Context context, Palette palette, String source,
                        Runnable close, Runnable openQueue) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        addButton(palette, LibraryIconView.CHEVRON_DOWN, UiText.get(R.string.hifi_collapse_player_7eb633), close);
        sourceTitle = new TextView(context);
        sourceTitle.setText(source);
        sourceTitle.setTextSize(15);
        sourceTitle.setTextColor(palette.text);
        sourceTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        sourceTitle.setGravity(Gravity.CENTER);
        sourceTitle.setSingleLine(true);
        sourceTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sourceTitle.setPadding(dp(8), dp(6), dp(8), dp(6));
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(palette.panel);
        surface.setCornerRadius(dp(6));
        sourceTitle.setBackground(surface);
        android.graphics.drawable.Drawable outputIcon = context.getDrawable(R.drawable.player_output).mutate();
        outputIcon.setTint(Palette.ICON);
        outputIcon.setBounds(0, 0, dp(16), dp(16));
        sourceTitle.setCompoundDrawables(outputIcon, null, null, null);
        sourceTitle.setCompoundDrawablePadding(dp(6));
        // Equal side slots keep the actual-output selector centered. Its icon and
        // text form one compact group instead of stretching across a wide strip.
        FrameLayout outputArea = new FrameLayout(context);
        addView(outputArea, new LayoutParams(0, dp(48), 1));
        sourceTitle.setMaxWidth(Math.max(dp(48), getResources().getDisplayMetrics().widthPixels - dp(192)));
        outputArea.addView(sourceTitle, new FrameLayout.LayoutParams(-2, dp(36), Gravity.CENTER));
        queueButton = addButton(palette, LibraryIconView.PLAYLIST,
                UiText.get(R.string.hifi_playback_queue_af7b07), openQueue);
    }

    private FrameLayout addButton(Palette palette, int kind, String label, Runnable action) {
        Context context = getContext();
        FrameLayout button = new FrameLayout(context);
        LibraryIconView icon = new LibraryIconView(context, kind, Palette.ICON);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        button.setBackground(PlaybackDeck.flatKey(palette, dp(10)));
        addView(button, new LayoutParams(dp(48), dp(48)));
        button.setContentDescription(label);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
