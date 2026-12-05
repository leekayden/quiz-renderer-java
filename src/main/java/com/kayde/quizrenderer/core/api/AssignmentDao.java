package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Assignment and uplink reads for the signed-in user. */
public final class AssignmentDao {

    public record AssignmentRow(String id, String userId, String quizId, String groupId,
                                boolean isOptional, Instant dueAt,
                                String quizTitle, String groupName, String quizExpiresAt) {}

    /** A user's assignments with quiz/group context, soonest due first. */
    public List<AssignmentRow> assignmentRows() throws ApiException {
        List<AssignmentRow> out = new ArrayList<>();
        for (JsonNode a : Api.get("/api/assignments")) {
            out.add(new AssignmentRow(
                    Api.text(a, "id"), Api.text(a, "userId"), Api.text(a, "quizId"),
                    Api.text(a, "groupId"), Api.bool(a, "isOptional"), Api.instant(a, "dueAt"),
                    Api.text(a.path("quiz"), "title"), Api.text(a.path("group"), "name"),
                    Api.text(a.path("quiz"), "expiresAt")));
        }
        out.sort(Comparator.comparing(AssignmentRow::dueAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    /** A user's assignments. The server already returns only the caller's. */
    public List<AssignmentRow> forUser(String userId) throws ApiException {
        return assignmentRows();
    }

    public record UplinkRow(String quizId, String title, Instant uplinkAt) {}

    public List<UplinkRow> uplinksForUser(String userId) throws ApiException {
        List<UplinkRow> out = new ArrayList<>();
        for (JsonNode u : Api.get("/api/uplink")) {
            out.add(new UplinkRow(Api.text(u, "quizId"), Api.text(u.path("quiz"), "title"),
                    Api.instant(u, "uplinkAt")));
        }
        return out;
    }
}
