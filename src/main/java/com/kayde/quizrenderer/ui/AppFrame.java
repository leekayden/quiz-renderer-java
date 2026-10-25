package com.kayde.quizrenderer.ui;

import com.formdev.flatlaf.FlatLightLaf;
import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;

import javax.swing.*;
import java.awt.*;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phase-1 placeholder window: boots FlatLaf, opens the pool, and shows live
 * table counts. Replaced by LoginFrame/MainFrame in later phases.
 */
public final class AppFrame {

    public static void launch(AppConfig config) {
        FlatLightLaf.setup();
        JFrame frame = new JFrame("Quiz Renderer Java " + App.VERSION);
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setSize(420, 480);
        frame.setLocationRelativeTo(null);

        DefaultListModel<String> model = new DefaultListModel<>();
        JList<String> list = new JList<>(model);
        list.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        list.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        frame.add(new JScrollPane(list), BorderLayout.CENTER);

        model.addElement("config: " + AppConfig.CONFIG_FILE);
        model.addElement("db: " + config.get("db.host", "?") + "/" + config.get("db.name", "?"));
        frame.setVisible(true);

        new SwingWorker<Map<String, Long>, Void>() {
            @Override
            protected Map<String, Long> doInBackground() {
                Map<String, Long> counts = new LinkedHashMap<>();
                if (!config.isConfigured()) return counts;
                Database.init(config);
                String[] tables = {"User", "Quiz", "QuizAttempt", "Subject", "QuizGroup",
                        "QuizAssignment", "UplinkEntry", "ResultDelivery"};
                try (Connection c = Database.connection()) {
                    for (String t : tables) {
                        try (var st = c.createStatement();
                             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM `" + t + "`")) {
                            rs.next();
                            counts.put(t, rs.getLong(1));
                        }
                    }
                } catch (Exception e) {
                    counts.put("ERROR: " + e.getMessage(), -1L);
                }
                return counts;
            }

            @Override
            protected void done() {
                try {
                    Map<String, Long> counts = get();
                    if (counts.isEmpty()) {
                        model.addElement("config not configured — edit the file above");
                    } else {
                        counts.forEach((t, n) -> model.addElement(String.format("%-20s %5d", t, n)));
                    }
                } catch (Exception e) {
                    model.addElement("failed: " + e.getMessage());
                }
            }
        }.execute();
    }
}
