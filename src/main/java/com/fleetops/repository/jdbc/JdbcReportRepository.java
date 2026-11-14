package com.fleetops.repository.jdbc;

import static com.fleetops.repository.jdbc.JdbcSupport.USER_COLUMNS;

import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.ReportRepository;
import java.sql.Connection;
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
 * JDBC implementation of {@link ReportRepository} (NFR-12, NFR-23).
 *
 * <p>Every statement is a {@link PreparedStatement} with parameters. The methods use
 * {@link DatabaseManager#getConnection()}, so they join a transaction opened with
 * {@link DatabaseManager#begin()} and otherwise commit on their own.
 */
public class JdbcReportRepository implements ReportRepository {

    private static final String SELECT_REPORT = "SELECT r.report_id, r.report_type, r.parameters, r.payload, "
            + "r.generated_at, " + USER_COLUMNS + " FROM reports r JOIN users u ON u.user_id = r.generated_by";
    private static final String SELECT_SNAPSHOT = "SELECT s.snapshot_id, s.name, s.payload, s.created_at, "
            + USER_COLUMNS + " FROM settings_snapshots s JOIN users u ON u.user_id = s.created_by";

    private final DatabaseManager db;

    /**
     * Creates the repository.
     *
     * @param db where connections come from
     */
    public JdbcReportRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    @Override
    public void saveReport(Report report) {
        save(report);
    }

    @Override
    public Report save(Report report) {
        Objects.requireNonNull(report, "report");
        JdbcSupport.requireSavedUser(report.getGeneratedBy(), "who generated the report");
        return JdbcSupport.execute(db, "The report could not be saved because of a database problem.", c -> {
            if (report.getReportId() == 0) {
                insertReport(c, report);
            } else {
                updateReport(c, report);
            }
            return report;
        });
    }

    private void insertReport(Connection c, Report report) throws SQLException {
        String sql = "INSERT INTO reports (generated_by, report_type, parameters, payload, generated_at) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, report.getGeneratedBy().getUserId());
            ps.setString(2, report.getReportType());
            ps.setString(3, report.getParameters());
            ps.setBytes(4, report.getPayload());
            ps.setObject(5, report.getGeneratedAt());
            ps.executeUpdate();
            report.setReportId(generatedKey(ps));
        }
    }

    private void updateReport(Connection c, Report report) throws SQLException {
        String sql = "UPDATE reports SET generated_by = ?, report_type = ?, parameters = ?, payload = ?, "
                + "generated_at = ? WHERE report_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, report.getGeneratedBy().getUserId());
            ps.setString(2, report.getReportType());
            ps.setString(3, report.getParameters());
            ps.setBytes(4, report.getPayload());
            ps.setObject(5, report.getGeneratedAt());
            ps.setInt(6, report.getReportId());
            requireOneRow(ps.executeUpdate(), "report");
        }
    }

    @Override
    public Optional<Report> findById(Integer id) {
        Objects.requireNonNull(id, "id");
        return JdbcSupport.execute(db, "The report could not be loaded because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT_REPORT + " WHERE r.report_id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(readReport(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Report> findAll() {
        return JdbcSupport.execute(db, "The reports could not be loaded because of a database problem.", c -> {
            List<Report> reports = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_REPORT + " ORDER BY r.report_id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    reports.add(readReport(rs));
                }
            }
            return reports;
        });
    }

    @Override
    public void delete(Integer id) {
        Objects.requireNonNull(id, "id");
        JdbcSupport.execute(db, "The report could not be deleted because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM reports WHERE report_id = ?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public void saveSnapshot(SettingsSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        JdbcSupport.requireSavedUser(snapshot.getCreatedBy(), "who created the snapshot");
        JdbcSupport.execute(db, "The settings snapshot could not be saved because of a database problem.", c -> {
            if (snapshot.getSnapshotId() == 0) {
                insertSnapshot(c, snapshot);
            } else {
                updateSnapshot(c, snapshot);
            }
            return null;
        });
    }

    private void insertSnapshot(Connection c, SettingsSnapshot snapshot) throws SQLException {
        String sql = "INSERT INTO settings_snapshots (created_by, name, payload, created_at) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, snapshot.getCreatedBy().getUserId());
            ps.setString(2, snapshot.getName());
            ps.setBytes(3, snapshot.getPayload());
            ps.setObject(4, snapshot.getCreatedAt());
            ps.executeUpdate();
            snapshot.setSnapshotId(generatedKey(ps));
        }
    }

    private void updateSnapshot(Connection c, SettingsSnapshot snapshot) throws SQLException {
        String sql = "UPDATE settings_snapshots SET created_by = ?, name = ?, payload = ?, created_at = ? "
                + "WHERE snapshot_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, snapshot.getCreatedBy().getUserId());
            ps.setString(2, snapshot.getName());
            ps.setBytes(3, snapshot.getPayload());
            ps.setObject(4, snapshot.getCreatedAt());
            ps.setInt(5, snapshot.getSnapshotId());
            requireOneRow(ps.executeUpdate(), "settings snapshot");
        }
    }

    @Override
    public Optional<SettingsSnapshot> findSnapshot(int snapshotId) {
        return JdbcSupport.execute(db, "The settings snapshot could not be loaded because of a database problem.",
                c -> {
                    try (PreparedStatement ps = c.prepareStatement(SELECT_SNAPSHOT + " WHERE s.snapshot_id = ?")) {
                        ps.setInt(1, snapshotId);
                        try (ResultSet rs = ps.executeQuery()) {
                            return rs.next() ? Optional.of(readSnapshot(rs)) : Optional.empty();
                        }
                    }
                });
    }

    @Override
    public List<SettingsSnapshot> findAllSnapshots() {
        return JdbcSupport.execute(db, "The settings snapshots could not be loaded because of a database problem.",
                c -> {
                    List<SettingsSnapshot> snapshots = new ArrayList<>();
                    try (PreparedStatement ps = c.prepareStatement(SELECT_SNAPSHOT + " ORDER BY s.snapshot_id");
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            snapshots.add(readSnapshot(rs));
                        }
                    }
                    return snapshots;
                });
    }

    private static Report readReport(ResultSet rs) throws SQLException {
        Report report = new Report();
        report.setReportId(rs.getInt("report_id"));
        report.setReportType(rs.getString("report_type"));
        report.setParameters(rs.getString("parameters"));
        report.setPayload(rs.getBytes("payload"));
        report.setGeneratedAt(rs.getObject("generated_at", LocalDateTime.class));
        report.setGeneratedBy(JdbcSupport.readUser(rs));
        return report;
    }

    private static SettingsSnapshot readSnapshot(ResultSet rs) throws SQLException {
        SettingsSnapshot snapshot = new SettingsSnapshot();
        snapshot.setSnapshotId(rs.getInt("snapshot_id"));
        snapshot.setName(rs.getString("name"));
        snapshot.setPayload(rs.getBytes("payload"));
        snapshot.setCreatedAt(rs.getObject("created_at", LocalDateTime.class));
        snapshot.setCreatedBy(JdbcSupport.readUser(rs));
        return snapshot;
    }

    private static int generatedKey(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("The database did not return the new id");
            }
            return keys.getInt(1);
        }
    }

    private static void requireOneRow(int rows, String what) {
        if (rows != 1) {
            throw new FleetOpsException("The " + what + " to update no longer exists.");
        }
    }
}
