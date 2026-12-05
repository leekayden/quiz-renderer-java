package com.kayde.quizrenderer.core.db;

import com.kayde.quizrenderer.core.auth.Cuid2;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Attempt lifecycle: create (abandoning any open attempt first, in one
 * transaction), draft persistence, submit with server-side re-scoring, and
 * the lists used by the attempts view and dashboard.
 */
public final class AttemptDao {

    public record AttemptRow(String id, String userId, String quizId, String status,
                             Double score, Map<String, Object> responses,
                             Instant startedAt, Instant submittedAt) {}

    /** Creates a new attempt; any IN_PROGRESS attempt for the pair is abandoned. */
    public AttemptRow create(String userId, String quizId) throws Exception {
        String id = Cuid2.next();
        Instant now = Instant.now();
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            try (PreparedStatement st = c.prepareStatement("""
                    UPDATE QuizAttempt SET status = 'ABANDONED', updatedAt = ?
                    WHERE userId = ? AND quizId = ? AND status = 'IN_PROGRESS'""")) {
                st.setTimestamp(1, Timestamp.from(now));
                st.setString(2, userId);
                st.setString(3, quizId);
                st.executeUpdate();
            }
            try (PreparedStatement st = c.prepareStatement("""
                    INSERT INTO QuizAttempt (id, userId, quizId, status, responses, startedAt, updatedAt)
                    VALUES (?, ?, ?, 'IN_PROGRESS', CAST('{}' AS JSON), ?, ?)""")) {
                st.setString(1, id);
                st.setString(2, userId);
                st.setString(3, quizId);
                st.setTimestamp(4, Timestamp.from(now));
                st.setTimestamp(5, Timestamp.from(now));
                st.executeUpdate();
            }
            c.commit();
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
        return new AttemptRow(id, userId, quizId, "IN_PROGRESS", null, Map.of(), now, null);
    }

    /** Fire-and-forget draft persistence (desktop advantage over the web app). */
    public void saveDraft(String attemptId, Map<String, Object> responses) {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "UPDATE QuizAttempt SET responses = CAST(? AS JSON), updatedAt = ? WHERE id = ?")) {
            st.setString(1, com.kayde.quizrenderer.core.util.Json.write(responses));
            st.setTimestamp(2, Timestamp.from(Instant.now()));
            st.setString(3, attemptId);
            st.executeUpdate();
        } catch (Exception ignored) {
            // Draft saves are best-effort; submit persists the final copy.
        }
    }

    public AttemptRow find(String attemptId) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("SELECT * FROM QuizAttempt WHERE id = ?")) {
            st.setString(1, attemptId);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? row(rs) : null;
            }
        }
    }

    /** Latest open attempt for a user+quiz (resume flow), or null. */
    public AttemptRow findInProgress(String userId, String quizId) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT * FROM QuizAttempt
                     WHERE userId = ? AND quizId = ? AND status = 'IN_PROGRESS'
                     ORDER BY COALESCE(updatedAt, startedAt) DESC, startedAt DESC LIMIT 1""")) {
            st.setString(1, userId);
            st.setString(2, quizId);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? row(rs) : null;
            }
        }
    }

    public record SubmitResult(double score, int correctCount) {}

    /** Re-scores in Java (server-side integrity parity) and marks SUBMITTED. */
    public SubmitResult submit(String userId, String attemptId, QuizJson quiz,
                               Map<String, Object> responses) throws Exception {
        Scoring.Score score = Scoring.scoreAttempt(quiz, responses);
        try (Connection c = Database.connection()) {
            try (PreparedStatement st = c.prepareStatement("""
                    UPDATE QuizAttempt
                    SET responses = CAST(? AS JSON), score = ?, status = 'SUBMITTED',
                        submittedAt = ?, updatedAt = ?
                    WHERE id = ? AND userId = ? AND status = 'IN_PROGRESS'""")) {
                st.setString(1, com.kayde.quizrenderer.core.util.Json.write(responses));
                st.setDouble(2, score.score());
                st.setTimestamp(3, Timestamp.from(Instant.now()));
                st.setTimestamp(4, Timestamp.from(Instant.now()));
                st.setString(5, attemptId);
                st.setString(6, userId);
                int updated = st.executeUpdate();
                if (updated != 1) {
                    throw new IllegalStateException("Already submitted");
                }
            }
        }
        return new SubmitResult(score.score(), score.correctCount());
    }

    /** Synced-from-offline insert (Phase 10); re-scored before writing. */
    public String insertSynced(String userId, String quizId, QuizJson quiz,
                               Map<String, Object> responses, Instant submittedAt) throws Exception {
        Scoring.Score score = Scoring.scoreAttempt(quiz, responses);
        String id = Cuid2.next();
        Instant now = Instant.now();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO QuizAttempt (id, userId, quizId, status, score, responses, startedAt, submittedAt, updatedAt)
                     VALUES (?, ?, ?, 'SYNCED_FROM_OFFLINE', ?, CAST(? AS JSON), ?, ?, ?)""")) {
            st.setString(1, id);
            st.setString(2, userId);
            st.setString(3, quizId);
            st.setDouble(4, score.score());
            st.setString(5, com.kayde.quizrenderer.core.util.Json.write(responses));
            st.setTimestamp(6, Timestamp.from(submittedAt));
            st.setTimestamp(7, Timestamp.from(submittedAt));
            st.setTimestamp(8, Timestamp.from(now));
            st.executeUpdate();
        }
        return id;
    }

    /** Attempts for the "My Attempts" list (quiz title included). */
    public List<AttemptListRow> listForUser(String userId, int limit) throws Exception {
        List<AttemptListRow> out = new ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT a.id, a.quizId, a.status, a.score, a.startedAt, a.submittedAt, q.title
                     FROM QuizAttempt a JOIN Quiz q ON q.id = a.quizId
                     WHERE a.userId = ?
                     ORDER BY COALESCE(a.submittedAt, a.startedAt) DESC
                     LIMIT ?""")) {
            st.setString(1, userId);
            st.setInt(2, limit);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new AttemptListRow(
                            rs.getString("id"), rs.getString("quizId"), rs.getString("status"),
                            rs.getObject("score") == null ? null : rs.getDouble("score"),
                            toInstant(rs.getTimestamp("startedAt")),
                            toInstant(rs.getTimestamp("submittedAt")),
                            rs.getString("title")));
                }
            }
        }
        return out;
    }

    public record AttemptListRow(String id, String quizId, String status, Double score,
                                 Instant startedAt, Instant submittedAt, String quizTitle) {}

    /** Review lookup: the attempt plus its quiz payload (review screens). */
    public record ReviewBundle(AttemptRow attempt, QuizDao.QuizDetail quizDetail) {}

    public ReviewBundle findForReview(String userId, String attemptId) throws Exception {
        AttemptRow attempt = find(attemptId);
        if (attempt == null || !attempt.userId().equals(userId)) return null;
        return new ReviewBundle(attempt, new QuizDao().findDetail(attempt.quizId()));
    }

    private static Instant toInstant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static AttemptRow row(ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> responses = Map.of();
        try {
            String json = rs.getString("responses");
            if (json != null && !json.isBlank()) {
                responses = com.kayde.quizrenderer.core.util.Json.mapper().readValue(
                        json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            }
        } catch (Exception ignored) {
        }
        return new AttemptRow(
                rs.getString("id"), rs.getString("userId"), rs.getString("quizId"),
                rs.getString("status"),
                rs.getObject("score") == null ? null : rs.getDouble("score"),
                responses, toInstant(rs.getTimestamp("startedAt")),
                toInstant(rs.getTimestamp("submittedAt")));
    }
}
