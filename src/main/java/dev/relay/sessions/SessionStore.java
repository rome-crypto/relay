package dev.relay.sessions;

import dev.relay.storage.Database;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
final class SessionStore {
    private final Database database;

    SessionStore(Database database) { this.database = database; }

    List<ShellSessions.Session> list(String owner) {
        return database.use(connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT id, name, created_at, project_id FROM terminal_session WHERE owner = ? ORDER BY created_at DESC, id
                    """)) {
                query.setString(1, owner);
                try (var rows = query.executeQuery()) {
                    var entries = new ArrayList<ShellSessions.Session>();
                    while (rows.next()) {
                        String project = rows.getString(4);
                        entries.add(new ShellSessions.Session(UUID.fromString(rows.getString(1)), rows.getString(2),
                                Instant.parse(rows.getString(3)), project == null ? null : UUID.fromString(project)));
                    }
                    return entries;
                }
            }
        });
    }

    boolean reserve(String owner, ShellSessions.Session session) {
        return database.use(connection -> {
            try (var insert = connection.prepareStatement("""
                    INSERT INTO terminal_session (id, owner, name, created_at, project_id)
                    SELECT ?, ?, ?, ?, ? WHERE ? IS NULL OR EXISTS (SELECT 1 FROM project WHERE owner = ? AND id = ?)
                    """)) {
                String project = session.projectId() == null ? null : session.projectId().toString();
                insert.setString(1, session.id().toString());
                insert.setString(2, owner);
                insert.setString(3, session.name());
                insert.setString(4, session.createdAt().toString());
                insert.setString(5, project);
                insert.setString(6, project);
                insert.setString(7, owner);
                insert.setString(8, project);
                return insert.executeUpdate() == 1;
            }
        });
    }

    void remove(String owner, UUID id) {
        database.use(connection -> {
            try (var delete = connection.prepareStatement("DELETE FROM terminal_session WHERE owner = ? AND id = ?")) {
                delete.setString(1, owner);
                delete.setString(2, id.toString());
                delete.executeUpdate();
                return null;
            }
        });
    }
}
