package dev.hificontrol.n6launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

public final class CayinTileSettings extends Activity {
    static Intent launch(Context context) {
        return new Intent(context, MainActivity.class).putExtra(MainActivity.EXTRA_START_PAGE, MainActivity.START_PEQ)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if ("android.service.quicksettings.action.QS_TILE_PREFERENCES".equals(getIntent().getAction())) {
            startActivity(launch(this));
        }
        finish();
    }
}
