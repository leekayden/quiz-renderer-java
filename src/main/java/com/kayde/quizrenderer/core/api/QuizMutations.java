package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.util.Json;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Quiz changes through the web app's API. The server decides whether the
 * caller may change a quiz (its creator, or an admin) and refuses everyone
 * else with a 403.
 */
public final class QuizMutations {

    public record CreateInput(String title, String description, String subjectId,
                              String jsonContent, String feedbackMode, boolean isPublic,
                              String accessCode, List<String> groupIds, Instant expiresAt) {}

    public String create(String userId, CreateInput in) throws ApiException {
        Map<String, Object> body = new HashMap<>();
        put(body, "title", in.title());
        put(body, "description", in.description());
        put(body, "subjectId", in.subjectId());
        body.put("jsonContent", parse(in.jsonContent()));
        body.put("feedbackMode", in.feedbackMode());
        body.put("isPublic", in.isPublic());
        if (in.accessCode() != null && !in.accessCode().isBlank()) body.put("accessCode", in.accessCode());
        if (in.groupIds() != null) body.put("groupIds", in.groupIds());
        if (in.expiresAt() != null) body.put("expiresAt", in.expiresAt().toString());
        String id = Api.text(Api.post("/api/quizzes", body), "id");
        if (id == null) throw new ApiException(500, "The server did not record the quiz.");
        return id;
    }

    public record UpdateInput(String title, String description, String subjectId,
                              String jsonContent, String feedbackMode, Boolean isPublic,
                              String accessCode, List<String> groupIds) {}

    public void update(String quizId, UpdateInput in) throws ApiException {
        Map<String, Object> body = new HashMap<>();
        put(body, "title", in.title());
        put(body, "description", in.description());
        put(body, "subjectId", in.subjectId());
        if (in.jsonContent() != null) body.put("jsonContent", parse(in.jsonContent()));
        put(body, "feedbackMode", in.feedbackMode());
        if (in.isPublic() != null) body.put("isPublic", in.isPublic());
        if (in.groupIds() != null) body.put("groupIds", in.groupIds());

        // Only an admin is ever told a quiz's access code. When this caller
        // cannot see one and left the field empty, the code must stay as it
        // is, so it is left out of the request entirely.
        boolean typed = in.accessCode() != null && !in.accessCode().isBlank();
        if (typed) {
            body.put("accessCode", in.accessCode());
        } else if (in.accessCode() != null) {
            QuizDao.QuizDetail current = new QuizDao().findDetail(quizId);
            boolean hidden = current != null && current.row().locked() && current.row().accessCode() == null;
            if (!hidden) body.put("accessCode", "");
        }
        Api.patch("/api/quizzes/" + QuizDao.enc(quizId), body);
    }

    public void delete(String quizId) throws ApiException {
        deleteAll(List.of(quizId));
    }

    public void deleteAll(List<String> quizIds) throws ApiException {
        for (String id : quizIds) {
            Api.delete("/api/quizzes/" + QuizDao.enc(id));
        }
    }

    /** Archives a quiz now. Admins have a route for it; a creator edits the expiry. */
    public void expire(String quizId) throws ApiException {
        expireAll(List.of(quizId));
    }

    public void expireAll(List<String> quizIds) throws ApiException {
        for (String id : quizIds) {
            try {
                Api.post("/api/quizzes/" + QuizDao.enc(id) + "/expire", Map.of());
            } catch (ApiException e) {
                if (e.status() == 403) {
                    Api.patch("/api/quizzes/" + QuizDao.enc(id), Map.of("expiresAt", Instant.now().toString()));
                } else {
                    throw e;
                }
            }
        }
    }

    public void restore(String quizId, Instant newExpiresAt) throws ApiException {
        restoreAll(List.of(quizId), newExpiresAt);
    }

    /** The server restores to the end of the given day, local time. */
    public void restoreAll(List<String> quizIds, Instant newExpiresAt) throws ApiException {
        String day = DateTimeFormatter.ISO_LOCAL_DATE.format(
                newExpiresAt.atZone(ZoneId.systemDefault()));
        for (String id : quizIds) {
            Api.post("/api/quizzes/" + QuizDao.enc(id) + "/restore", Map.of("expiresAt", day));
        }
    }

    private static void put(Map<String, Object> body, String key, String value) {
        if (value != null) body.put(key, value);
    }

    /** The quiz document as JSON, whether it arrived as text or already parsed. */
    private static JsonNode parse(String json) {
        try {
            return Json.mapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("Quiz content is not valid JSON");
        }
    }
}
