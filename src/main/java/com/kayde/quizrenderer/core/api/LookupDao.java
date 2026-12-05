package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Subjects and quiz groups through the web app's API (admin changes live in AdminDaos). */
public final class LookupDao {

    public record SubjectRow(String id, String name, String slug, String description, long quizCount) {}

    public List<SubjectRow> subjects() throws ApiException {
        List<SubjectRow> out = new ArrayList<>();
        for (JsonNode s : Api.getCached("/api/subjects", Api.CACHE_TTL_MS)) {
            out.add(new SubjectRow(Api.text(s, "id"), Api.text(s, "name"), Api.text(s, "slug"),
                    Api.text(s, "description"), Api.number(s.path("_count"), "quizzes")));
        }
        return out;
    }

    public record GroupRow(String id, String name, String description, String parentId,
                           int sortOrder, long quizCount) {}

    public List<GroupRow> groups() throws ApiException {
        List<GroupRow> out = new ArrayList<>();
        for (JsonNode g : Api.getCached("/api/groups", Api.CACHE_TTL_MS)) {
            out.add(new GroupRow(Api.text(g, "id"), Api.text(g, "name"), Api.text(g, "description"),
                    Api.text(g, "parentId"), g.path("sortOrder").asInt(0),
                    Api.number(g.path("_count"), "memberships")));
        }
        return out;
    }

    /** Flattened tree for pickers: depth-indented entries in hierarchy order. */
    public record GroupTreeNode(GroupRow group, int depth) {}

    public List<GroupTreeNode> groupTree() throws ApiException {
        List<GroupRow> all = groups();
        List<GroupTreeNode> out = new ArrayList<>();
        appendChildren(all, null, 0, out);
        return out;
    }

    private void appendChildren(List<GroupRow> all, String parentId, int depth, List<GroupTreeNode> out) {
        for (GroupRow g : all) {
            boolean isChild = parentId == null ? g.parentId() == null : parentId.equals(g.parentId());
            if (isChild) {
                out.add(new GroupTreeNode(g, depth));
                appendChildren(all, g.id(), depth + 1, out);
            }
        }
    }
}
