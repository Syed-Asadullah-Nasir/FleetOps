package com.fleetops.repository.hibernate;

import com.fleetops.repository.jdbc.DatabaseManager;
import java.util.Objects;
import javax.sql.DataSource;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;

/** Builds and holds the Hibernate SessionFactory (NFR-23). */
public final class HibernateUtil {

    public static final String CONFIG_FILE = "hibernate.cfg.xml";

    private static SessionFactory sessionFactory;

    private HibernateUtil() {
    }

    /** Returns the application's session factory, building it on first use from config.properties. */
    public static synchronized SessionFactory getSessionFactory() {
        if (sessionFactory == null || sessionFactory.isClosed()) {
            sessionFactory = build(DatabaseManager.fromConfig().getDataSource());
        }
        return sessionFactory;
    }

    /** Builds a new session factory for the given data source. */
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

    /** Closes the shared session factory, if it was built. */
    public static synchronized void shutdown() {
        if (sessionFactory != null) {
            sessionFactory.close();
            sessionFactory = null;
        }
    }
}
