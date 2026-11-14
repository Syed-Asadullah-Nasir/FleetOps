package com.fleetops.repository.jdbc;

import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * Helpers shared by the JDBC repositories: running work on a connection from {@link DatabaseManager}
 * with errors wrapped in {@link FleetOpsException}, and reading the user of a joined row.
 */
final class JdbcSupport {

    /** Columns of the user that a repository joins as {@code u}; read them with {@link #readUser(ResultSet)}. */
    static final String USER_COLUMNS = "u.user_id AS u_user_id, u.username AS u_username, "
            + "u.full_name AS u_full_name, u.role AS u_role, u.active AS u_active, "
            + "u.created_at AS u_created_at, u.failed_attempts AS u_failed_attempts, "
            + "u.locked_until AS u_locked_until, u.version AS u_version";

    private JdbcSupport() {
    }

    /** Work that uses a JDBC connection. */
    @FunctionalInterface
    interface SqlWork<R> {
        /**
         * Does the work.
         *
         * @param connection the connection to use
         * @return the result
         * @throws SQLException if a statement fails
         */
        R run(Connection connection) throws SQLException;
    }

    /**
     * Runs work on a connection. Inside a transaction opened with {@link DatabaseManager#begin()}
     * the work joins it; otherwise it runs on its own auto-commit connection. A failing statement
     * is reported as a {@link FleetOpsException}; the technical cause is kept for the log.
     *
     * @param db where connections come from
     * @param failureMessage what to tell the user if the work fails, in plain words
     * @param work the work
     * @param <R> the result type
     * @return what {@code work} returns
     */
    static <R> R execute(DatabaseManager db, String failureMessage, SqlWork<R> work) {
        try (Connection connection = db.getConnection()) {
            return work.run(connection);
        } catch (SQLException e) {
            throw new FleetOpsException(failureMessage, e);
        }
    }

    /**
     * Checks that an object refers to a user that was saved before.
     *
     * @param user the user, possibly {@code null}
     * @param what what the user is for, for example "who generated the report"
     * @throws IllegalArgumentException if the user is missing or not saved yet
     */
    static void requireSavedUser(User user, String what) {
        if (user == null || user.getUserId() == 0) {
            throw new IllegalArgumentException("A saved user is needed for " + what);
        }
    }

    /**
     * Reads the user from a row that selected {@link #USER_COLUMNS}. The password hash is not
     * selected, so it stays {@code null}.
     *
     * @param rs the result set, positioned on a row
     * @return the user without a password hash
     * @throws SQLException if a column cannot be read
     */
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
