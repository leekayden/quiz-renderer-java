package com.kayde.quizrenderer.cli;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Headless database sanity check: connects, counts the shared tables, exits
 * non-zero when the connection fails.
 */
final class DatabaseCheck {

    private static final String[] TABLES = {
            "User", "Session", "Account", "Verification", "Subject", "QuizGroup",
            "Quiz", "QuizGroupMembership", "QuizAssignment", "QuizAttempt",
            "UplinkEntry", "ExternalIdentity", "HandoffToken", "ResultDelivery"
    };

    private DatabaseCheck() {
    }

    static void run(AppConfig config) {
        if (!config.isConfigured()) {
            System.err.println("No database configured — edit " + AppConfig.CONFIG_FILE);
            System.exit(2);
        }
        Database.init(config);

        Map<String, Long> counts = new LinkedHashMap<>();
        try (Connection connection = Database.connection()) {
            for (String table : TABLES) {
                try (var statement = connection.createStatement();
                     ResultSet rows = statement.executeQuery(
                             "SELECT COUNT(*) FROM `" + table + "`")) {
                    rows.next();
                    counts.put(table, rows.getLong(1));
                }
            }
        } catch (Exception error) {
            System.err.println("Database check failed: " + error.getMessage());
            System.exit(1);
        }

        System.out.println("Connected to " + config.get("db.host", "?")
                + "/" + config.get("db.name", "?"));
        counts.forEach((table, count) -> System.out.printf("  %-22s %5d%n", table, count));
        System.out.println("OK");
        Database.shutdown();
    }
}
