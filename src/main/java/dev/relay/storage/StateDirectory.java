package dev.relay.storage;

import dev.relay.RelaySettings;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

@Component
public final class StateDirectory {
    private final Path directory;
    private final FileChannel channel;
    private final FileLock lock;

    StateDirectory(RelaySettings settings) throws IOException {
        int uid = (int) Files.getAttribute(Path.of("/proc/self"), "unix:uid");
        if (uid == 0) throw new IllegalStateException("Relay must run as an unprivileged user");
        var privateMode = PosixFilePermissions.fromString("rwx------");
        directory = settings.dataDir();
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(privateMode));
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)
                || !Files.getPosixFilePermissions(directory, NOFOLLOW_LINKS).equals(privateMode)
                || (int) Files.getAttribute(directory, "unix:uid", NOFOLLOW_LINKS) != uid) {
            throw new IllegalStateException("Relay data directory must be owned by the service user with mode 0700");
        }
        channel = FileChannel.open(path("relay.lock"), CREATE, WRITE, NOFOLLOW_LINKS);
        try {
            lock = channel.tryLock();
            if (lock == null) throw new IllegalStateException("Relay already uses this data directory");
        } catch (RuntimeException | IOException failure) {
            channel.close();
            throw failure;
        }
    }

    public Path path(String internalName) {
        Path path = directory.resolve(internalName);
        if (Files.isSymbolicLink(path)) throw new IllegalStateException("Invalid Relay state file: " + internalName);
        return path;
    }

    @PreDestroy void close() throws IOException {
        try (channel) {
            lock.release();
        }
    }
}
