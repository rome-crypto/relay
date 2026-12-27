package dev.relay.hosts;

import dev.relay.sessions.Tmux;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

@RestController
final class HostController {
    private final Tmux tmux;
    private final String hostname;

    HostController(Tmux tmux) {
        this.tmux = tmux;
        hostname = hostname();
    }

    @GetMapping("/api/health")
    Map<String, String> health() { return Map.of("status", "up"); }

    @GetMapping("/api/host")
    Host host() {
        return new Host("local", hostname, System.getProperty("os.name"), System.getProperty("os.arch"),
                "online", Map.of("terminal", tmux.available(), "git", installed("git"),
                        "tailscale", installed("tailscale"), "docker", installed("docker"),
                        "opencode", installed("opencode"), "codex", installed("codex"), "claude", installed("claude")));
    }

    private static boolean installed(String name) {
        return Arrays.stream(System.getenv().getOrDefault("PATH", "").split(":"))
                .filter(path -> !path.isBlank()).map(Path::of).filter(Path::isAbsolute)
                .map(directory -> directory.resolve(name))
                .anyMatch(path -> Files.isRegularFile(path) && Files.isExecutable(path));
    }

    private static String hostname() {
        try {
            String name = Files.readString(Path.of("/etc/hostname")).strip();
            if (!name.isBlank()) return name;
        } catch (IOException unavailable) {
            // A local host name isn't required to connect.
        }
        return "Local host";
    }

    record Host(String id, String name, String platform, String architecture,
                String state, Map<String, Boolean> capabilities) {}
}
