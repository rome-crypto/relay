package dev.relay.sessions;

import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import dev.relay.RelaySettings;
import dev.relay.storage.StateDirectory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Component
public final class Tmux {
    private static final Set<String> SHELL_ENV = Set.of("PATH", "HOME", "USER", "LOGNAME", "SHELL", "LANG", "TZ");
    private final String executable;
    private final Path socket;
    private final Path config;
    private final String home = System.getProperty("user.home");
    private final Map<String, String> environment = new HashMap<>();
    private final boolean available;

    Tmux(RelaySettings settings, StateDirectory state) throws IOException {
        executable = settings.tmux();
        socket = state.path("tmux.sock");
        config = state.path("tmux.conf");
        if (socket.toString().getBytes(StandardCharsets.UTF_8).length > 100) {
            throw new IllegalArgumentException("Relay data directory path is too long for the tmux socket");
        }
        try (var source = Tmux.class.getResourceAsStream("/tmux.conf")) {
            if (source == null) throw new IllegalStateException("Missing tmux configuration");
            Files.write(config, source.readAllBytes());
        }
        System.getenv().forEach((name, value) -> {
            if (SHELL_ENV.contains(name) || name.startsWith("LC_")) environment.put(name, value);
        });
        environment.put("HOME", home);
        environment.put("TERM", "xterm-256color");
        environment.putIfAbsent("LANG", "C.UTF-8");
        boolean working;
        try {
            working = run("-V").exit() == 0;
        } catch (ResponseStatusException unavailable) {
            working = false;
        }
        available = working;
    }

    public boolean available() { return available; }

    Set<String> active() {
        if (!available) throw unavailable();
        var result = run("list-sessions", "-F", "#{session_name}");
        if (result.exit() == 0) return result.output().lines().collect(Collectors.toUnmodifiableSet());
        if (result.output().startsWith("no server running on")
                || (result.output().startsWith("error connecting to")
                && (result.output().contains("No such file or directory") || result.output().contains("Connection refused")))) {
            return Set.of();
        }
        throw unavailable();
    }

    void create(UUID id, Path directory) {
        if (run(directory, "new-session", "-d", "-s", id.toString()).exit() != 0) throw unavailable();
    }

    void terminate(UUID id) {
        if (run("kill-session", "-t", "=" + id).exit() != 0 && active().contains(id.toString())) throw unavailable();
    }

    public PtyProcess attach(UUID id, int columns, int rows) throws IOException {
        return new PtyProcessBuilder(command("attach-session", "-t", "=" + id))
                .setDirectory(home).setEnvironment(environment).setRedirectErrorStream(true)
                .setInitialColumns(columns).setInitialRows(rows).start();
    }

    private String[] command(String... args) {
        var command = new ArrayList<>(java.util.List.of(executable, "-S", socket.toString(), "-f", config.toString()));
        command.addAll(java.util.List.of(args));
        return command.toArray(String[]::new);
    }

    private Result run(String... args) {
        return run(Path.of(home), args);
    }

    private Result run(Path directory, String... args) {
        var builder = new ProcessBuilder(command(args)).directory(directory.toFile()).redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(environment);
        Process child = null;
        try {
            child = builder.start();
            try (var output = child.getInputStream()) {
                var read = new FutureTask<>(() -> output.readNBytes(8193));
                Thread.startVirtualThread(read);
                if (!child.waitFor(3, TimeUnit.SECONDS)) {
                    child.destroyForcibly();
                    throw unavailable();
                }
                var bytes = read.get(1, TimeUnit.SECONDS);
                if (bytes.length > 8192) throw unavailable();
                return new Result(child.exitValue(), new String(bytes, StandardCharsets.UTF_8));
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw unavailable();
        } finally {
            if (child != null && child.isAlive()) child.destroyForcibly();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not reach the local tmux server");
    }

    private record Result(int exit, String output) {}
}
