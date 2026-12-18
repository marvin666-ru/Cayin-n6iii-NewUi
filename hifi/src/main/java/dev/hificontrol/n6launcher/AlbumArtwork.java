package dev.hificontrol.n6launcher;

import android.graphics.Bitmap;
import android.widget.ImageView;

final class AlbumArtwork {
    static void show(ImageView view, Bitmap bitmap) {
        if (bitmap == null) view.setImageResource(R.drawable.album_placeholder);
        else view.setImageBitmap(bitmap);
    }
}
