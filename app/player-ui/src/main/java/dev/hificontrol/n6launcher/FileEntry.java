package dev.hificontrol.n6launcher;

import android.net.Uri;

/** A folder-browser entry discovered through Android's document provider. */
final class FileEntry {
    final String name, mime;
    final boolean folder;
    final Uri uri;

    FileEntry(String name, String mime, boolean folder, Uri uri) {
        this.name = name == null ? UiText.get(R.string.hifi_untitled_f5db3a) : name;
        this.mime = mime;
        this.folder = folder;
        this.uri = uri;
    }
}
