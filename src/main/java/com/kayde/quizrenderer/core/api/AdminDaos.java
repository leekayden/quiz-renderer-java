package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin screens' data through the web app's API. Every route here refuses
 * anyone who is not an admin with a 403, so the screens cannot be used to do
 * anything the server would not allow.
 */
public final class AdminDaos {

    // ── users ─────────────────────────────────────────────────────────────

    public record UserRow(String id, String name, String email, String role,
                          Instant createdAt, long attempts, long assignments, long uplinks) {}

    public List<UserRow> users() throws ApiException {
        List<UserRow> out = new ArrayList<>();
        for (JsonNode u : Api.get("/api/users")) {
            out.add(new UserRow(Api.text(u, "id"), Api.text(u, "name"), Api.text(u, "email"),
                    Api.text(u, "role"), Api.instant(u, "createdAt"),
                    Api.number(u, "attemptCount"), Api.number(u, "assignmentCount"),
                    Api.number(u, "uplinkCount")));
        }
        return out;
    }

    public void updateUserRole(String userId, String role) throws ApiException {
        if (!role.equals("ADMIN") && !role.equals("USER")) {
            throw new IllegalArgumentException("Invalid role");
        }
        Api.patch("/api/admin/users/" + QuizDao.enc(userId), Map.of("role", role));
    }

    // ── subjects ──────────────────────────────────────────────────────────

    public void createSubject(String name, String slug, String description) throws ApiException {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("slug", slug);
        if (description != null) body.put("description", description);
        Api.post("/api/admin/subjects", body);
    }

    public void updateSubject(String id, String name, String slug, String description) throws ApiException {
        Map<String, Object> body = new HashMap<>();
        if (name != null) body.put("name", name);
        if (slug != null) body.put("slug", slug);
        body.put("description", description);
        Api.patch("/api/admin/subjects/" + QuizDao.enc(id), body);
    }

    public void deleteSubject(String id) throws ApiException {
        Api.delete("/api/admin/subjects/" + QuizDao.enc(id));
    }

    // ── groups ────────────────────────────────────────────────────────────

    public void createGroup(String name, String description, String parentId, int sortOrder)
            throws ApiException {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        if (description != null) body.put("description", description);
        body.put("parentId", parentId);
        body.put("sortOrder", sortOrder);
        Api.post("/api/admin/groups", body);
    }

    public void updateGroup(String id, String name, String description, String parentId, int sortOrder)
            throws ApiException {
        Map<String, Object> body = new HashMap<>();
        if (name != null) body.put("name", name);
        body.put("description", description);
        body.put("parentId", parentId);
        body.put("sortOrder", sortOrder);
        Api.patch("/api/admin/groups/" + QuizDao.enc(id), body);
    }

    public void deleteGroup(String id) throws ApiException {
        Api.delete("/api/admin/groups/" + QuizDao.enc(id));
    }

    public void addQuizToGroup(String groupId, String quizId, int sortOrder) throws ApiException {
        Api.post("/api/admin/quizzes/" + QuizDao.enc(quizId) + "/groups",
                Map.of("groupId", groupId, "sortOrder", sortOrder));
    }

    public void removeQuizFromGroup(String groupId, String quizId) throws ApiException {
        Api.delete("/api/admin/quizzes/" + QuizDao.enc(quizId) + "/groups?groupId=" + QuizDao.enc(groupId));
    }

    public record GroupQuizRow(String quizId, String title, boolean archived) {}

    public List<GroupQuizRow> groupQuizzes(String groupId) throws ApiException {
        List<GroupQuizRow> out = new ArrayList<>();
        JsonNode body = Api.get("/api/groups/" + QuizDao.enc(groupId) + "/quizzes");
        for (JsonNode q : body.path("quizzes")) {
            out.add(new GroupQuizRow(Api.text(q, "id"), Api.text(q, "title"), Api.bool(q, "archived")));
        }
        return out;
    }

    // ── assignments ───────────────────────────────────────────────────────

    public record AdminAssignmentRow(String id, String userId, String userName,
                                     String quizId, String quizTitle,
                                     String groupId, String groupName,
                                     boolean isOptional, Instant dueAt, Instant createdAt) {}

    /** Every assignment. The server returns them all to an admin only. */
    public List<AdminAssignmentRow> allAssignments() throws ApiException {
        List<AdminAssignmentRow> out = new ArrayList<>();
        for (JsonNode a : Api.get("/api/assignments")) {
            out.add(new AdminAssignmentRow(
                    Api.text(a, "id"), Api.text(a, "userId"), Api.text(a.path("user"), "name"),
                    Api.text(a, "quizId"), Api.text(a.path("quiz"), "title"),
                    Api.text(a, "groupId"), Api.text(a.path("group"), "name"),
                    Api.bool(a, "isOptional"), Api.instant(a, "dueAt"), Api.instant(a, "createdAt")));
        }
        return out;
    }

    public void createAssignment(String userId, String quizId, String groupId,
                                 boolean isOptional, Instant dueAt) throws ApiException {
        if ((quizId == null) == (groupId == null)) {
            throw new IllegalArgumentException("Either a quiz or a group must be selected (not both)");
        }
        Api.post("/api/admin/assignments", assignmentBody(userId, quizId, groupId, isOptional, dueAt));
    }

    public void updateAssignment(String id, String userId, String quizId, String groupId,
                                 boolean isOptional, Instant dueAt) throws ApiException {
        Api.patch("/api/admin/assignments/" + QuizDao.enc(id),
                assignmentBody(userId, quizId, groupId, isOptional, dueAt));
    }

    private static Map<String, Object> assignmentBody(String userId, String quizId, String groupId,
                                                      boolean isOptional, Instant dueAt) {
        Map<String, Object> body = new HashMap<>();
        if (userId != null) body.put("userId", userId);
        body.put("quizId", quizId);
        body.put("groupId", groupId);
        body.put("isOptional", isOptional);
        body.put("dueAt", dueAt == null ? null : dueAt.toString());
        return body;
    }

    public void deleteAssignment(String id) throws ApiException {
        Api.delete("/api/admin/assignments/" + QuizDao.enc(id));
    }
}
