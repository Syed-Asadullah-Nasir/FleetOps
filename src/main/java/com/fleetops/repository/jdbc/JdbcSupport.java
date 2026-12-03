package com.fleetops.repository.jdbc;

import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

final class JdbcSupport {

    static final String USER_COLUMNS = "u.user_id AS u_user_id, u.username AS u_username, "
            + "u.full_name AS u_full_name, u.role AS u_role, u.active AS u_active, "
            + "u.created_at AS u_created_at, u.failed_attempts AS u_failed_attempts, "
            + "u.locked_until AS u_locked_until, u.version AS u_version";

    private JdbcSupport() {
    }

    @FunctionalInterface
    interface SqlWork<R> {
        R run(Connection connection) throws SQLException;
    }

    static <R> R execute(DatabaseManager db, String failureMessage, SqlWork<R> work) {
        try (Connection connection = db.getConnection()) {
            return work.run(connection);
        } catch (SQLException e) {
            throw new FleetOpsException(failureMessage, e);
        }
    }

    static void requireSavedUser(User user, String what) {
        if (user == null || user.getUserId() == 0) {
            throw new IllegalArgumentException("A saved user is needed for " + what);
        }
    }

    static User readUser(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("u_user_id"));
        user.setUsername(rs.getString("u_username"));
        user.setFullName(rs.getString("u_full_name"));
        user.setRole(com.fleetops.domain.enums.Role.valueOf(rs.getString("u_role")));
        user.setActive(rs.getBoolean("u_active"));
        user.setCreatedAt(rs.getObject("u_created_at", LocalDateTime.class));
        user.setFailedAttempts(rs.getInt("u_failed_attempts"));
        user.setLockedUntil(rs.getObject("u_locked_until", LocalDateTime.class));
        user.setVersion(rs.getInt("u_version"));
        return user;
    }
}
