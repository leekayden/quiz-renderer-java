package com.kayde.quizrenderer.core.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/** Subjects and quiz groups (read side; admin CRUD lives in AdminDaos). */
public final class LookupDao {

    public record SubjectRow(String id, String name, String slug, String description, long quizCount) {}

    public List<SubjectRow> subjects() throws Exception {
        List<SubjectRow> out = new ArrayList<>();
        String sql = """
                SELECT s.id, s.name, s.slug, s.description,
                       (SELECT COUNT(*) FROM Quiz q WHERE q.subjectId = s.id
                          AND q.sourceApp IS NULL AND q.expiresAt > UTC_TIMESTAMP(3)) AS quizCount
                FROM Subject s ORDER BY s.name ASC""";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql);
             ResultSet rs = st.executeQuery()) {
            while (rs.next()) {
                out.add(new SubjectRow(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getLong(5)));
            }
        }
        return out;
    }

    public record GroupRow(String id, String name, String description, String parentId,
                           int sortOrder, long quizCount) {}

    public List<GroupRow> groups() throws Exception {
        List<GroupRow> out = new ArrayList<>();
        String sql = """
                SELECT g.id, g.name, g.description, g.parentId, g.sortOrder,
                       (SELECT COUNT(*) FROM QuizGroupMembership m WHERE m.groupId = g.id) AS quizCount
                FROM QuizGroup g
                ORDER BY g.sortOrder ASC, g.name ASC""";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql);
             ResultSet rs = st.executeQuery()) {
            while (rs.next()) {
                out.add(new GroupRow(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getInt(5), rs.getLong(6)));
            }
        }
        return out;
    }

    /** Flattened tree for pickers: depth-indented entries in hierarchy order. */
    public record GroupTreeNode(GroupRow group, int depth) {}

    public List<GroupTreeNode> groupTree() throws Exception {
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
