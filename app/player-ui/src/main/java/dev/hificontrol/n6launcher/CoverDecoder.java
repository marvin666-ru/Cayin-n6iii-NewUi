package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

/** Decodes local and provider artwork without holding an Activity or UI state. */
final class CoverDecoder {
    static final int PREVIEW_EDGE = 320;

    private CoverDecoder() { }

    static Bitmap preview(byte[] jpeg) {
        Bitmap decoded = embedded(jpeg, PREVIEW_EDGE);
        if (decoded == null) return null;
        int longest = Math.max(decoded.getWidth(), decoded.getHeight());
        if (longest <= PREVIEW_EDGE) return decoded;
        float ratio = PREVIEW_EDGE / (float) longest;
        Bitmap fitted = Bitmap.createScaledBitmap(decoded,
                Math.max(1, Math.round(decoded.getWidth() * ratio)),
                Math.max(1, Math.round(decoded.getHeight() * ratio)), true);
        if (fitted != decoded) decoded.recycle();
        return fitted;
    }

    static byte[] embeddedPicture(Context context, Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            return retriever.getEmbeddedPicture();
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
    }

    static Bitmap embedded(byte[] bytes, int targetEdge) {
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / targetEdge);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    static Bitmap content(Context context, Uri uri, int maxEdge) {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int width = info.getSize().getWidth();
                        int height = info.getSize().getHeight();
                        int longestEdge = Math.max(width, height);
                        if (longestEdge > maxEdge) {
                            float factor = (float) maxEdge / longestEdge;
                            decoder.setTargetSize(Math.max(1, Math.round(width * factor)),
                                    Math.max(1, Math.round(height * factor)));
                        }
                    });
        } catch (java.io.IOException | RuntimeException ignored) {
            return null;
        }
    }
}
