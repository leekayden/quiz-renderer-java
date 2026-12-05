package com.kayde.quizrenderer.core.api;

import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Attempt lifecycle through the web app's API: create, save a draft, submit
 * (the server scores), and the lists the attempts view and dashboard use.
 */
public final class AttemptDao {

    public record AttemptRow(String id, String userId, String quizId, String status,
                             Double score, Map<String, Object> responses,
                             Instant startedAt, Instant submittedAt) {}

    /** Creates a new attempt; the server abandons any open attempt for the pair. */
    public AttemptRow create(String userId, String quizId) throws ApiException {
        JsonNode body = Api.post("/api/quizzes/" + QuizDao.enc(quizId) + "/attempts", Map.of());
        String id = Api.text(body, "id");
        return new AttemptRow(id, userId, quizId, "IN_PROGRESS", null, Map.of(), Instant.now(), null);
    }

    /** Fire-and-forget draft persistence (desktop advantage over the web app). */
    public void saveDraft(String attemptId, Map<String, Object> responses) {
        try {
            Api.patch("/api/attempts/" + QuizDao.enc(attemptId), Map.of("responses", responses));
        } catch (Exception ignored) {
            // Draft saves are best-effort; submit persists the final copy.
        }
    }

    public AttemptRow find(String attemptId) throws ApiException {
        JsonNode attempt = Api.get("/api/attempts/" + QuizDao.enc(attemptId)).path("attempt");
        return attempt.isMissingNode() ? null : row(attempt);
    }

    /** Latest open attempt for a user+quiz (resume flow), or null. */
    public AttemptRow findInProgress(String userId, String quizId) throws ApiException {
        String id = new QuizDao().userState(userId, quizId).inProgressAttemptId();
        return id == null ? null : find(id);
    }

    /** What the server did about sending the result to the outside app. */
    public record Delivery(String status, String app) {}

    public record SubmitResult(double score, int correctCount, Delivery delivery) {}

    /** Submits the answers; the server scores them and returns the result. */
    public SubmitResult submit(String userId, String attemptId, QuizJson quiz,
                               Map<String, Object> responses) throws ApiException {
        JsonNode body = Api.post("/api/attempts/" + QuizDao.enc(attemptId) + "/submit",
                Map.of("responses", responses));
        double score = body.path("score").asDouble(0);
        int correct = quiz == null ? 0 : Scoring.scoreAttempt(quiz, responses).correctCount();
        JsonNode delivery = body.path("delivery");
        return new SubmitResult(score, correct, delivery.isObject()
                ? new Delivery(Api.text(delivery, "status"), Api.text(delivery, "app")) : null);
    }

    /** Synced-from-offline insert; the server re-scores before writing. */
    public String insertSynced(String userId, String quizId, QuizJson quiz,
                               Map<String, Object> responses, Instant submittedAt) throws ApiException {
        Map<String, Object> body = new HashMap<>();
        body.put("quizId", quizId);
        body.put("responses", responses);
        body.put("score", Scoring.scoreAttempt(quiz, responses).score());
        body.put("submittedAt", submittedAt == null ? null : submittedAt.toString());
        body.put("localId", "desktop-" + UUID.randomUUID());
        String attemptId = Api.text(Api.post("/api/attempts/sync", body), "attemptId");
        if (attemptId == null) throw new ApiException(500, "The server did not record the attempt.");
        return attemptId;
    }

    public record AttemptListRow(String id, String quizId, String status, Double score,
                                 Instant startedAt, Instant submittedAt, String quizTitle) {}

    /** Attempts for the "My Attempts" list (quiz title included). */
    public List<AttemptListRow> listForUser(String userId, int limit) throws ApiException {
        List<AttemptListRow> out = new ArrayList<>();
        for (JsonNode a : Api.get("/api/attempts").path("attempts")) {
            Instant submitted = Api.instant(a, "submittedAt");
            Instant started = Api.instant(a, "startedAt");
            Double score = Api.decimal(a, "score");
            out.add(new AttemptListRow(Api.text(a, "id"), Api.text(a, "quizId"), Api.text(a, "status"),
                    score, started, submitted, Api.text(a.path("quiz"), "title")));
        }
        out.sort(Comparator.comparing((AttemptListRow a) -> a.submittedAt() != null ? a.submittedAt() : a.startedAt(),
                Comparator.nullsLast(Comparator.reverseOrder())));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /** Review lookup: the attempt plus its quiz payload (review screens). */
    public record ReviewBundle(AttemptRow attempt, QuizDao.QuizDetail quizDetail) {}

    public ReviewBundle findForReview(String userId, String attemptId) throws ApiException {
        AttemptRow attempt = find(attemptId);
        if (attempt == null || !attempt.userId().equals(userId)) return null;
        return new ReviewBundle(attempt, new QuizDao().findDetail(attempt.quizId()));
    }

    private static AttemptRow row(JsonNode a) {
        return new AttemptRow(
                Api.text(a, "id"), Api.text(a, "userId"), Api.text(a, "quizId"), Api.text(a, "status"),
                Api.decimal(a, "score"), Api.map(a, "responses"),
                Api.instant(a, "startedAt"), Api.instant(a, "submittedAt"));
    }
}
