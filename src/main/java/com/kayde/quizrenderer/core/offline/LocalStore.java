package com.kayde.quizrenderer.core.offline;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Local offline store (H2, single file under the config dir) — the desktop
 * counterpart of the web app's IndexedDB: uplinked quiz payloads for
 * offline taking, and finished-but-unsynced attempts waiting to upload.
 */
public final class LocalStore {

    private static Connection conn;

    public synchronized static void init() throws Exception {
        if (conn != null) return;
        Path dir = com.kayde.quizrenderer.core.config.AppConfig.CONFIG_DIR;
        java.nio.file.Files.createDirectories(dir);
        conn = DriverManager.getConnection(
                "jdbc:h2:file:" + dir.resolve("local").toAbsolutePath().toFile()
                        .getAbsolutePath().replace('\\', '/')
                        + ";AUTO_SERVER=FALSE", "qrj", "");
        try (Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS uplinked_quizzes (
                        quizId VARCHAR(64) PRIMARY KEY,
                        title VARCHAR(255) NOT NULL,
                        jsonContent CLOB NOT NULL,
                        uplinkedAt TIMESTAMP NOT NULL
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS pending_attempts (
                        localId VARCHAR(64) PRIMARY KEY,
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

    public void saveUplinkedQuiz(String quizId, String title, String jsonContent) throws Exception {
        try (PreparedStatement st = c().prepareStatement("""
                MERGE INTO uplinked_quizzes (quizId, title, jsonContent, uplinkedAt)
                KEY (quizId) VALUES (?, ?, ?, ?)""")) {
            st.setString(1, quizId);
            st.setString(2, title);
            st.setString(3, jsonContent);
            st.setTimestamp(4, Timestamp.from(Instant.now()));
            st.executeUpdate();
        }
    }

    public void deleteUplinkedQuiz(String quizId) throws Exception {
        try (PreparedStatement st = c().prepareStatement(
                "DELETE FROM uplinked_quizzes WHERE quizId = ?")) {
            st.setString(1, quizId);
            st.executeUpdate();
        }
    }

    public List<UplinkedQuiz> uplinkedQuizzes() throws Exception {
        List<UplinkedQuiz> out = new ArrayList<>();
        try (Statement st = c().createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT quizId, title, jsonContent, uplinkedAt FROM uplinked_quizzes ORDER BY uplinkedAt DESC")) {
            while (rs.next()) {
                out.add(new UplinkedQuiz(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getTimestamp(4).toInstant()));
            }
        }
        return out;
    }

    public long uplinkStorageBytes() throws Exception {
        try (Statement st = c().createStatement();
             ResultSet rs = st.executeQuery("""
                     SELECT COALESCE(SUM(LENGTH(jsonContent)), 0) + 4096 FROM uplinked_quizzes""")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    // ── pending offline attempts ─────────────────────────────────────────

    public record PendingAttempt(String localId, String quizId, String responsesJson,
                                 Double score, Instant submittedAt) {}

    public String savePendingAttempt(String quizId, String responsesJson,
                                     double score, Instant submittedAt) throws Exception {
        String localId = com.kayde.quizrenderer.core.auth.Cuid2.next();
        try (PreparedStatement st = c().prepareStatement("""
                INSERT INTO pending_attempts (localId, quizId, responses, score, submittedAt, synced)
                VALUES (?, ?, ?, ?, ?, FALSE)""")) {
            st.setString(1, localId);
            st.setString(2, quizId);
            st.setString(3, responsesJson);
            st.setDouble(4, score);
            st.setTimestamp(5, Timestamp.from(submittedAt));
            st.executeUpdate();
        }
        return localId;
    }

    public List<PendingAttempt> unsyncedAttempts() throws Exception {
        List<PendingAttempt> out = new ArrayList<>();
        try (Statement st = c().createStatement();
             ResultSet rs = st.executeQuery("""
                     SELECT localId, quizId, responses, score, submittedAt
                     FROM pending_attempts WHERE synced = FALSE ORDER BY submittedAt""")) {
            while (rs.next()) {
                out.add(new PendingAttempt(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getObject(4) == null ? null : rs.getDouble(4),
                        rs.getTimestamp(5).toInstant()));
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
        return com.kayde.quizrenderer.core.util.Json.mapper().readValue(
                json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
    }
}
