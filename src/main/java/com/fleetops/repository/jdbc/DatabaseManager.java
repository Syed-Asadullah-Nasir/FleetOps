package com.fleetops.repository.jdbc;

import com.mysql.cj.jdbc.MysqlDataSource;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;
import javax.sql.DataSource;

/** Hands out JDBC connections and runs JDBC transactions (NFR-23, NFR-07). */
public class DatabaseManager {

    public static final String CONFIG_RESOURCE = "config.properties";
    public static final String URL_KEY = "db.url";
    public static final String USER_KEY = "db.user";
    public static final String PASSWORD_KEY = "db.password";
    private static final int BYTE_ORDER_MARK = '\uFEFF';

    private final DataSource dataSource;
    private final ThreadLocal<Connection> transaction = new ThreadLocal<>();

    /** Creates a manager for the given data source. */
    public DatabaseManager(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    /** Creates a manager for the MySQL database named in the configuration file. */
    public static DatabaseManager fromConfig() {
        return fromConfig(CONFIG_RESOURCE);
    }

    /** Creates a manager for the MySQL database described in a properties file on the classpath. */
    public static DatabaseManager fromConfig(String resource) {
        Properties settings = loadSettings(resource);
        MysqlDataSource mysql = new MysqlDataSource();
        mysql.setURL(required(settings, URL_KEY, resource));
        mysql.setUser(required(settings, USER_KEY, resource));
        mysql.setPassword(settings.getProperty(PASSWORD_KEY, ""));
        return new DatabaseManager(mysql);
    }

    private static Properties loadSettings(String resource) {
        ClassLoader loader = DatabaseManager.class.getClassLoader();
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Database settings not found: " + resource + ". Put it next to "
                        + "the FleetOps jar, or in src/main/resources when running from the source code. Copy "
                        + "config.properties.example to config.properties and enter your MySQL details.");
            }
            Properties settings = new Properties();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            reader.mark(1);
            if (reader.read() != BYTE_ORDER_MARK) {
                reader.reset();
            }
            settings.load(reader);
            return settings;
        } catch (IOException e) {
            throw new IllegalStateException("Database settings in " + resource + " could not be read.", e);
        }
    }

    private static String required(Properties settings, String key, String resource) {
        String value = settings.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Database setting '" + key + "' is missing in " + resource + ".");
        }
        return value.trim();
    }

    /** Returns the data source, for example so that Hibernate can use the same database. */
    public DataSource getDataSource() {
        return dataSource;
    }

    /** Returns a connection. */
    public Connection getConnection() throws SQLException {
        Connection current = transaction.get();
        return current != null ? transactionView(current) : dataSource.getConnection();
    }

    /** Tells whether a transaction is open on the calling thread. */
    public boolean isInTransaction() {
        return transaction.get() != null;
    }

    /** Starts a transaction on the calling thread. */
    public void begin() throws SQLException {
        if (transaction.get() != null) {
            throw new IllegalStateException("A transaction is already open on this thread.");
        }
        Connection connection = dataSource.getConnection();
        try {
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        transaction.set(connection);
    }

    /** Commits the transaction of the calling thread and ends it. */
    public void commit() throws SQLException {
        Connection connection = transaction.get();
        if (connection == null) {
            throw new IllegalStateException("There is no open transaction to commit.");
        }
        try {
            connection.commit();
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        } finally {
            end(connection);
        }
    }

    /** Rolls back the transaction of the calling thread and ends it. */
    public void rollback() throws SQLException {
        Connection connection = transaction.get();
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } finally {
            end(connection);
        }
    }

    private void end(Connection connection) throws SQLException {
        transaction.remove();
        try {
            connection.setAutoCommit(true);
        } finally {
            connection.close();
        }
    }

    private Connection transactionView(Connection target) {
        return (Connection) Proxy.newProxyInstance(DatabaseManager.class.getClassLoader(),
                new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "close":
                            return null;
                        case "commit", "setAutoCommit":
                            throw new IllegalStateException("Use DatabaseManager.commit() to end the transaction.");
                        case "rollback":
                            if (args == null) {
                                throw new IllegalStateException(
                                        "Use DatabaseManager.rollback() to end the transaction.");
                            }
                            break;
                        case "equals":
                            return proxy == args[0];
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        default:
                            break;
                    }
                    try {
                        return method.invoke(target, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
