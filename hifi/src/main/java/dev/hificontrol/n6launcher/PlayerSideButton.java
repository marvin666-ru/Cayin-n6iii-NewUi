package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.PorterDuff;
import android.widget.ImageView;

// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PlayerSideButton extends ImageView {
    private int symbol = -1;

    PlayerSideButton(Context context, int symbol) {
        super(context);
        setScaleType(ScaleType.CENTER_INSIDE);
        setColorFilter(Palette.ICON, PorterDuff.Mode.SRC_IN);
        setSymbol(symbol);
    }

    void setSymbol(int value) {
        if (symbol == value) return;
        symbol = value;
        switch (value) {
            case PlayerService.MODE_NORMAL, PlayerService.MODE_REPEAT_ALL -> {
                setImageResource(R.drawable.player_mode_repeat);
                setContentDescription(value == PlayerService.MODE_NORMAL ? UiText.get(R.string.hifi_repeat_off_ce1e64) : UiText.get(R.string.hifi_repeat_all_1ad951));
            }
            case PlayerService.MODE_REPEAT_ONE -> {
                setImageResource(R.drawable.player_mode_repeat_one);
                setContentDescription(UiText.get(R.string.hifi_repeat_one_a3a3a2));
            }
            case PlayerService.MODE_SHUFFLE -> {
                setImageResource(R.drawable.player_mode_shuffle);
                setContentDescription(UiText.get(R.string.hifi_shuffle_8f88b9));
            }
            default -> {
                setImageResource(R.drawable.player_mode_order);
                setContentDescription(UiText.get(R.string.hifi_in_order_ffdf57));
            }
        }
    }
}
