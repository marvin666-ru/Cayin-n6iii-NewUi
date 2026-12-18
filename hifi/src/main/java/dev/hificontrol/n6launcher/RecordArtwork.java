package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** The same sleeve-and-record composition used by both playback screens. */
final class RecordArtwork extends FrameLayout {
    private final CollectionRecord record;
    private final ImageView sleeve;
    private Bitmap artwork;
    private int compositionWidth;

    RecordArtwork(Context context) {
        super(context);
        record = new CollectionRecord(context, Palette.GRAPHITE.muted);
        addView(record);

        sleeve = new ImageView(context);
        sleeve.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sleeve.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(ArtworkColors.BACKGROUND);
        edge.setCornerRadius(3 * getResources().getDisplayMetrics().density);
        sleeve.setBackground(edge);
        sleeve.setClipToOutline(true);
        addView(sleeve);
        AlbumArtwork.show(sleeve, null);
    }

    void setArtwork(Bitmap cover) {
        if (cover == artwork) return;
        artwork = cover;
        AlbumArtwork.show(sleeve, cover);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        int height = getMeasuredHeight();
        compositionWidth = Math.min(getMeasuredWidth(), Math.round(height / .82f));
        int sleeveSide = Math.round(compositionWidth * .80f);
        int recordSide = Math.round(compositionWidth * .76f);
        sleeve.measure(exact(sleeveSide), exact(sleeveSide));
        record.measure(exact(recordSide), exact(recordSide));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int stageLeft = (getWidth() - compositionWidth) / 2;
        int sleeveLeft = stageLeft + Math.round(compositionWidth * .035f);
        layoutAt(sleeve, sleeveLeft);
        layoutAt(record, stageLeft + compositionWidth - record.getMeasuredWidth());
    }

    private void layoutAt(android.view.View child, int left) {
        int top = (getHeight() - child.getMeasuredHeight()) / 2;
        child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
    }

    private static int exact(int size) { return MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY); }
}
