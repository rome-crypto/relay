package dev.relay.repositories;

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
import java.util.List;
import java.util.UUID;

@RestController
final class ProjectController {
    private final Projects projects;

    ProjectController(Projects projects) { this.projects = projects; }

    @GetMapping("/api/projects")
    List<Projects.Project> list(Principal owner) { return projects.list(owner.getName()); }

    @PostMapping("/api/projects")
    @ResponseStatus(HttpStatus.CREATED)
    Projects.Project add(Principal owner, @RequestParam String path) { return projects.add(owner.getName(), path); }

    @DeleteMapping("/api/projects/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(Principal owner, @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean confirm) {
        if (!confirm) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confirm that the project should be removed");
        projects.remove(owner.getName(), id);
    }

    @GetMapping("/api/projects/{id}/status")
    Projects.Status status(Principal owner, @PathVariable UUID id) { return projects.status(owner.getName(), id); }

    @GetMapping("/api/projects/{id}/diff")
    Projects.Diff diff(Principal owner, @PathVariable UUID id, @RequestParam String path,
                      @RequestParam(defaultValue = "false") boolean staged) {
        return projects.diff(owner.getName(), id, path, staged);
    }
}
