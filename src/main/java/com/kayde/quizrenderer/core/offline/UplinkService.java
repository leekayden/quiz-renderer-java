package com.kayde.quizrenderer.core.offline;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * Offline mode: register UplinkEntry rows (server registry) + local copies
 * (H2), take quizzes from the local store, and sync finished attempts as
 * SYNCED_FROM_OFFLINE rows with re-scoring (web lib/uplink parity).
 */
public final class UplinkService {

    private final LocalStore store = new LocalStore();

    /** Uplink a quiz: server row first (if online), then the local copy. */
    public void uplink(String userId, String quizId) throws Exception {
        QuizDao.QuizDetail detail = new QuizDao().findDetail(quizId);
        if (detail == null) throw new IllegalArgumentException("Quiz not found");
        if (Database.healthy()) {
            try (Connection c = Database.connection();
                 PreparedStatement st = c.prepareStatement("""
                         INSERT INTO UplinkEntry (id, userId, quizId, uplinkAt)
                         VALUES (?, ?, ?, ?)
                         ON DUPLICATE KEY UPDATE uplinkAt = VALUES(uplinkAt)""")) {
                st.setString(1, com.kayde.quizrenderer.core.auth.Cuid2.next());
                st.setString(2, userId);
                st.setString(3, quizId);
                st.setTimestamp(4, Timestamp.from(Instant.now()));
                st.executeUpdate();
            }
        }
        store.saveUplinkedQuiz(quizId, detail.row().title(), detail.jsonContent());
    }

    public void removeUplink(String userId, String quizId) throws Exception {
        store.deleteUplinkedQuiz(quizId);
        if (Database.healthy()) {
            try (Connection c = Database.connection();
                 PreparedStatement st = c.prepareStatement(
                         "DELETE FROM UplinkEntry WHERE userId = ? AND quizId = ?")) {
                st.setString(1, userId);
                st.setString(2, quizId);
                st.executeUpdate();
            }
        }
    }

    /** Local copy for offline taking; null when not uplinked. */
    public LocalStore.UplinkedQuiz localQuiz(String quizId) throws Exception {
        return store.uplinkedQuizzes().stream()
                .filter(q -> q.quizId().equals(quizId)).findFirst().orElse(null);
    }

    /** Queue a finished offline attempt locally (scored offline for display). */
    public String saveOfflineAttempt(String quizId, java.util.Map<String, Object> responses,
                                     QuizJson quiz, Instant submittedAt) throws Exception {
        Scoring.Score score = Scoring.scoreAttempt(quiz, responses);
        return store.savePendingAttempt(quizId,
                com.kayde.quizrenderer.core.util.Json.write(responses),
                score.score(), submittedAt);
    }

    public record SyncStats(int synced, int failed) {}

    /** Push all unsynced offline attempts; re-scored before writing. */
    public SyncStats syncPending(String userId,
                                 com.kayde.quizrenderer.core.external.DeliveryService delivery) throws Exception {
        List<LocalStore.PendingAttempt> pending = store.unsyncedAttempts();
        int synced = 0;
        int failed = 0;
        AttemptDao attemptDao = new AttemptDao();
        QuizDao quizDao = new QuizDao();
        for (LocalStore.PendingAttempt p : pending) {
            try {
                QuizDao.QuizDetail detail = quizDao.findDetail(p.quizId());
                if (detail == null) throw new IllegalStateException("Quiz no longer exists");
                QuizJson quiz = detail.quizJson();
                var responses = LocalStore.parseResponses(p.responsesJson());
                String attemptId = attemptDao.insertSynced(userId, p.quizId(), quiz, responses, p.submittedAt());
                store.markSynced(p.localId());
                if (delivery != null && detail.row().sourceApp() != null) {
                    try {
                        delivery.queueResultDelivery(attemptId);
                    } catch (Exception ignored) {
                    }
                }
                synced++;
            } catch (Exception e) {
                failed++;
            }
        }
        return new SyncStats(synced, failed);
    }

    public SyncStats syncPending(String userId) throws Exception {
        return syncPending(userId, null);
    }
}
