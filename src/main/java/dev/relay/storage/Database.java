package dev.relay.storage;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

@Component
public final class Database {
    private static final List<String> MIGRATIONS = List.of("001-initial.sql", "002-projects.sql");
    private final String url;

    Database(StateDirectory state) throws SQLException, IOException {
        url = "jdbc:sqlite:" + state.path("relay.sqlite3");
        try (var connection = open(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            int version;
            try (var row = statement.executeQuery("PRAGMA user_version")) {
                version = row.getInt(1);
            }
            if (version < 0 || version > MIGRATIONS.size()) {
                throw new IllegalStateException("Unsupported Relay database version: " + version);
            }
            while (version < MIGRATIONS.size()) {
                try (var sql = Database.class.getResourceAsStream("/db/" + MIGRATIONS.get(version))) {
                    if (sql == null) throw new IllegalStateException("Missing database migration");
                    for (String command : new String(sql.readAllBytes(), StandardCharsets.UTF_8).split(";")) {
                        if (!command.isBlank()) statement.executeUpdate(command);
                    }
                }
                statement.executeUpdate("PRAGMA user_version = " + ++version);
            }
            connection.commit();
        }
    }

    private Connection open() throws SQLException {
        var connection = DriverManager.getConnection(url);
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 3000");
            return connection;
        } catch (SQLException failure) {
            connection.close();
            throw failure;
        }
    }

    public <T> T use(Operation<T> operation) {
        try (var connection = open()) {
            return operation.execute(connection);
        } catch (SQLException failure) {
            throw new IllegalStateException("Relay database operation failed", failure);
        }
    }

    @FunctionalInterface
    public interface Operation<T> {
        T execute(Connection connection) throws SQLException;
    }
}
