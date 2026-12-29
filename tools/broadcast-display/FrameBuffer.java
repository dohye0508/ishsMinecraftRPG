package kr.ishs.raibit.feed;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;

/** 같은 PC의 두 게임 프로세스 사이에서 한 장면의 최신 프레임만 공유한다. */
final class FrameBuffer implements AutoCloseable {
    private static final int HEADER = 16;
    private static final int SIZE = HEADER + 1920 * 1080 * 4;
    private final Arena arena = Arena.ofShared();
    private final Path file;
    private final FileChannel channel;
    private final ByteBuffer bytes;
    private final boolean writer;
    final UUID id;

    FrameBuffer(UUID id, boolean writer) throws IOException {
        this.id = id;
        this.writer = writer;
        file = Path.of(System.getProperty("user.home"), ".ishsrpg-" + id + ".frame");
        channel = writer
                ? createFile(file)
                : FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        try {
            var mode = writer ? FileChannel.MapMode.READ_WRITE : FileChannel.MapMode.READ_ONLY;
            bytes = channel.map(mode, 0, SIZE, arena).asByteBuffer();
            if (writer) file.toFile().deleteOnExit();
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    private static FileChannel createFile(Path file) throws IOException {
        var options = Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE);
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            return FileChannel.open(file, options, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
        }
        return FileChannel.open(file, options);
    }

    void write(ByteBuffer data, int width, int height) throws IOException {
        if (width > 1920 || height > 1080) return;
        try (var lock = channel.tryLock()) {
            if (lock == null) return;
            bytes.put(HEADER, data, 0, width * height * 4);
            bytes.putInt(8, width).putInt(12, height).putLong(0, System.currentTimeMillis());
        }
    }

    interface Receiver {
        void frame(ByteBuffer pixels, int width, int height, long time);
    }

    void read(Receiver receiver) throws IOException {
        try (var lock = channel.tryLock(0, SIZE, true)) {
            if (lock == null) return;
            int w = bytes.getInt(8), h = bytes.getInt(12);
            long time = bytes.getLong(0);
            if (w > 0 && w <= 1920 && h > 0 && h <= 1080 && Math.abs(System.currentTimeMillis() - time) < 400)
                receiver.frame(bytes.slice(HEADER, w * h * 4), w, h, time);
        }
    }

    @Override
    public void close() throws IOException {
        arena.close();
        channel.close();
        if (writer) Files.deleteIfExists(file);
    }
}
