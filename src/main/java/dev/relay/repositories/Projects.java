package dev.relay.repositories;

import dev.relay.RelaySettings;
import dev.relay.storage.Database;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Service
public final class Projects {
    private static final int LIMIT = 32;
    private static final int FILE_LIMIT = 500;
    private final Path root;
    private final Database database;
    private final GitReader git;

    Projects(RelaySettings settings, Database database, GitReader git) {
        root = settings.projectRoot();
        this.database = database;
        this.git = git;
    }

    List<Project> list(String owner) {
        return database.use(connection -> {
            try (var query = connection.prepareStatement("SELECT id, path FROM project WHERE owner = ? ORDER BY path")) {
                query.setString(1, owner);
                try (var rows = query.executeQuery()) {
                    var projects = new ArrayList<Project>();
                    while (rows.next()) projects.add(Project.of(rows.getString(1), Path.of(rows.getString(2))));
                    return projects;
                }
            }
        });
    }

    synchronized Project add(String owner, String input) {
        Path path = repository(input);
        var existing = list(owner);
        if (existing.stream().anyMatch(project -> project.path().equals(path.toString()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This project is already saved");
        }
        if (existing.size() >= LIMIT) throw new ResponseStatusException(HttpStatus.CONFLICT, "The project limit has been reached");
        var project = Project.of(UUID.randomUUID().toString(), path);
        database.use(connection -> {
            try (var insert = connection.prepareStatement("INSERT INTO project (id, owner, path) VALUES (?, ?, ?)")) {
                insert.setString(1, project.id());
                insert.setString(2, owner);
                insert.setString(3, project.path());
                return insert.executeUpdate();
            }
        });
        return project;
    }

    void remove(String owner, UUID id) {
        int deleted = database.use(connection -> {
            try (var query = connection.prepareStatement("DELETE FROM project WHERE owner = ? AND id = ?")) {
                query.setString(1, owner);
                query.setString(2, id.toString());
                return query.executeUpdate();
            }
        });
        if (deleted == 0) throw notFound();
    }

    public Path directory(String owner, UUID id) {
        var saved = list(owner).stream().filter(project -> project.id().equals(id.toString())).findFirst()
                .orElseThrow(Projects::notFound);
        Path directory = repository(saved.path());
        if (!directory.toString().equals(saved.path())) throw invalidRepository();
        return directory;
    }

    Status status(String owner, UUID id) {
        var result = git.read(directory(owner, id), "status", "--porcelain=v1", "--branch", "-z",
                "--no-renames", "--untracked-files=normal", "--ignore-submodules=all");
        String[] parts = result.output().split("\0", -1);
        String branch = parts[0].startsWith("## ") ? parts[0].substring(3) : "";
        if (branch.startsWith("No commits yet on ")) branch = branch.substring("No commits yet on ".length());
        if (branch.startsWith("Initial commit on ")) branch = branch.substring("Initial commit on ".length());
        if (branch.equals("HEAD (no branch)")) branch = "";
        int tracking = branch.indexOf("...");
        if (tracking >= 0) branch = branch.substring(0, tracking);
        var files = new ArrayList<ChangedFile>();
        for (int i = 1; i < parts.length - 1 && files.size() < FILE_LIMIT; i++) {
            String entry = parts[i];
            if (entry.length() >= 4) files.add(new ChangedFile(entry.substring(3), entry.substring(0, 2)));
        }
        return new Status(branch, files, result.truncated() || parts.length - 2 > FILE_LIMIT);
    }

    Diff diff(String owner, UUID id, String path, boolean staged) {
        Path directory = directory(owner, id);
        try {
            Path relative = Path.of(path);
            if (path.isBlank() || relative.isAbsolute() || !relative.normalize().equals(relative)
                    || relative.startsWith("..") || relative.startsWith(".git") || relative.toString().equals(".")) {
                throw invalidPath();
            }
        } catch (InvalidPathException failure) {
            throw invalidPath();
        }
        var args = new ArrayList<>(List.of("diff", "--no-ext-diff", "--no-textconv", "--no-color", "--no-renames",
                "--ignore-submodules=all"));
        if (staged) args.add("--cached");
        args.add("--");
        args.add(path);
        var result = git.read(directory, args.toArray(String[]::new));
        return new Diff(result.output(), result.truncated());
    }

    private Path repository(String input) {
        try {
            if (input.isBlank() || input.codePoints().anyMatch(Character::isISOControl)) throw invalidRepository();
            Path workspace = root.toRealPath();
            Path path = workspace.resolve(input).toRealPath();
            Path metadata = path.resolve(".git");
            if (!path.startsWith(workspace) || path.getFileName() == null
                    || path.toString().codePoints().anyMatch(Character::isISOControl)
                    || !Files.isDirectory(metadata, NOFOLLOW_LINKS)
                    || !Files.isRegularFile(metadata.resolve("HEAD"), NOFOLLOW_LINKS)
                    || !Files.isDirectory(metadata.resolve("objects"), NOFOLLOW_LINKS)
                    || !Files.isDirectory(metadata.resolve("refs"), NOFOLLOW_LINKS)
                    || Files.exists(metadata.resolve("objects/info/alternates"), NOFOLLOW_LINKS)) throw invalidRepository();
            return path;
        } catch (IOException | InvalidPathException failure) {
            throw invalidRepository();
        }
    }

    private static ResponseStatusException invalidRepository() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a Git repository inside the project directory");
    }

    private static ResponseStatusException invalidPath() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid repository file path");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found");
    }

    record Project(String id, String name, String path) {
        static Project of(String id, Path path) { return new Project(id, path.getFileName().toString(), path.toString()); }
    }
    record ChangedFile(String path, String code) {}
    record Status(String branch, List<ChangedFile> files, boolean truncated) {}
    record Diff(String text, boolean truncated) {}
}
