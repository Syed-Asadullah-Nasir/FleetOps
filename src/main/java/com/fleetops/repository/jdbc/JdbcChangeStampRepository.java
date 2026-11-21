package com.fleetops.repository.jdbc;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.repository.ChangeStamp;
import com.fleetops.repository.ChangeStampRepository;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * JDBC implementation of {@link ChangeStampRepository} (NFR-12, NFR-23). One statement, with no parameters,
 * reads one row: for each watched table the row count, the highest id and a sum that moves when a row is
 * changed. Each table is read once (a single aggregate pass), so on the sizes of this system the cost is
 * negligible even once a second. A query timeout keeps a stuck database from piling up probes.
 */
public class JdbcChangeStampRepository implements ChangeStampRepository {

    /** How long one probe may take before the database gives up, in seconds. */
    static final int QUERY_TIMEOUT_SECONDS = 5;

    /** Table, id column and the expression whose sum moves when a row changes, for one group. */
    private record Watched(ChangeSource source, String table, String idColumn, String changes) {
    }

    /** Every save of an entity with a {@code version} column raises it; the ports have none, so their fields count. */
    private static final String PORT_CHANGES = "SUM(lat) + SUM(lng) + SUM(CASE WHEN active THEN 1 ELSE 0 END)"
            + " + SUM(CHAR_LENGTH(name)) + SUM(CHAR_LENGTH(COALESCE(country, '')))";

    private static final List<Watched> WATCHED = List.of(
            new Watched(ChangeSource.ALERTS, "alerts", "alert_id", "SUM(version)"),
            new Watched(ChangeSource.INCIDENTS, "incidents", "incident_id", "SUM(version)"),
            new Watched(ChangeSource.REQUESTS, "assistance_requests", "request_id", "SUM(version)"),
            new Watched(ChangeSource.CHAT, "chat_messages", "message_id", "0"),
            new Watched(ChangeSource.VESSELS, "vessels", "vessel_id", "SUM(version)"),
            new Watched(ChangeSource.VOYAGES, "voyages", "voyage_id", "SUM(version)"),
            new Watched(ChangeSource.ZONES, "restricted_areas", "restricted_area_id", "SUM(version)"),
            new Watched(ChangeSource.PORTS, "ports", "port_id", PORT_CHANGES));

    private static final String SQL = buildSql();

    private final DatabaseManager db;

    /**
     * Creates the repository.
     *
     * @param db where connections come from
     */
    public JdbcChangeStampRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /** One derived table per group, each with one row, joined side by side: {@code c0, m0, x0, c1, m1, x1, ...}. */
    private static String buildSql() {
        StringBuilder select = new StringBuilder("SELECT ");
        StringBuilder from = new StringBuilder(" FROM ");
        for (int i = 0; i < WATCHED.size(); i++) {
            Watched w = WATCHED.get(i);
            select.append(i == 0 ? "" : ", ").append("s").append(i).append(".c, s").append(i).append(".m, s").append(i)
                    .append(".x");
            from.append(i == 0 ? "" : ", ").append("(SELECT COUNT(*) AS c, COALESCE(MAX(").append(w.idColumn())
                    .append("), 0) AS m, COALESCE(").append(w.changes()).append(", 0) AS x FROM ").append(w.table())
                    .append(") s").append(i);
        }
        return select.append(from).toString();
    }

    @Override
    public ChangeStamp read() {
        return JdbcSupport.execute(db, "The changes could not be read because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(SQL)) {
                ps.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    Map<ChangeSource, ChangeStamp.Mark> marks = new EnumMap<>(ChangeSource.class);
                    for (int i = 0; i < WATCHED.size(); i++) {
                        int column = 3 * i;
                        marks.put(WATCHED.get(i).source(), new ChangeStamp.Mark(rs.getLong(column + 1),
                                rs.getLong(column + 2), rs.getString(column + 3)));
                    }
                    return new ChangeStamp(marks);
                }
            }
        });
    }
}
