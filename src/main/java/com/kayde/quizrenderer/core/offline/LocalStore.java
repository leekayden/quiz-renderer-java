package com.kayde.quizrenderer.core.offline;

import com.kayde.quizrenderer.core.util.Json;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Local offline store (H2, single file under the config dir) — the desktop
 * counterpart of the web app's IndexedDB: uplinked quiz payloads for
 * offline taking, and finished-but-unsynced attempts waiting to upload.
 *
 * <p>Every row belongs to one account. Copies were once shared by every
 * account on the machine, so a second person could upload the first person's
 * attempts under their own name.
 */
public final class LocalStore {

    private static Connection conn;

    public synchronized static void init() throws Exception {
        if (conn != null) return;
        Path dir = com.kayde.quizrenderer.core.config.AppConfig.CONFIG_DIR;
        Files.createDirectories(dir);
        conn = DriverManager.getConnection(
                "jdbc:h2:file:" + dir.resolve("local").toAbsolutePath().toFile()
                        .getAbsolutePath().replace('\\', '/')
                        + ";AUTO_SERVER=FALSE", "qrj", "");
        try (Statement st = conn.createStatement()) {
            // Rows from before copies were per-account belong to nobody in
            // particular, so they are dropped rather than attributed.
            try {
                st.execute("ALTER TABLE pending_attempts ADD COLUMN IF NOT EXISTS userId VARCHAR(64)");
                st.execute("DELETE FROM pending_attempts WHERE userId IS NULL AND synced = FALSE");
            } catch (SQLException ignored) {
                // no table yet: created below with the column
            }
            try {
                st.execute("ALTER TABLE uplinked_quizzes ADD COLUMN IF NOT EXISTS userId VARCHAR(64)");
                st.execute("DELETE FROM uplinked_quizzes WHERE userId IS NULL");
            } catch (SQLException ignored) {
                // no table yet
            }
            st.execute("""
                    CREATE TABLE IF NOT EXISTS uplinked_quizzes (
                        userId VARCHAR(64),
                        quizId VARCHAR(64) NOT NULL,
                        title VARCHAR(255) NOT NULL,
                        jsonContent CLOB NOT NULL,
                        uplinkedAt TIMESTAMP NOT NULL
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS pending_attempts (
                        localId VARCHAR(64) PRIMARY KEY,
                        userId VARCHAR(64),
                        quizId VARCHAR(64) NOT NULL,
                        responses CLOB NOT NULL,
                        score DOUBLE,
                        submittedAt TIMESTAMP NOT NULL,
                        synced BOOLEAN NOT NULL DEFAULT FALSE
                    )""");
        }
    }

    private static Connection c() throws Exception {
        init();
        return conn;
    }

    // ── uplinked quizzes ─────────────────────────────────────────────────

    public record UplinkedQuiz(String quizId, String title, String jsonContent, Instant uplinkedAt) {}

    public void saveUplinkedQuiz(String userId, String quizId, String title, String jsonContent)
            throws Exception {
        deleteUplinkedQuiz(userId, quizId);
        try (PreparedStatement st = c().prepareStatement("""
                INSERT INTO uplinked_quizzes (userId, quizId, title, jsonContent, uplinkedAt)
                VALUES (?, ?, ?, ?, ?)""")) {
            st.setString(1, userId);
            st.setString(2, quizId);
            st.setString(3, title);
            st.setString(4, jsonContent);
            st.setTimestamp(5, Timestamp.from(Instant.now()));
            st.executeUpdate();
        }
    }

    public void deleteUplinkedQuiz(String userId, String quizId) throws Exception {
        try (PreparedStatement st = c().prepareStatement(
                "DELETE FROM uplinked_quizzes WHERE userId = ? AND quizId = ?")) {
            st.setString(1, userId);
            st.setString(2, quizId);
            st.executeUpdate();
        }
    }

    /** This user's offline copies, newest first. */
    public List<UplinkedQuiz> uplinkedQuizzes(String userId) throws Exception {
        List<UplinkedQuiz> out = new ArrayList<>();
        try (PreparedStatement st = c().prepareStatement(
                "SELECT quizId, title, jsonContent, uplinkedAt FROM uplinked_quizzes "
                        + "WHERE userId = ? ORDER BY uplinkedAt DESC")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new UplinkedQuiz(rs.getString(1), rs.getString(2),
                            rs.getString(3), rs.getTimestamp(4).toInstant()));
                }
            }
        }
        return out;
    }

    public long uplinkStorageBytes(String userId) throws Exception {
        try (PreparedStatement st = c().prepareStatement(
                     "SELECT COALESCE(SUM(LENGTH(jsonContent)), 0) FROM uplinked_quizzes WHERE userId = ?")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    // ── pending offline attempts ─────────────────────────────────────────

    public record PendingAttempt(String localId, String quizId, String responsesJson,
                                 Double score, Instant submittedAt) {}

    public String savePendingAttempt(String userId, String quizId, String responsesJson,
                                     double score, Instant submittedAt) throws Exception {
        String localId = UUID.randomUUID().toString();
        try (PreparedStatement st = c().prepareStatement("""
                INSERT INTO pending_attempts (localId, userId, quizId, responses, score, submittedAt, synced)
                VALUES (?, ?, ?, ?, ?, ?, FALSE)""")) {
            st.setString(1, localId);
            st.setString(2, userId);
            st.setString(3, quizId);
            st.setString(4, responsesJson);
            st.setDouble(5, score);
            st.setTimestamp(6, Timestamp.from(submittedAt));
            st.executeUpdate();
        }
        return localId;
    }

    /** Attempts this user finished offline that the server does not have yet. */
    public List<PendingAttempt> unsyncedAttempts(String userId) throws Exception {
        List<PendingAttempt> out = new ArrayList<>();
        try (PreparedStatement st = c().prepareStatement("""
                     SELECT localId, quizId, responses, score, submittedAt
                     FROM pending_attempts
                     WHERE synced = FALSE AND userId = ? ORDER BY submittedAt""")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new PendingAttempt(rs.getString(1), rs.getString(2), rs.getString(3),
                            rs.getObject(4) == null ? null : rs.getDouble(4),
                            rs.getTimestamp(5).toInstant()));
                }
            }
        }
        return out;
    }

    public void markSynced(String localId) throws Exception {
        try (PreparedStatement st = c().prepareStatement(
                "UPDATE pending_attempts SET synced = TRUE WHERE localId = ?")) {
            st.setString(1, localId);
            st.executeUpdate();
        }
    }

    public static Map<String, Object> parseResponses(String json) throws Exception {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        return Json.mapper().readValue(
                json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
    }
}
