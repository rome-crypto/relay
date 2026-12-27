package dev.relay.identity;

import dev.relay.storage.Database;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

@Component
final class OwnerAccounts implements UserDetailsService {
    private static final String OWNER = "owner";
    private final Database database;

    OwnerAccounts(Database database) { this.database = database; }

    boolean initialized() { return digest() != null; }

    private String digest() {
        return database.use(connection -> {
            try (var query = connection.prepareStatement("SELECT password_hash FROM owner WHERE username = ?")) {
                query.setString(1, OWNER);
                try (var row = query.executeQuery()) {
                    return row.next() ? row.getString(1) : null;
                }
            }
        });
    }

    boolean initialize(String digest) {
        return database.use(connection -> {
            try (var insert = connection.prepareStatement("INSERT INTO owner VALUES (?, ?) ON CONFLICT DO NOTHING")) {
                insert.setString(1, OWNER);
                insert.setString(2, digest);
                return insert.executeUpdate() == 1;
            }
        });
    }

    @Override public UserDetails loadUserByUsername(String username) {
        String digest = OWNER.equals(username) ? digest() : null;
        if (digest == null) throw new UsernameNotFoundException("Owner account unavailable");
        return User.withUsername(OWNER).password(digest).roles("OWNER").build();
    }
}
