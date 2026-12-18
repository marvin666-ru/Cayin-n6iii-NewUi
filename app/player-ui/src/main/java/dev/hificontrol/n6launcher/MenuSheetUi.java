package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Per-Activity shared bottom sheets and menu controls. */
final class MenuSheetUi {
    private final MainActivity host;
    MenuSheetUi(MainActivity host) {
        this.host = host;
    }

    LinearLayout menuSheetBody(String title) {
        LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(host.dp(14), host.dp(3), host.dp(14), host.dp(12));
        body.setTag(title);
        return body;
    }

    void menuAction(LinearLayout body, String label, Runnable run) {
        menuOption(body, label, -1, false, run);
    }

    void menuAction(LinearLayout body, String label, int icon, Runnable run) {
        menuOption(body, label, icon, false, run);
    }

    LinearLayout menuOption(LinearLayout body, CharSequence label, int icon, boolean selected, Runnable run) {
        LinearLayout item = host.row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(host.dp(10), host.dp(7), host.dp(10), host.dp(7));
        boolean settings = host.isSettingsMenu();
        item.setMinimumHeight(host.dp(settings ? 53 : 49));
        item.setSelected(selected);
        if (run != null) {
            item.setBackground(selected ? PlaybackDeck.selectedKey(host.palette, host.dp(10)) : PlaybackDeck.flatKey(host.palette, host.dp(10)));
            item.setContentDescription(label);
            item.setFocusable(true);
            item.setOnClickListener(v -> run.run());
        }
        if (icon >= 0) {
            LibraryIconView glyph = new LibraryIconView(host, icon, selected ? host.palette.accent : Palette.ICON, true);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams size = host.menuIconSize();
            size.rightMargin = host.dp(12);
            item.addView(glyph, size);
        }
        TextView text = host.text(label.toString(), 16, selected ? host.palette.accent : host.palette.text, selected);
        if (run != null) text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected) {
            LinearLayout.LayoutParams size = host.menuIconSize();
            size.leftMargin = host.dp(6);
            LibraryIconView check = new LibraryIconView(host, LibraryIconView.CHECK, host.palette.accent, true);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(check, size);
        }
        body.addView(item, new LinearLayout.LayoutParams(-1, -2));
        return item;
    }

    ScrollView showMenuSheet(Dialog dialog, LinearLayout body) {
        return showMenuSheet(dialog, body, true);
    }

    ScrollView showMenuSheet(Dialog dialog, LinearLayout body, boolean dismissible) {
        LinearLayout panel = new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);
        float corner = host.dp(12);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(host.palette.panel);
        sheet.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        panel.setBackground(sheet);

        LinearLayout header = host.row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(host.dp(23), host.dp(6), host.dp(12), 0);
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView heading = host.text(String.valueOf(body.getTag()), host.isSettingsMenu() ? 19 : 18, host.palette.text, true);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setAccessibilityHeading(true);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        if (dismissible) {
            host.addHeaderIcon(header, LibraryIconView.CLOSE, UiText.get(R.string.hifi_close_a7a403), host.isSettingsMenu(), dialog::dismiss);
        }

        ScrollView scroll = new ScrollView(host) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = Math.round(host.getResources().getDisplayMetrics().heightPixels * .62f);
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
                    limit = Math.min(limit, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.setCancelable(dismissible);
        dialog.setCanceledOnTouchOutside(dismissible);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setGravity(Gravity.BOTTOM);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.58f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setNavigationBarColor(host.palette.background);
            window.getDecorView().setSystemUiVisibility(0);
        }
        dialog.show();
        if (window != null) window.setLayout(-1, -2);
        return scroll;
    }

    void showMenuChoices(String title, CharSequence[] choices, int selection,
                                 java.util.function.IntConsumer choose) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = menuSheetBody(title);
        for (int i = 0; i < choices.length; i++) {
            final int index = i;
            menuOption(body, choices[i], -1, i == selection, choose == null ? null : () -> {
                dialog.dismiss();
                choose.accept(index);
            });
        }
        showMenuSheet(dialog, body);
    }

    void confirmMenuAction(String title, String description, String action, Runnable run) {
        Dialog dialog = new Dialog(host);
        LinearLayout body = menuSheetBody(title);
        TextView message = host.addText(body, description, 14, host.palette.muted, false, 4, 12);
        message.setPadding(host.dp(10), 0, host.dp(10), 0);
        if (run != null) menuAction(body, action, () -> {
            dialog.dismiss();
            run.run();
        });
        showMenuSheet(dialog, body);
    }

    void addMenuInput(LinearLayout body, EditText input) {
        if (host.isSettingsMenu()) input.setTextSize(17);
        input.setTextColor(host.palette.text);
        input.setHintTextColor(host.palette.muted);
        input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(host.palette.line));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, host.dp(54));
        params.setMargins(host.dp(10), 0, host.dp(10), host.dp(6));
        body.addView(input, params);
    }
}
