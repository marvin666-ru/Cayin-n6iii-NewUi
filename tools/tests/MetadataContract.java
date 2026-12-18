package dev.hificontrol.tests;

import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.os.Bundle;
import android.os.Parcel;
import android.support.v4.media.MediaMetadataCompat;
import java.util.Objects;

/** On-device contract check; no Activity, Service, audio or Bluetooth operations. */
public final class MetadataContract {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Bitmap cover = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        cover.eraseColor(0xff3d3028);
        MediaMetadataCompat original = new MediaMetadataCompat.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Contract FLAC")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Hi-Fi Control")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 199000)
                .putString("dev.hificontrol.format", "FLAC")
                .putLong("dev.hificontrol.bits", 24)
                .putLong("dev.hificontrol.sample_rate", 96000)
                .putLong("dev.hificontrol.bitrate", 2972000)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).build();
        MediaMetadata platform = (MediaMetadata) original.getMediaMetadata();
        Parcel parcel = Parcel.obtain();
        MediaMetadata copy;
        try {
            platform.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            copy = MediaMetadata.CREATOR.createFromParcel(parcel);
        } finally { parcel.recycle(); }
        MediaMetadataCompat received = MediaMetadataCompat.fromMediaMetadata(copy);
        Bundle values = received.getBundle();
        require("Contract FLAC".equals(received.getString(MediaMetadata.METADATA_KEY_TITLE)), "title lost");
        require(received.getLong(MediaMetadata.METADATA_KEY_DURATION) == 199000, "duration lost");
        require("FLAC".equals(values.getString("dev.hificontrol.format")), "format lost");
        require(values.getLong("dev.hificontrol.bits") == 24, "bit depth lost");
        require(values.getLong("dev.hificontrol.sample_rate") == 96000, "sample rate lost");
        require(values.getLong("dev.hificontrol.bitrate") == 2972000, "bitrate lost");
        Bitmap receivedCover = received.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        require(receivedCover != null && receivedCover.getWidth() == 8
                && receivedCover.getPixel(0, 0) == 0xff3d3028, "cover lost");
        MediaMetadata external = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "External player").build();
        MediaMetadataCompat missing = MediaMetadataCompat.fromMediaMetadata(external);
        require(Objects.toString(missing.getString("dev.hificontrol.format"), "").isEmpty(), "missing format changed");
        require(missing.getLong("dev.hificontrol.bits") == 0, "missing quality changed");
        System.out.println("PASS: title, duration, FLAC quality, cover, parcel round-trip and missing-quality defaults");
    }
}
