package com.fleetops.repository.jdbc;

import static com.fleetops.repository.jdbc.JdbcSupport.USER_COLUMNS;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.repository.AuditLogRepository;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC implementation of {@link AuditLogRepository} (NFR-12, NFR-13).
 *
 * <p>It exists so that an audit entry can be written in the same JDBC transaction as other JDBC work, for
 * example a settings restore (NFR-07); the Hibernate implementation cannot join such a transaction. The
 * methods use {@link DatabaseManager#getConnection()}, so they join a transaction opened with
 * {@link DatabaseManager#begin()} and otherwise commit on their own.
 *
 * <p>The audit log is append-only: an entry can be added and read, but not changed or deleted.
 */
public class JdbcAuditLogRepository implements AuditLogRepository {

    private static final String SELECT_ENTRY = "SELECT a.audit_id, a.entity_type, a.entity_id, a.action, "
            + "a.old_value, a.new_value, a.logged_at, " + USER_COLUMNS
            + " FROM audit_log a JOIN users u ON u.user_id = a.user_id";

    private final DatabaseManager db;

    /**
     * Creates the repository.
     *
     * @param db where connections come from
     */
    public JdbcAuditLogRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    @Override
    public List<AuditLog> findByEntity(AuditEntityType type, int id) {
        Objects.requireNonNull(type, "type");
        return JdbcSupport.execute(db, "The audit log could not be loaded because of a database problem.", c -> {
            List<AuditLog> entries = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_ENTRY
                    + " WHERE a.entity_type = ? AND a.entity_id = ? ORDER BY a.logged_at, a.audit_id")) {
                ps.setString(1, type.name());
                ps.setInt(2, id);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        entries.add(read(rs));
                    }
                }
            }
            return entries;
        });
    }

    @Override
    public List<AuditLog> findRecent(AuditEntityType type, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        String where = type == null ? "" : " WHERE a.entity_type = ?";
        return JdbcSupport.execute(db, "The audit log could not be loaded because of a database problem.", c -> {
            List<AuditLog> entries = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_ENTRY + where
                    + " ORDER BY a.logged_at DESC, a.audit_id DESC LIMIT ?")) {
                int next = 1;
                if (type != null) {
                    ps.setString(next++, type.name());
                }
                ps.setInt(next, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        entries.add(read(rs));
                    }
                }
            }
            return entries;
        });
    }

    @Override
    public Optional<AuditLog> findById(Integer id) {
        Objects.requireNonNull(id, "id");
        return JdbcSupport.execute(db, "The audit log could not be loaded because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT_ENTRY + " WHERE a.audit_id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(read(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<AuditLog> findAll() {
        return JdbcSupport.execute(db, "The audit log could not be loaded because of a database problem.", c -> {
            List<AuditLog> entries = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_ENTRY + " ORDER BY a.logged_at, a.audit_id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(read(rs));
                }
            }
            return entries;
        });
    }

    /**
     * Adds a new entry. The id and time of the entry are set; the time stays as the entry carries it.
     *
     * @param entry a new entry (id 0) with a saved user
     * @return the same entry, now with its id
     * @throws IllegalArgumentException if the entry was saved before, or its user is missing or not saved
     */
    @Override
    public AuditLog save(AuditLog entry) {
        Objects.requireNonNull(entry, "entry");
        if (entry.getAuditId() != 0) {
            throw new IllegalArgumentException("An audit entry cannot be changed once it is saved");
        }
        JdbcSupport.requireSavedUser(entry.getUser(), "who made the change");
        String sql = "INSERT INTO audit_log (user_id, entity_type, entity_id, action, old_value, new_value, "
                + "logged_at) VALUES (?, ?, ?, ?, ?, ?, ?)";
        return JdbcSupport.execute(db, "The audit entry could not be saved because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, entry.getUser().getUserId());
                ps.setString(2, entry.getEntityType().name());
                ps.setInt(3, entry.getEntityId());
                ps.setString(4, entry.getAction());
                ps.setString(5, entry.getOldValue());
                ps.setString(6, entry.getNewValue());
                ps.setObject(7, entry.getLoggedAt());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("The database did not return the new id");
                    }
                    entry.setAuditId(keys.getInt(1));
                }
            }
            return entry;
        });
    }

    /**
     * Not supported: the audit log is append-only.
     *
     * @param id ignored
     * @throws UnsupportedOperationException always
     */
    @Override
    public void delete(Integer id) {
        throw new UnsupportedOperationException("Audit entries cannot be deleted");
    }

    private static AuditLog read(ResultSet rs) throws SQLException {
        AuditLog entry = new AuditLog();
        entry.setAuditId(rs.getInt("audit_id"));
        entry.setEntityType(AuditEntityType.valueOf(rs.getString("entity_type")));
        entry.setEntityId(rs.getInt("entity_id"));
        entry.setAction(rs.getString("action"));
        entry.setOldValue(rs.getString("old_value"));
        entry.setNewValue(rs.getString("new_value"));
        entry.setLoggedAt(rs.getObject("logged_at", LocalDateTime.class));
        entry.setUser(JdbcSupport.readUser(rs));
        return entry;
    }
}
