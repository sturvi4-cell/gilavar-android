package az.gilavar.app;

import android.content.res.AssetManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;

/** Читает файлы из APK прямо в память, с которой умеет работать движок. */
final class Assets {
    private final AssetManager manager;
    private final String dir;

    Assets(AssetManager manager, String dir) {
        this.manager = manager;
        this.dir = dir;
    }

    ByteBuffer read(String name) throws IOException {
        try (InputStream in = manager.open(dir + name, AssetManager.ACCESS_STREAMING);
             ReadableByteChannel ch = Channels.newChannel(in)) {
            ByteBuffer b = ByteBuffer.allocateDirect(Math.max(1 << 16, in.available() + 1)).order(ByteOrder.nativeOrder());
            while (ch.read(b) >= 0) {
                if (!b.hasRemaining()) {
                    ByteBuffer n = ByteBuffer.allocateDirect(b.capacity() * 2).order(ByteOrder.nativeOrder());
                    b.flip();
                    n.put(b);
                    b = n;
                }
            }
            b.flip();
            return b;
        }
    }

    String[] lines(String name) throws IOException {
        ByteBuffer b = read(name);
        byte[] a = new byte[b.remaining()];
        b.get(a);
        return new String(a, StandardCharsets.UTF_8).split("\n");
    }
}
