package dev.relay.repositories;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Component
final class GitReader {
    private static final int OUTPUT_LIMIT = 192 * 1024;
    private static final List<String> METADATA = List.of("objects", "refs", "index", "packed-refs", "shallow");
    private final Semaphore slots = new Semaphore(4);

    Result read(Path repository, String... arguments) {
        if (!slots.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many Git requests");
        try {
            Path view = Files.createTempDirectory("relay-git-");
            try {
                // Point Git at the real index and objects without loading the repository's executable config.
                Path metadata = repository.resolve(".git");
                try (var head = Files.newInputStream(metadata.resolve("HEAD"), NOFOLLOW_LINKS)) {
                    byte[] ref = head.readNBytes(4097);
                    if (ref.length > 4096) throw unavailable();
                    Files.write(view.resolve("HEAD"), ref);
                }
                for (String name : METADATA) {
                    Path original = metadata.resolve(name);
                    if (Files.exists(original, NOFOLLOW_LINKS) && !Files.isSymbolicLink(original)) {
                        Files.createSymbolicLink(view.resolve(name), original);
                    }
                }
                var command = new ArrayList<>(List.of("git", "--no-optional-locks", "--literal-pathspecs",
                        "--git-dir=" + view, "--work-tree=" + repository,
                        "-c", "core.fsmonitor=false", "-c", "core.hooksPath=/dev/null", "-c", "core.abbrev=12"));
                Path excludes = metadata.resolve("info/exclude");
                if (Files.isRegularFile(excludes, NOFOLLOW_LINKS) && excludes.toRealPath().startsWith(metadata)) {
                    command.addAll(List.of("-c", "core.excludesFile=" + excludes));
                }
                command.addAll(List.of(arguments));
                return run(repository, command);
            } finally {
                for (String name : METADATA) Files.deleteIfExists(view.resolve(name));
                Files.deleteIfExists(view.resolve("HEAD"));
                Files.deleteIfExists(view);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | ExecutionException | TimeoutException failure) {
            throw unavailable();
        } finally {
            slots.release();
        }
    }

    private Result run(Path repo, List<String> command)
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        var builder = new ProcessBuilder(command).directory(repo.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().clear();
        builder.environment().put("PATH", System.getenv().getOrDefault("PATH", "/usr/bin:/bin"));
        builder.environment().put("LC_ALL", "C.UTF-8");
        builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        builder.environment().put("GIT_ATTR_NOSYSTEM", "1");
        builder.environment().put("GIT_ALLOW_PROTOCOL", "");
        builder.environment().put("GIT_TERMINAL_PROMPT", "0");
        var process = builder.start();
        var output = process.getInputStream();
        try {
            process.getOutputStream().close();
            var read = new FutureTask<>(() -> output.readNBytes(OUTPUT_LIMIT + 1));
            Thread.startVirtualThread(read);
            byte[] bytes = read.get(4, TimeUnit.SECONDS);
            if (bytes.length > OUTPUT_LIMIT) {
                return new Result(new String(bytes, 0, OUTPUT_LIMIT, StandardCharsets.UTF_8), true);
            }
            if (!process.waitFor(1, TimeUnit.SECONDS) || process.exitValue() != 0) throw unavailable();
            return new Result(new String(bytes, StandardCharsets.UTF_8), false);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            output.close();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not read the Git repository");
    }

    record Result(String output, boolean truncated) {}
}
