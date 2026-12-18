package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class LibraryIconView extends View {
    static final int TRACK = 0, ALBUM = 1, ARTIST = 2, FOLDER = 3, SEARCH = 4, MENU = 5, LIBRARY = 6;
    static final int CHEVRON_LEFT = 7, CHEVRON_RIGHT = 8, CHEVRON_DOWN = 9, SETTINGS = 10;

    static final int HEART = 11, PLAYLIST = 12, CLOSE = 13, OPTIONS = 14, APPS = 15;

    static final int NEXT_QUEUE = 16, END_QUEUE = 17, INFO = 18, TRASH = 19, EDIT = 20, MOVE_UP = 21;

    static final int EQUALIZER = 22, DAC = 23, PHONE = 24, WIFI = 25, BLUETOOTH = 26;
    static final int BRIGHTNESS = 27, STORAGE = 28, BATTERY = 29;

    static final int USB = 30, WHEEL_LIGHT = 31, CHECK = 32, OUTPUT = 33, VOLUME = 34;

    private static final Path SETTINGS_OUTLINE = createSettingsOutline();

    private final int kind;
    private final boolean outlined;
    private final Path iconPath = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    LibraryIconView(Context context, int kind, int color) {
        this(context, kind, color, false);
    }

    LibraryIconView(Context context, int kind, int color, boolean outlined) {
        super(context);
        this.kind = kind;
        this.outlined = outlined;
        paint.setColor(color);
        paint.setStrokeWidth(outlined || kind == SETTINGS ? 1.7f : kind >= SEARCH ? 2.3f : 1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    private static Path createSettingsOutline() {
        Path outline = new Path();
        int[] angles = {-24, -12, 12, 24};
        for (int tooth = 0; tooth < 6; tooth++) {
            for (int point = 0; point < angles.length; point++) {
                double angle = Math.toRadians(tooth * 60 - 90 + angles[point]);
                float radius = point == 1 || point == 2 ? 9.2f : 7f;
                float x = 12f + radius * (float) Math.cos(angle);
                float y = 12f + radius * (float) Math.sin(angle);
                if (tooth == 0 && point == 0) outline.moveTo(x, y);
                else outline.lineTo(x, y);
            }
        }
        outline.close();
        return outline;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth(), getHeight()) / 24f;
        canvas.save();
        canvas.translate((getWidth() - 24f * scale) / 2f, (getHeight() - 24f * scale) / 2f);
        canvas.scale(scale, scale);
        paint.setStyle(Paint.Style.STROKE);
        if (kind == SEARCH) {
            canvas.drawCircle(10.5f, 10.5f, 6.1f, paint);
            canvas.drawLine(15, 15, 21, 21, paint);
        } else if (kind == MENU) {
            for (int y = 6; y <= 18; y += 6) canvas.drawLine(4, y, 20, y, paint);
        } else if (kind == LIBRARY) {
            canvas.drawRoundRect(3.5f, 4, 20.5f, 20, 2, 2, paint);
            canvas.drawLine(7.5f, 9.5f, 16.5f, 9.5f, paint);
            canvas.drawLine(7.5f, 14.5f, 16.5f, 14.5f, paint);
        } else if (kind == CHEVRON_LEFT || kind == CHEVRON_RIGHT) {
            float tip = kind == CHEVRON_LEFT ? 9 : 15;
            float shoulder = 24 - tip;
            float end = outlined ? 8f : 6.5f;
            canvas.drawLine(shoulder, 12 - end, tip, 12, paint);
            canvas.drawLine(tip, 12, shoulder, 12 + end, paint);
        } else if (kind == CHEVRON_DOWN) {
            canvas.drawLine(5.5f, 9, 12, 15, paint);
            canvas.drawLine(12, 15, 18.5f, 9, paint);
        } else if (kind == CHECK) {
            Path check = iconPath;
            check.rewind();
            check.moveTo(5, 12);
            check.lineTo(10, 17);
            check.lineTo(19, 7);
            canvas.drawPath(check, paint);
        } else if (kind == SETTINGS) {
            canvas.drawPath(SETTINGS_OUTLINE, paint);
            canvas.drawCircle(12, 12, 2.75f, paint);
        } else if (kind == HEART) {
            Path heart = iconPath;
            heart.rewind();
            heart.moveTo(12, 21);
            heart.cubicTo(10, 19, 3, 14, 3, 9);
            heart.cubicTo(3, 4, 9, 2, 12, 7);
            heart.cubicTo(15, 2, 21, 4, 21, 9);
            heart.cubicTo(21, 14, 14, 19, 12, 21);
            canvas.drawPath(heart, paint);
        } else if (kind == PLAYLIST) {
            canvas.drawLine(3, 5, 20, 5, paint);
            canvas.drawLine(3, 10, 20, 10, paint);
            canvas.drawLine(3, 15, 10, 15, paint);
            canvas.drawLine(19, 14, 19, 19, paint);
            canvas.drawOval(14, 17.5f, 19, 21, paint);
        } else if (kind == CLOSE) {
            float inset = outlined ? 4.5f : 6f;
            float far = 24f - inset;
            canvas.drawLine(inset, inset, far, far, paint);
            canvas.drawLine(inset, far, far, inset, paint);
        } else if (kind == OPTIONS) {
            paint.setStyle(Paint.Style.FILL);
            for (int y = 6; y <= 18; y += 6) canvas.drawCircle(12, y, 1.5f, paint);
        } else if (kind == APPS) {
            if (!outlined) paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(4, 4, 10, 10, 1.5f, 1.5f, paint);
            canvas.drawRoundRect(14, 4, 20, 10, 1.5f, 1.5f, paint);
            canvas.drawRoundRect(4, 14, 10, 20, 1.5f, 1.5f, paint);
            canvas.drawRoundRect(14, 14, 20, 20, 1.5f, 1.5f, paint);
        } else if (kind == NEXT_QUEUE || kind == END_QUEUE) {
            for (int y = 6; y <= 18; y += 6) canvas.drawLine(4, y, 12, y, paint);
            if (kind == NEXT_QUEUE) {
                canvas.drawLine(15, 8, 20, 12, paint);
                canvas.drawLine(20, 12, 15, 16, paint);
            } else {
                canvas.drawLine(18, 8, 18, 16, paint);
                canvas.drawLine(14, 12, 22, 12, paint);
            }
        } else if (kind == INFO) {
            canvas.drawCircle(12, 12, 9, paint);
            canvas.drawLine(12, 11, 12, 16, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(12, 7.5f, 1.2f, paint);
        } else if (kind == TRASH) {
            canvas.drawLine(4, 6, 20, 6, paint);
            canvas.drawLine(9, 3, 15, 3, paint);
            canvas.drawRoundRect(7, 9, 17, 21, 1.5f, 1.5f, paint);
        } else if (kind == EDIT) {
            canvas.drawLine(5, 19, 8, 18, paint);
            canvas.drawLine(8, 18, 20, 6, paint);
            canvas.drawLine(20, 6, 17, 3, paint);
            canvas.drawLine(17, 3, 5, 15, paint);
            canvas.drawLine(5, 15, 5, 19, paint);
        } else if (kind == MOVE_UP) {
            canvas.drawLine(12, 6, 12, 20, paint);
            canvas.drawLine(6, 12, 12, 6, paint);
            canvas.drawLine(12, 6, 18, 12, paint);
        } else if (kind == EQUALIZER) {
            for (int i = 0; i < 3; i++) {
                int x = 5 + i * 7;
                int y = i == 1 ? 15 : i == 0 ? 8 : 10;
                canvas.drawLine(x, 3, x, y - 2, paint);
                canvas.drawCircle(x, y, 2, paint);
                canvas.drawLine(x, y + 2, x, 21, paint);
            }
        } else if (kind == OUTPUT || kind == VOLUME) {
            Path speaker = iconPath;
            speaker.rewind();
            speaker.moveTo(4, 9); speaker.lineTo(8, 9); speaker.lineTo(13, 5);
            speaker.lineTo(13, 19); speaker.lineTo(8, 15); speaker.lineTo(4, 15);
            speaker.close(); canvas.drawPath(speaker, paint);
            canvas.drawArc(11, 7, 20, 17, -65, 130, false, paint);
            if (kind == VOLUME) canvas.drawArc(9, 4, 23, 20, -58, 116, false, paint);
        } else if (kind == DAC) {
            canvas.drawRoundRect(5, 5, 19, 19, 2, 2, paint);
            canvas.drawRoundRect(9, 9, 15, 15, 1, 1, paint);
            for (int pin = 8; pin <= 16; pin += 4) {
                canvas.drawLine(pin, 3, pin, 5, paint);
                canvas.drawLine(pin, 19, pin, 21, paint);
                canvas.drawLine(3, pin, 5, pin, paint);
                canvas.drawLine(19, pin, 21, pin, paint);
            }
        } else if (kind == PHONE) {
            canvas.drawRoundRect(6.5f, 2.5f, 17.5f, 21.5f, 2, 2, paint);
            canvas.drawLine(11, 18, 13, 18, paint);
        } else if (kind == WIFI) {
            canvas.drawArc(1, 6, 23, 28, 225, 90, false, paint);
            canvas.drawArc(5, 10, 19, 24, 225, 90, false, paint);
            canvas.drawArc(9, 14, 15, 20, 225, 90, false, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(12, 19.5f, 1.2f, paint);
        } else if (kind == BLUETOOTH) {
            Path symbol = iconPath;
            symbol.rewind();
            symbol.moveTo(6, 6);
            symbol.lineTo(18, 17);
            symbol.lineTo(12, 22);
            symbol.lineTo(12, 2);
            symbol.lineTo(18, 7);
            symbol.lineTo(6, 18);
            canvas.drawPath(symbol, paint);
        } else if (kind == BRIGHTNESS) {
            canvas.drawCircle(12, 12, 4.5f, paint);
            for (int ray = 0; ray < 8; ray++) {
                canvas.drawLine(12, 2, 12, 4, paint);
                canvas.rotate(45, 12, 12);
            }
        } else if (kind == STORAGE) {
            canvas.drawRoundRect(3, 5, 21, 19, 2, 2, paint);
            canvas.drawLine(3, 14, 21, 14, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(7, 16.5f, 1, paint);
        } else if (kind == BATTERY) {
            canvas.drawRoundRect(3, 7, 19, 17, 1.5f, 1.5f, paint);
            canvas.drawLine(22, 10, 22, 14, paint);
            if (outlined) {
                canvas.drawLine(7, 12, 14, 12, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(6, 10, 15, 14, paint);
            }
        } else if (kind == USB) {
            canvas.drawLine(12, 5, 12, 19, paint);
            canvas.drawLine(9.5f, 6, 12, 3.5f, paint);
            canvas.drawLine(12, 3.5f, 14.5f, 6, paint);
            canvas.drawLine(12, 15, 6, 12, paint);
            canvas.drawLine(6, 12, 6, 10, paint);
            canvas.drawCircle(6, 8.5f, 1.5f, paint);
            canvas.drawLine(12, 13, 18, 10, paint);
            canvas.drawLine(18, 10, 18, 8.5f, paint);
            canvas.drawRect(16.5f, 5.5f, 19.5f, 8.5f, paint);
            canvas.drawCircle(12, 20.5f, 1.5f, paint);
        } else if (kind == WHEEL_LIGHT) {
            canvas.drawCircle(10.5f, 13, 7f, paint);
            canvas.drawLine(10.5f, 13, 13.5f, 9.5f, paint);
            canvas.drawLine(19, 3, 19, 7, paint);
            canvas.drawLine(17, 5, 21, 5, paint);
        } else if (kind == ALBUM) {
            canvas.drawRoundRect(2, 2, 22, 22, 2.5f, 2.5f, paint);
            canvas.drawCircle(12, 12, 6, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(12, 12, 1.5f, paint);
        } else if (kind == FOLDER) {
            Path folder = iconPath;
            folder.rewind();
            folder.moveTo(2, 6);
            folder.lineTo(9, 6);
            folder.lineTo(11.5f, 8.5f);
            folder.lineTo(22, 8.5f);
            folder.lineTo(22, 20);
            folder.lineTo(2, 20);
            folder.close();
            canvas.drawPath(folder, paint);
        } else if (kind == ARTIST) {
            canvas.drawCircle(12, 7, 3.2f, paint);
            Path shoulders = iconPath;
            shoulders.rewind();
            shoulders.moveTo(4, 21);
            shoulders.cubicTo(4, 13, 20, 13, 20, 21);
            canvas.drawPath(shoulders, paint);
        } else {
            canvas.drawLine(9, 6, 9, 18, paint);
            canvas.drawLine(9, 6, 20, 3, paint);
            canvas.drawLine(20, 3, 20, 15, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawOval(3, 16, 9, 21, paint);
            canvas.drawOval(14, 13, 20, 18, paint);
        }
        canvas.restore();
    }
}
