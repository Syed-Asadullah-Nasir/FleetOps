package com.fleetops.repository.hibernate;

import com.fleetops.repository.jdbc.DatabaseManager;
import java.util.Objects;
import javax.sql.DataSource;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;

/**
 * Builds and holds the Hibernate {@link SessionFactory} (NFR-23).
 *
 * <p>The settings and the list of mapped classes come from {@value #CONFIG_FILE}. The database
 * connection comes from {@link DatabaseManager}, so Hibernate and plain JDBC use the same
 * database settings from {@code config.properties}.
 */
public final class HibernateUtil {

    /** Hibernate configuration file on the classpath. */
    public static final String CONFIG_FILE = "hibernate.cfg.xml";

    private static SessionFactory sessionFactory;

    private HibernateUtil() {
    }

    /**
     * Returns the application's session factory, building it on first use from
     * {@code config.properties}.
     *
     * @return the shared session factory
     * @throws IllegalStateException if {@code config.properties} is missing or incomplete
     */
    public static synchronized SessionFactory getSessionFactory() {
        if (sessionFactory == null || sessionFactory.isClosed()) {
            sessionFactory = build(DatabaseManager.fromConfig().getDataSource());
        }
        return sessionFactory;
    }

    /**
     * Builds a new session factory for the given data source with the settings and mappings of
     * {@value #CONFIG_FILE}. Used by {@link #getSessionFactory()} and by tests.
     *
     * @param dataSource where Hibernate gets its connections
     * @return a new session factory; the caller closes it
     */
    public static SessionFactory build(DataSource dataSource) {
        Objects.requireNonNull(dataSource, "dataSource");
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .configure(CONFIG_FILE)
                .applySetting(AvailableSettings.DATASOURCE, dataSource)
                .build();
        try {
            return new MetadataSources(registry).buildMetadata().buildSessionFactory();
        } catch (RuntimeException e) {
            StandardServiceRegistryBuilder.destroy(registry);
            throw e;
        }
    }

    /**
     * Closes the shared session factory, if it was built. The next call to
     * {@link #getSessionFactory()} builds a new one.
     */
    public static synchronized void shutdown() {
        if (sessionFactory != null) {
            sessionFactory.close();
            sessionFactory = null;
        }
    }
}
