package com.fleetops.repository.jdbc;

import com.fleetops.repository.PresenceRepository;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of PresenceRepository on users.last_seen_at (NFR-12). */
public class JdbcPresenceRepository implements PresenceRepository {

    private static final String FAILURE = "The time of the last Dispatcher login could not be read or saved because "
            + "of a database problem.";

    private final DatabaseManager db;

    /** Creates the repository. */
    public JdbcPresenceRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    @Override
    public Optional<LocalDateTime> latestDispatcherPresence() {
        return JdbcSupport.execute(db, FAILURE, c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT MAX(last_seen_at) FROM users WHERE role = 'DISPATCHER'");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.ofNullable(rs.getObject(1, LocalDateTime.class)) : Optional.empty();
            }
        });
    }

    @Override
    public void recordPresence(int userId, LocalDateTime at) {
        Objects.requireNonNull(at, "at");
        JdbcSupport.execute(db, FAILURE, c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET last_seen_at = ? WHERE user_id = ?")) {
                ps.setObject(1, at);
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
            return Boolean.TRUE;
        });
    }
}
