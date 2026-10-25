package com.kayde.quizrenderer.core.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Assignment + uplink + dashboard reads. Writes live in AdminDaos (Phase 9). */
public final class AssignmentDao {

    public record AssignmentRow(String id, String userId, String quizId, String groupId,
                                boolean isOptional, Instant dueAt,
                                String quizTitle, String groupName, String quizExpiresAt) {}

    /** A user's assignments with quiz/group context (dashboard + admin list). */
    public List<AssignmentRow> forUser(String userId) throws Exception {
        List<AssignmentRow> out = new ArrayList<>();
        String sql = """
                SELECT a.id, a.userId, a.quizId, a.groupId, a.isOptional, a.dueAt,
                       q.title AS quizTitle, q.expiresAt AS quizExpiresAt, g.name AS groupName
                FROM QuizAssignment a
                LEFT JOIN Quiz q ON q.id = a.quizId
                LEFT JOIN QuizGroup g ON g.id = a.groupId
                WHERE a.userId = ?
                ORDER BY a.dueAt ASC""";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new AssignmentRow(
                            rs.getString("id"), rs.getString("userId"), rs.getString("quizId"),
                            rs.getString("groupId"), rs.getBoolean("isOptional"),
                            rs.getTimestamp("dueAt") == null ? null : rs.getTimestamp("dueAt").toInstant(),
                            rs.getString("quizTitle"), rs.getString("groupName"),
                            rs.getTimestamp("quizExpiresAt") == null ? null
                                    : rs.getTimestamp("quizExpiresAt").toInstant().toString()));
                }
            }
        }
        return out;
    }

    public record UplinkRow(String quizId, String title, Instant uplinkAt) {}

    public List<UplinkRow> uplinksForUser(String userId) throws Exception {
        List<UplinkRow> out = new ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT u.quizId, q.title, u.uplinkAt
                     FROM UplinkEntry u JOIN Quiz q ON q.id = u.quizId
                     WHERE u.userId = ? ORDER BY u.uplinkAt DESC""")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new UplinkRow(rs.getString(1), rs.getString(2),
                            rs.getTimestamp(3).toInstant()));
                }
            }
        }
        return out;
    }
}
