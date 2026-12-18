package dev.hificontrol.n6launcher;

import static android.content.Context.*;
import static dev.hificontrol.n6launcher.MainActivity.*;
import static dev.hificontrol.n6launcher.NavigationState.*;
import static dev.hificontrol.n6launcher.LibraryScreenController.*;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Owns scan dialog windows and views; scanning and library readiness stay in the controller. */
final class LibraryScanDialogs implements AutoCloseable {
    private final MainActivity host;
    private Dialog firstLibraryScanDialog, scanDialog;
    private TextView scanDialogStatus;
    private android.widget.ProgressBar scanDialogProgress;
    private View scanDialogDone;
    private boolean scanDialogFinished;
    LibraryScanDialogs(MainActivity host) { this.host = host; }
    boolean isShowing() { return scanDialog != null; }
    void awaitingLibrary() {
        if (scanDialog == null) return;
        host.setTextIfChanged(scanDialogStatus, UiText.get(R.string.hifi_updating_library_b6d2c8));
        scanDialogProgress.setIndeterminate(true);
    }
    void offer(Runnable startScan) {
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
            startScan.run();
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

    void show(Runnable dismissed) {
        Dialog dialog = new Dialog(host);
        scanDialog = dialog;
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
            dismissed.run();
        });
        host.menuUi.showMenuSheet(dialog, body, false);
    }
    void update(int count, int total, boolean finished, String error) {
        if (scanDialog == null || scanDialogFinished) return;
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

    @Override public void close() {
        Dialog offer = firstLibraryScanDialog;
        firstLibraryScanDialog = null;
        if (offer != null) offer.dismiss();
        if (scanDialog != null) scanDialog.dismiss();
    }
}
