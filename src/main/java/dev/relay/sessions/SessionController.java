package dev.relay.sessions;

import dev.relay.repositories.Projects;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@RestController
final class SessionController {
    private final ShellSessions sessions;
    private final Projects projects;

    SessionController(ShellSessions sessions, Projects projects) {
        this.sessions = sessions;
        this.projects = projects;
    }

    @GetMapping("/api/sessions")
    List<ShellSessions.Session> list(Principal owner) { return sessions.list(owner.getName()); }

    @PostMapping("/api/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    ShellSessions.Session create(Principal owner, @RequestParam String name,
                                 @RequestParam(required = false) UUID projectId) {
        String identity = owner.getName();
        Path directory = projectId == null ? Path.of(System.getProperty("user.home")) : projects.directory(identity, projectId);
        return sessions.create(identity, name, projectId, directory);
    }

    @DeleteMapping("/api/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void terminate(Principal owner, @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean confirm) {
        if (!confirm) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confirm that the terminal should be ended");
        sessions.terminate(owner.getName(), id);
    }
}
