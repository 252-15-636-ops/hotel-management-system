package com.hotelmanagement.repository;

import com.hotelmanagement.config.DatabaseConfig;
import com.hotelmanagement.exception.DatabaseOperationException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the HikariCP connection pool. The only singleton in the data layer
 * (see class-diagram notes in docs/uml/02-class-diagram.md).
 *
 * Usage: try (Connection c = ConnectionManager.getInstance().getConnection()) { ... }
 * Callers must close the connection; closing returns it to the pool.
 */
public final class ConnectionManager implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ConnectionManager.class.getName());
    private static volatile ConnectionManager instance;

    private final HikariDataSource dataSource;

    private ConnectionManager(DatabaseConfig config) {
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(config.getUrl());
        hc.setUsername(config.getUser());
        hc.setPassword(config.getPassword());
        hc.setPoolName("hms-pool");
        hc.setMaximumPoolSize(8);          // desktop app: a handful of concurrent background tasks
        hc.setMinimumIdle(2);
        hc.setConnectionTimeout(5_000);    // fail fast if MySQL is down
        hc.setIdleTimeout(300_000);
        hc.setAutoCommit(true);            // services opt into transactions explicitly
        hc.addDataSourceProperty("cachePrepStmts", "true");
        hc.addDataSourceProperty("prepStmtCacheSize", "250");
        hc.addDataSourceProperty("useServerPrepStmts", "true");
        this.dataSource = new HikariDataSource(hc);
    }

    /** Initialises the pool from the default configuration on first use. */
    public static ConnectionManager getInstance() throws DatabaseOperationException {
        if (instance == null) {
            synchronized (ConnectionManager.class) {
                if (instance == null) {
                    instance = new ConnectionManager(DatabaseConfig.load());
                }
            }
        }
        return instance;
    }

    /** Initialises the pool with explicit settings (used by tests). */
    public static synchronized ConnectionManager initialise(DatabaseConfig config) {
        if (instance != null) {
            instance.close();
        }
        instance = new ConnectionManager(config);
        return instance;
    }

    public Connection getConnection() throws DatabaseOperationException {
        try {
            return dataSource.getConnection();
        } catch (SQLException e) {
            LOG.log(Level.SEVERE, "Cannot obtain connection from pool", e);
            throw new DatabaseOperationException(
                    "Cannot connect to the database. Check that MySQL is running and db.properties is correct.", e);
        }
    }

    /** Lightweight health check used at start-up and by the dashboard status light. */
    public boolean isHealthy() {
        try (Connection c = getConnection()) {
            return c.isValid(2);
        } catch (DatabaseOperationException e) {
            return false;
        } catch (SQLException e) {
            return false;
        }
    }

    /** Closes the pool if it was started. Safe to call when the app never connected. */
    public static synchronized void shutdown() {
        if (instance != null) {
            instance.close();
            instance = null;
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
