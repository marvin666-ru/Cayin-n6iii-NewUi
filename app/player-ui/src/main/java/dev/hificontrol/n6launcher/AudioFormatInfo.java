package dev.hificontrol.n6launcher;

import android.content.Context;
import android.database.Cursor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.InputStream;
import java.util.Locale;

final class AudioFormatInfo {
    private final String format;
    private final int sampleRate;
    private final int bitDepth;

    AudioFormatInfo(String format, int sampleRate, int bitDepth) {
        this.format = format;
        this.sampleRate = sampleRate;
        this.bitDepth = bitDepth;
    }

    static AudioFormatInfo read(Context context, Uri uri, String knownFilename) {
        String name = knownFilename;
        if (name == null || name.isEmpty()) {
            try (Cursor cursor = context.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
            } catch (Exception ignored) { }
        }
        if (name == null || name.isEmpty()) name = uri.getLastPathSegment();
        if (name == null) name = "";
        String format = UiText.get(R.string.hifi_audio_1718e9);
        int dot = name.lastIndexOf('.');
        if (dot >= 0) format = name.substring(dot + 1).toUpperCase(Locale.ROOT);
        int rate = 0, bits = 0;
        if (format.equals("FLAC")) {
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                byte[] header = new byte[42];
                if (input != null && readFully(input, header) &&
                        header[0] == 'f' && header[1] == 'L' && header[2] == 'a' && header[3] == 'C' &&
                        (header[4] & 0x7f) == 0) {
                    long packed = 0;
                    for (int i = 18; i < 26; i++) packed = (packed << 8) | (header[i] & 0xffL);
                    rate = (int) ((packed >>> 44) & 0xfffff);
                    bits = (int) ((packed >>> 36) & 0x1f) + 1;
                }
            } catch (Exception ignored) { }
        } else if (format.equals("WAV")) {
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                byte[] header = new byte[256];
                if (input != null) {
                    int n = input.read(header);
                    if (n >= 36 && ascii(header, 0, "RIFF") && ascii(header, 8, "WAVE")) {
                        int offset = 12;
                        while (offset + 8 <= n) {
                            int length = le32(header, offset + 4);
                            if (ascii(header, offset, "fmt ") && offset + 24 <= n) {
                                rate = le32(header, offset + 12);
                                bits = le16(header, offset + 22);
                                break;
                            }
                            if (length < 0 || offset + 8 + length > n) break;
                            offset += 8 + length + (length & 1);
                        }
                    }
                }
            } catch (Exception ignored) { }
        }
        if (rate <= 0) {
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(context, uri, null);
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat track = extractor.getTrackFormat(i);
                    String mime = track.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) {
                        if (track.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                            rate = track.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        break;
                    }
                }
            } catch (Exception ignored) { }
            finally { extractor.release(); }
        }
        return new AudioFormatInfo(format, rate, bits);
    }

    String format() { return format; }
    int sampleRate() { return sampleRate; }
    int bitDepth() { return bitDepth; }

    int qualityClass() {
        if (format.equals("DSF") || format.equals("DFF") || format.equals("DSD")) return 2;
        if (format.equals("MP3") || format.equals("AAC") || format.equals("OGG")) return 1;
        if (bitDepth > 16 || sampleRate > 48000) return 2;
        return bitDepth > 0 && sampleRate > 0 ? 1 : 0;
    }

    String label() {
        StringBuilder text = new StringBuilder(format);
        if (bitDepth > 0) text.append(" · ").append(bitDepth).append(UiText.get(R.string.hifi_bit_6c111c));
        if (sampleRate > 0) {
            if (sampleRate % 1000 == 0) text.append(" / ").append(sampleRate / 1000).append(UiText.get(R.string.hifi_khz_9f79aa));
            else text.append(" / ").append(String.format(Locale.getDefault(), "%.1f", sampleRate / 1000.0)).append(UiText.get(R.string.hifi_khz_9f79aa));
        }
        return text.toString();
    }

    private static boolean readFully(InputStream input, byte[] bytes) throws Exception {
        int offset = 0;
        while (offset < bytes.length) {
            int n = input.read(bytes, offset, bytes.length - offset);
            if (n < 0) return false;
            offset += n;
        }
        return true;
    }

    private static boolean ascii(byte[] bytes, int offset, String value) {
        for (int i = 0; i < value.length(); i++) if (bytes[offset + i] != value.charAt(i)) return false;
        return true;
    }
    private static int le16(byte[] b, int i) { return (b[i] & 255) | ((b[i + 1] & 255) << 8); }
    private static int le32(byte[] b, int i) { return le16(b, i) | (le16(b, i + 2) << 16); }
}
