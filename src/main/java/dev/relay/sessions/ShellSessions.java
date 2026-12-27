package dev.relay.sessions;

import dev.relay.RelaySettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public final class ShellSessions {
    private static final Logger AUDIT = LoggerFactory.getLogger("relay.audit");
    private final SessionStore store;
    private final Tmux tmux;
    private final int limit;

    ShellSessions(SessionStore store, Tmux tmux, RelaySettings settings) {
        this.store = store;
        this.tmux = tmux;
        limit = settings.maxSessions();
    }

    public synchronized List<Session> list(String owner) {
        var entries = store.list(owner);
        if (entries.isEmpty()) return entries;
        var active = tmux.active();
        var available = new ArrayList<Session>(entries.size());
        for (var entry : entries) {
            if (active.contains(entry.id().toString())) available.add(entry);
            else store.remove(owner, entry.id());
        }
        return available;
    }

    public synchronized boolean canAttach(String owner, UUID id) {
        return list(owner).stream().anyMatch(session -> session.id().equals(id));
    }

    synchronized Session create(String owner, String name, UUID projectId, Path directory) {
        name = name.strip();
        if (name.isEmpty() || name.length() > 64 || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a session name of 1 to 64 characters");
        }
        if (list(owner).size() >= limit) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The terminal session limit has been reached");
        }
        if (!tmux.available()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "tmux is not available");
        var session = new Session(UUID.randomUUID(), name, Instant.now(), projectId);
        if (!store.reserve(owner, session)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found");
        tmux.create(session.id(), directory);
        AUDIT.info("event=terminal_create session={}", session.id());
        return session;
    }

    synchronized void terminate(String owner, UUID id) {
        if (!canAttach(owner, id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Terminal session not found");
        tmux.terminate(id);
        store.remove(owner, id);
        AUDIT.info("event=terminal_terminate session={}", id);
    }

    public record Session(UUID id, String name, Instant createdAt, UUID projectId) {}
}
