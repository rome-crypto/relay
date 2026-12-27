package dev.relay;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties("relay")
public record RelaySettings(
        Path dataDir,
        String origin,
        boolean allowInsecureLoopback,
        boolean secureCookie,
        Duration loginLifetime,
        int maxSessions,
        String tmux,
        Path projectRoot) {

    public RelaySettings {
        URI uri = URI.create(origin);
        boolean localHttp = "http".equals(uri.getScheme())
                && uri.getHost() != null
                && Set.of("127.0.0.1", "localhost").contains(uri.getHost())
                && allowInsecureLoopback;
        if (uri.getHost() == null || uri.getRawUserInfo() != null || !uri.getRawPath().isEmpty()
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (!"https".equals(uri.getScheme()) && !localHttp) || (!secureCookie && !localHttp)) {
            throw new IllegalArgumentException("Use an exact HTTPS origin; HTTP is allowed only for explicit loopback development");
        }
        if (maxSessions < 1 || maxSessions > 16 || loginLifetime.isZero() || loginLifetime.isNegative()
                || loginLifetime.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("Relay session limits are outside the allowed range");
        }
        dataDir = dataDir.toAbsolutePath().normalize();
        projectRoot = projectRoot.toAbsolutePath().normalize();
    }
}
