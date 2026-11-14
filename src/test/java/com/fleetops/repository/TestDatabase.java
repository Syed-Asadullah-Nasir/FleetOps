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

/**
 * One in-memory H2 database (MySQL mode) created from the real {@code db/schema.sql} and shared by
 * all repository tests, because starting Hibernate takes several seconds. Call {@link #reset()}
 * before each test to empty all tables.
 */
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

    /**
     * Returns the shared database, creating it on first use.
     *
     * @return the shared test database
     */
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

    /**
     * Returns the Hibernate session factory of the test database.
     *
     * @return the session factory
     */
    public SessionFactory sessionFactory() {
        return sessionFactory;
    }

    /**
     * Returns the JDBC manager of the test database.
     *
     * @return the database manager
     */
    public DatabaseManager databaseManager() {
        return databaseManager;
    }

    /**
     * Ends any session or transaction a previous test left on this thread and empties all tables.
     *
     * @throws SQLException if the tables cannot be emptied
     */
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

    /**
     * Counts the rows of a table, outside any transaction of the code under test.
     *
     * @param table the table name
     * @return the number of rows
     * @throws SQLException if the count fails
     */
    public int count(String table) throws SQLException {
        try (PreparedStatement ps = keepAlive.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /**
     * Like {@link #count(String)} but without a checked exception, for use inside assertions.
     *
     * @param table the table name
     * @return the number of rows
     */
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
