package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Entry point. `--check` runs a headless connectivity sanity check (counts
 * per table) and exits; no arguments starts the Swing UI.
 */
public final class App {

    public static final String VERSION = "0.1.0";

    private static final String[] TABLES = {
            "User", "Session", "Account", "Verification", "Subject", "QuizGroup",
            "Quiz", "QuizGroupMembership", "QuizAssignment", "QuizAttempt",
            "UplinkEntry", "ExternalIdentity", "HandoffToken", "ResultDelivery"
    };

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();

        if (args.length > 0 && "--check".equals(args[0])) {
            runCheck(config);
            return;
        }

        javax.swing.SwingUtilities.invokeLater(() -> com.kayde.quizrenderer.ui.AppFrame.launch(config));
    }

    private static void runCheck(AppConfig config) {
        if (!config.isConfigured()) {
            System.err.println("Config not configured — edit " + AppConfig.CONFIG_FILE);
            System.exit(2);
        }
        Database.init(config);
        Map<String, Long> counts = new LinkedHashMap<>();
        try (Connection c = Database.connection()) {
            for (String table : TABLES) {
                try (var st = c.createStatement();
                     ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM `" + table + "`")) {
                    rs.next();
                    counts.put(table, rs.getLong(1));
                }
            }
        } catch (Exception e) {
            System.err.println("DB check FAILED: " + e.getMessage());
            System.exit(1);
        }
        System.out.println("Connected to " + config.get("db.host", "?") + "/" + config.get("db.name", "?"));
        counts.forEach((t, n) -> System.out.printf("  %-22s %5d%n", t, n));
        System.out.println("OK");
        Database.shutdown();
    }
}
