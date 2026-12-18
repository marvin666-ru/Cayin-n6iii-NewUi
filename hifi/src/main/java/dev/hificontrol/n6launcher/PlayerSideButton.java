package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.PorterDuff;
import android.widget.ImageView;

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
                setContentDescription(value == PlayerService.MODE_NORMAL ? "Повтор выключен" : "Повтор всех треков");
            }
            case PlayerService.MODE_REPEAT_ONE -> {
                setImageResource(R.drawable.player_mode_repeat_one);
                setContentDescription("Повтор одного трека");
            }
            case PlayerService.MODE_SHUFFLE -> {
                setImageResource(R.drawable.player_mode_shuffle);
                setContentDescription("Случайный порядок");
            }
            default -> {
                setImageResource(R.drawable.player_mode_order);
                setContentDescription("По порядку");
            }
        }
    }
}
