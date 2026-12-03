package com.fleetops.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fleetops.repository.hibernate.HibernateUtil;
import com.fleetops.repository.jdbc.DatabaseManager;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class MySqlConnectionTest {

    private static String jdbcVersion;

    @BeforeAll
    static void requireConfig() {
        assumeTrue(MySqlConnectionTest.class.getClassLoader().getResource(DatabaseManager.CONFIG_RESOURCE) != null,
                "config.properties not found; skipping the MySQL connection check");
    }

    @AfterAll
    static void closeHibernate() {
        HibernateUtil.shutdown();
    }

    @Test
    void jdbcConnectionReportsTheMySqlVersion() throws Exception {
        DatabaseManager db = DatabaseManager.fromConfig();

        try (Connection c = db.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT VERSION()")) {
            rs.next();
            jdbcVersion = rs.getString(1);
        }

        System.out.println("MySQL version (JDBC):      " + jdbcVersion);
        assertFalse(jdbcVersion.isBlank());
    }

    @Test
    void hibernateSessionReportsTheMySqlVersion() throws Exception {
        String version = HibernateUtil.getSessionFactory().fromSession(
                session -> session.createNativeQuery("SELECT VERSION()", String.class).getSingleResult());

        System.out.println("MySQL version (Hibernate): " + version);
        assertFalse(version.isBlank());
        if (jdbcVersion != null) {
            assertEquals(jdbcVersion, version);
        }
    }
}
