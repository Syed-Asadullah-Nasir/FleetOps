package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mysql.cj.jdbc.MysqlDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class DatabaseManagerTest {

    private DatabaseManager db;
    private Connection keepAlive;

    @BeforeEach
    void setUp() throws SQLException {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:dbm" + System.nanoTime() + ";MODE=MySQL");
        keepAlive = h2.getConnection();
        try (Statement st = keepAlive.createStatement()) {
            st.execute("CREATE TABLE item (id INT PRIMARY KEY, name VARCHAR(20))");
        }
        db = new DatabaseManager(h2);
    }

    @AfterEach
    void tearDown() throws SQLException {
        db.rollback();
        keepAlive.close();
    }

    private void insert(Connection c, int id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO item (id, name) VALUES (?, ?)")) {
            ps.setInt(1, id);
            ps.setString(2, "item" + id);
            ps.executeUpdate();
        }
    }

    private int count() throws SQLException {
        try (Statement st = keepAlive.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM item")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    void outsideATransactionEachConnectionAutoCommits() throws SQLException {
        try (Connection c = db.getConnection()) {
            assertTrue(c.getAutoCommit());
            insert(c, 1);
        }

        assertEquals(1, count());
        assertFalse(db.isInTransaction());
    }

    @Test
    void commitSavesAllStatementsOfTheTransaction() throws SQLException {
        db.begin();
        try (Connection c = db.getConnection()) {
            insert(c, 1);
        }
        try (Connection c = db.getConnection()) {
            insert(c, 2);
        }
        assertEquals(0, count(), "nothing is visible before the commit");

        db.commit();

        assertEquals(2, count());
        assertFalse(db.isInTransaction());
    }

    @Test
    void rollbackDiscardsAllStatementsOfTheTransaction() throws SQLException {
        db.begin();
        try (Connection c = db.getConnection()) {
            insert(c, 1);
            insert(c, 2);
        }

        db.rollback();

        assertEquals(0, count());
        assertFalse(db.isInTransaction());
    }

    @Test
    void aFailingStatementCanBeRolledBackWithoutLeavingPartialData() throws SQLException {
        db.begin();
        try (Connection c = db.getConnection()) {
            insert(c, 1);
            assertThrows(SQLException.class, () -> insert(c, 1), "duplicate key");
        }
        db.rollback();

        assertEquals(0, count());
    }

    @Test
    void insideATransactionTheSameConnectionIsReused() throws SQLException {
        db.begin();
        try (Connection a = db.getConnection(); Connection b = db.getConnection()) {
            assertFalse(a.getAutoCommit());
            assertEquals(a.getMetaData().getURL(), b.getMetaData().getURL());
            insert(a, 1);
            try (Statement st = b.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM item")) {
                rs.next();
                assertEquals(1, rs.getInt(1), "b sees a's uncommitted row, so it is the same connection");
            }
        }
        db.commit();
    }

    @Test
    void theTransactionConnectionCannotEndTheTransactionItself() throws SQLException {
        db.begin();
        try (Connection c = db.getConnection()) {
            assertThrows(IllegalStateException.class, c::commit);
            assertThrows(IllegalStateException.class, c::rollback);
            assertThrows(IllegalStateException.class, () -> c.setAutoCommit(true));
            c.close();
            assertFalse(c.isClosed(), "closing the view leaves the transaction open");
            assertEquals(c, c);
            assertNotSame(c, db.getConnection());
            assertEquals(System.identityHashCode(c), c.hashCode());
        }
        db.rollback();
    }

    @Test
    void beginTwiceOnOneThreadIsRejected() throws SQLException {
        db.begin();

        assertThrows(IllegalStateException.class, db::begin);
        db.rollback();
    }

    @Test
    void commitWithoutATransactionIsRejected() {
        assertThrows(IllegalStateException.class, db::commit);
    }

    @Test
    void rollbackWithoutATransactionDoesNothing() throws SQLException {
        db.rollback();

        assertFalse(db.isInTransaction());
    }

    @Test
    void eachThreadHasItsOwnTransaction() throws Exception {
        db.begin();
        AtomicBoolean otherThreadInTransaction = new AtomicBoolean(true);

        Thread other = new Thread(() -> otherThreadInTransaction.set(db.isInTransaction()));
        other.start();
        other.join();

        assertFalse(otherThreadInTransaction.get());
        db.rollback();
    }

    @Test
    void sqlErrorsFromTheConnectionArePassedOnUnchanged() throws SQLException {
        db.begin();
        try (Connection c = db.getConnection()) {
            assertThrows(SQLException.class, () -> c.prepareStatement("SELECT * FROM no_such_table"));
        }
        db.rollback();
    }

    @Test
    void fromConfigReadsUrlUserAndPassword() {
        DatabaseManager configured = DatabaseManager.fromConfig("db-test.properties");

        MysqlDataSource ds = (MysqlDataSource) configured.getDataSource();
        assertEquals("jdbc:mysql://localhost:3306/fleetops_test", ds.getURL());
        assertEquals("tester", ds.getUser());
    }

    @Test
    void fromConfigReadsAUtf8FileWithAByteOrderMark() {
        DatabaseManager configured = DatabaseManager.fromConfig("db-test-utf8-bom.properties");

        MysqlDataSource ds = (MysqlDataSource) configured.getDataSource();
        assertEquals("jdbc:mysql://localhost:3306/fleetops_test", ds.getURL(), "the first key is found behind the mark");
        assertEquals("t\u00e9ster", ds.getUser(), "non-ASCII text is read as UTF-8");
    }

    @Test
    void fromConfigExplainsAMissingFile() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> DatabaseManager.fromConfig("no-such-config.properties"));

        assertTrue(e.getMessage().contains("config.properties.example"), e.getMessage());
        assertTrue(e.getMessage().contains("next to the FleetOps jar"), e.getMessage());
    }

    @Test
    void fromConfigNamesAMissingSetting() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> DatabaseManager.fromConfig("db-test-incomplete.properties"));

        assertTrue(e.getMessage().contains("db.user"), e.getMessage());
    }

    @Test
    void aDataSourceIsRequired() {
        assertThrows(NullPointerException.class, () -> new DatabaseManager(null));
    }
}
