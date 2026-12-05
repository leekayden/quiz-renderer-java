package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.util.Json;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Quiz reads through the web app's API. The server decides what the caller
 * may see: guests get public quizzes only, and an access code is never sent
 * to anyone but an admin.
 */
public final class QuizDao {

    public record QuizRow(
            String id, String title, String description, String subjectId, String subjectName,
            int questionCount, String feedbackMode, boolean isPublic, String accessCode,
            String sourceApp, Instant expiresAt, Instant createdAt,
            String creatorId, boolean canManage, boolean locked) {

        /** The fields every screen used before creators were recorded. */
        public QuizRow(String id, String title, String description, String subjectId, String subjectName,
                       int questionCount, String feedbackMode, boolean isPublic, String accessCode,
                       String sourceApp, Instant expiresAt, Instant createdAt) {
            this(id, title, description, subjectId, subjectName, questionCount, feedbackMode, isPublic,
                    accessCode, sourceApp, expiresAt, createdAt, null, false, accessCode != null);
        }
    }

    /**
     * Whether {@code user} is allowed to edit, restore or delete a quiz. The
     * server answers this per caller; here it only spares a pointless request.
     */
    public static boolean canManage(SessionUser user, QuizRow quiz) {
        return user != null && quiz != null && quiz.canManage();
    }

    public record GroupRef(String groupId, String name, String parentName) {}

    public record Page(List<QuizRow> rows, long total) {}

    public enum Status { ACTIVE, ARCHIVED, EXTERNAL }

    public record Filters(String subjectId, String groupId, String search, Status status,
                          int page, int limit, boolean guestsOnly) {}

    public Page page(Filters f) throws ApiException {
        String status = f.status == null ? "" : f.status.name().toLowerCase();
        JsonNode body = Api.get("/api/quizzes" + Api.query(Api.params(
                "status", status,
                "subjectId", f.subjectId,
                "groupId", f.groupId,
                "search", f.search,
                "page", Integer.toString(Math.max(f.page, 1)),
                "limit", Integer.toString(f.limit))));
        List<QuizRow> rows = new ArrayList<>();
        for (JsonNode q : body.path("quizzes")) {
            rows.add(row(q));
        }
        return new Page(rows, body.path("total").asLong(0));
    }

    public record Counts(long active, long archived, long external) {}

    public Counts counts(String subjectId, String groupId, String search, boolean guestsOnly)
            throws ApiException {
        JsonNode body = Api.get("/api/quizzes/status-counts" + Api.query(Api.params(
                "subjectId", subjectId, "groupId", groupId, "search", search)));
        return new Counts(body.path("active").asLong(0), body.path("archived").asLong(0),
                body.path("external").asLong(0));
    }

    public record QuizDetail(QuizRow row, String jsonContent, List<GroupRef> groups, boolean unlocked) {
        public QuizDetail(QuizRow row, String jsonContent, List<GroupRef> groups) {
            this(row, jsonContent, groups, row.accessCode() == null);
        }

        public com.kayde.quizrenderer.core.quiz.QuizJson quizJson() {
            try {
                return com.kayde.quizrenderer.core.quiz.QuizJson.fromNode(
                        Json.mapper().readTree(jsonContent));
            } catch (Exception e) {
                return new com.kayde.quizrenderer.core.quiz.QuizJson(
                        null, row.title(), row.description(), null, null, null, null, null, List.of());
            }
        }
    }

    /** Null when the quiz does not exist or is closed to this caller. */
    public QuizDetail findDetail(String quizId) throws ApiException {
        JsonNode quiz;
        try {
            quiz = Api.get("/api/quizzes/" + enc(quizId)).path("quiz");
        } catch (ApiException e) {
            if (e.status() == 404 || e.status() == 401) return null;
            throw e;
        }
        if (quiz.isMissingNode()) return null;
        return new QuizDetail(row(quiz), document(quiz), groups(quiz),
                Api.bool(quiz, "unlocked"));
    }

    /**
     * The quiz document as JSON text. The server sends it as a JSON object
     * (and leaves it out entirely while the quiz is locked), so it must be
     * serialised, not read as a text field: reading an object as text yields
     * an empty string and the quiz comes out with no questions.
     */
    private static String document(JsonNode quiz) {
        JsonNode json = quiz.get("jsonContent");
        if (json == null || json.isNull() || json.isMissingNode()) return null;
        return json.isTextual() ? json.asText() : json.toString();
    }

    /** Title-only lookup (window titles, pickers). */
    public String findTitle(String quizId) throws ApiException {
        try {
            return Api.text(Api.get("/api/quizzes/" + enc(quizId)).path("quiz"), "title");
        } catch (ApiException e) {
            if (e.status() == 404 || e.status() == 401) return null;
            throw e;
        }
    }

    /**
     * Offers an access code. The server compares it; a wrong code comes back
     * as {@code false} rather than an error, and the code itself is never
     * known here.
     */
    public boolean unlock(String quizId, String code) throws ApiException {
        try {
            Api.post("/api/quizzes/" + enc(quizId) + "/unlock", Map.of("code", code == null ? "" : code));
            return true;
        } catch (ApiException e) {
            if (e.status() == 403 || e.status() == 400 || e.status() == 404) return false;
            throw e;
        }
    }

    public record UserState(String inProgressAttemptId, int submittedCount, boolean uplinked) {}

    public UserState userState(String userId, String quizId) throws ApiException {
        JsonNode state = Api.get("/api/quizzes/" + enc(quizId) + "/user-state");
        return new UserState(Api.text(state.path("inProgressAttempt"), "id"),
                state.path("submittedAttempts").asInt(0), Api.bool(state, "isUplinked"));
    }

    private static QuizRow row(JsonNode q) {
        JsonNode subject = q.path("subject");
        String accessCode = Api.text(q, "accessCode");
        return new QuizRow(
                Api.text(q, "id"), Api.text(q, "title"), Api.text(q, "description"),
                Api.text(subject, "id"), Api.text(subject, "name"),
                q.path("questionCount").asInt(0), Api.text(q, "feedbackMode"),
                Api.bool(q, "isPublic"), accessCode, Api.text(q, "sourceApp"),
                Api.instant(q, "expiresAt"), Api.instant(q, "createdAt"),
                Api.text(q, "creatorId"), Api.bool(q, "canManage"),
                Api.bool(q, "hasAccessCode"));
    }

    private static List<GroupRef> groups(JsonNode quiz) {
        List<GroupRef> out = new ArrayList<>();
        for (JsonNode g : quiz.path("groups")) {
            out.add(new GroupRef(Api.text(g, "id"), Api.text(g, "name"), Api.text(g, "parentName")));
        }
        return out;
    }

    static String enc(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
