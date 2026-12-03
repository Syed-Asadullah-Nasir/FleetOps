package com.fleetops.repository;

import com.fleetops.repository.hibernate.HibernateUtil;
import com.fleetops.repository.jdbc.DatabaseManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.h2.jdbcx.JdbcDataSource;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.context.internal.ThreadLocalSessionContext;

/** In-memory H2 database created from the real schema, shared by repository tests. */
public final class TestDatabase {

    private static final List<String> TABLES = List.of("users", "vessels", "ports", "navigable_area",
            "restricted_areas", "restricted_area_points", "voyages", "route_waypoints", "voyage_events", "alerts",
            "alert_rules", "incidents", "assistance_requests", "chat_messages", "system_settings", "audit_log",
            "reports", "settings_snapshots");

    private static TestDatabase instance;

    private final Connection keepAlive;
    private final SessionFactory sessionFactory;
    private final DatabaseManager databaseManager;

    private TestDatabase() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:repositories;MODE=MySQL;DB_CLOSE_DELAY=-1");
        keepAlive = dataSource.getConnection();
        runSchemaScript(keepAlive);
        sessionFactory = HibernateUtil.build(dataSource);
        databaseManager = new DatabaseManager(dataSource);
    }

    /** Returns the shared database, creating it on first use. */
    public static synchronized TestDatabase get() {
        if (instance == null) {
            try {
                instance = new TestDatabase();
            } catch (Exception e) {
                throw new IllegalStateException("Could not create the test database", e);
            }
        }
        return instance;
    }

    /** Returns the Hibernate session factory of the test database. */
    public SessionFactory sessionFactory() {
        return sessionFactory;
    }

    /** Returns the JDBC manager of the test database. */
    public DatabaseManager databaseManager() {
        return databaseManager;
    }

    /** Ends any session or transaction a previous test left on this thread and empties all tables. */
    public void reset() throws SQLException {
        Session leftOver = ThreadLocalSessionContext.unbind(sessionFactory);
        if (leftOver != null) {
            if (leftOver.getTransaction().isActive()) {
                leftOver.getTransaction().rollback();
            }
            leftOver.close();
        }
        if (databaseManager.isInTransaction()) {
            databaseManager.rollback();
        }
        try (Statement st = keepAlive.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            for (String table : TABLES) {
                st.execute("TRUNCATE TABLE " + table + " RESTART IDENTITY");
            }
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }

    /** Counts the rows of a table, outside any transaction of the code under test. */
    public int count(String table) throws SQLException {
        try (PreparedStatement ps = keepAlive.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** Like count() but without a checked exception, for use inside assertions. */
    public int countUnchecked(String table) {
        try {
            return count(table);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not count rows of " + table, e);
        }
    }

    private static void runSchemaScript(Connection connection) throws IOException, SQLException {
        String script;
        try (InputStream in = TestDatabase.class.getClassLoader().getResourceAsStream("db/schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("db/schema.sql is not on the classpath");
            }
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        StringBuilder withoutComments = new StringBuilder();
        for (String line : script.split("\n")) {
            if (!line.trim().startsWith("--")) {
                withoutComments.append(line).append('\n');
            }
        }
        try (Statement st = connection.createStatement()) {
            for (String sql : withoutComments.toString().split(";")) {
                if (!sql.isBlank()) {
                    st.execute(sql);
                }
            }
        }
    }
}
