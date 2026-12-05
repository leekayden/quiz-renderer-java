package com.kayde.quizrenderer.core.db;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Single small Hikari pool over the shared MySQL. Short-lived connections,
 * fail-fast connect timeout so UI code can flip into offline mode instead of
 * hanging. The schema belongs to Prisma — this app only ever issues DML.
 */
public final class Database {

    private static HikariDataSource pool;

    private Database() {}

    public static synchronized void init(AppConfig config) {
        if (pool != null) return;
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(config.jdbcUrl());
        hc.setUsername(config.dbUser());
        hc.setPassword(config.dbPassword());
        hc.setMaximumPoolSize(4);
        hc.setMinimumIdle(1);
        hc.setConnectionTimeout(5000);       // fail fast → offline banner
        hc.setValidationTimeout(3000);
        hc.setKeepaliveTime(30_000);
        hc.setMaxLifetime(25 * 60_000);
        hc.setPoolName("quiz-renderer-java");
        pool = new HikariDataSource(hc);
    }

    public static Connection connection() throws SQLException {
        if (pool == null) {
            throw new SQLException(I18n.tr("database.notInitialised"));
        }
        return pool.getConnection();
    }

    /** Cheap liveness probe used by the status bar / sync service. */
    public static boolean healthy() {
        if (pool == null || pool.isClosed()) return false;
        try (Connection c = pool.getConnection();
             var st = c.createStatement();
             var rs = st.executeQuery("SELECT 1")) {
            return rs.next();
        } catch (SQLException e) {
            return false;
        }
    }

    public static synchronized void shutdown() {
        if (pool != null && !pool.isClosed()) {
            pool.close();
        }
        pool = null;
    }
}
