package com.kayde.quizrenderer.core.offline;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.api.Api;
import com.kayde.quizrenderer.core.api.ApiException;
import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;
import com.kayde.quizrenderer.core.util.Json;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Offline mode: keep local copies (H2) of quizzes the server has recorded as
 * uplinked, take them without a connection, and upload finished attempts
 * through the web app's sync route. The server re-scores each one and, for
 * quizzes from an outside app, signs and sends the result itself.
 */
public final class UplinkService {

    private final LocalStore store = new LocalStore();

    /**
     * The quizzes the server lets this user keep for offline use: public
     * ones, ones assigned to them, and ones in an assigned group. Asking for
     * any other quiz is refused, so the offline screen offers only these.
     */
    public List<QuizDao.QuizRow> eligibleQuizzes() throws ApiException {
        List<QuizDao.QuizRow> out = new java.util.ArrayList<>();
        for (JsonNode q : Api.get("/api/uplink/eligible").path("quizzes")) {
            JsonNode json = q.path("jsonContent");
            out.add(new QuizDao.QuizRow(
                    Api.text(q, "id"), Api.text(q, "title"), Api.text(q, "description"),
                    null, null, json.path("questions").size(), null, false, null, null,
                    Api.instant(q, "expiresAt"), null, null, false, false));
        }
        return out;
    }

    /** Uplink a quiz: the server records it and returns the copy to keep. */
    public void uplink(String userId, String quizId) throws Exception {
        JsonNode body = Api.post("/api/uplink", Map.of("quizId", quizId));
        JsonNode quiz = body.path("quiz");
        if (!quiz.isObject()) throw new IllegalArgumentException("Quiz not found");
        store.saveUplinkedQuiz(userId, quizId, Api.text(quiz, "title"),
                Json.write(quiz.path("jsonContent")));
    }

    public void removeUplink(String userId, String quizId) throws Exception {
        store.deleteUplinkedQuiz(userId, quizId);
        try {
            Api.post("/api/uplink", Map.of("quizId", quizId, "pinned", false));
        } catch (ApiException ignored) {
            // The local copy is gone; the server drops its record next time
            // this is attempted, and it is harmless meanwhile.
        }
    }

    /** Local copy for offline taking; null when not uplinked. */
    public LocalStore.UplinkedQuiz localQuiz(String userId, String quizId) throws Exception {
        return store.uplinkedQuizzes(userId).stream()
                .filter(q -> q.quizId().equals(quizId)).findFirst().orElse(null);
    }

    /** Queue a finished offline attempt locally (scored offline for display). */
    public String saveOfflineAttempt(String userId, String quizId, Map<String, Object> responses,
                                     QuizJson quiz, Instant submittedAt) throws Exception {
        Scoring.Score score = Scoring.scoreAttempt(quiz, responses);
        return store.savePendingAttempt(userId, quizId,
                Json.write(responses), score.score(), submittedAt);
    }

    public record SyncStats(int synced, int failed) {}

    /** Push all of this user's unsynced offline attempts. */
    public SyncStats syncPending(String userId) throws Exception {
        List<LocalStore.PendingAttempt> pending = store.unsyncedAttempts(userId);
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
                attemptDao.insertSynced(userId, p.quizId(), quiz, responses, p.submittedAt());
                store.markSynced(p.localId());
                synced++;
            } catch (Exception e) {
                failed++;
            }
        }
        return new SyncStats(synced, failed);
    }
}
