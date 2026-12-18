package dev.hificontrol.n6launcher;

import android.content.Context;
import android.util.AtomicFile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class PlaybackQueueStore {
    private static final int MAGIC = 0x48465131;
    private static final int MAX_TRACKS = 100000;

    private PlaybackQueueStore() { }

    static synchronized void save(Context context, List<String> uris) throws IOException {
        if (uris.size() > MAX_TRACKS) throw new IOException("Слишком длинная очередь");
        AtomicFile file = new AtomicFile(new File(context.getFilesDir(), "playback_queue.bin"));
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            DataOutputStream data = new DataOutputStream(new BufferedOutputStream(output));
            data.writeInt(MAGIC);
            data.writeInt(uris.size());
            for (String uri : uris) data.writeUTF(uri);
            data.flush();
            file.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            if (output != null) file.failWrite(output);
            throw error;
        }
    }

    static synchronized ArrayList<String> load(Context context) throws IOException {
        AtomicFile file = new AtomicFile(new File(context.getFilesDir(), "playback_queue.bin"));
        ArrayList<String> uris = new ArrayList<>();
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(file.openRead()))) {
            if (data.readInt() != MAGIC) throw new IOException("Неверный формат очереди");
            int count = data.readInt();
            if (count < 0 || count > MAX_TRACKS) throw new IOException("Неверный размер очереди");
            uris.ensureCapacity(count);
            for (int i = 0; i < count; i++) uris.add(data.readUTF());
        }
        return uris;
    }
}
