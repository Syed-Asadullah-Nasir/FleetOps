package com.fleetops.repository.jdbc;

import com.fleetops.repository.PresenceRepository;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC implementation of {@link PresenceRepository} (NFR-12): one column of the users table, {@code last_seen_at},
 * read and written with prepared statements, outside the Hibernate entity so that it takes no part in optimistic
 * locking.
 */
public class JdbcPresenceRepository implements PresenceRepository {

    private static final String FAILURE = "The time of the last Dispatcher login could not be read or saved because "
            + "of a database problem.";

    private final DatabaseManager db;

    /**
     * Creates the repository.
     *
     * @param db where connections come from
     */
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
