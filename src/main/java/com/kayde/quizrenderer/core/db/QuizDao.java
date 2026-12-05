package com.kayde.quizrenderer.core.db;

import com.kayde.quizrenderer.core.auth.SessionUser;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Quiz reads/writes against the shared Prisma schema. Status filtering is
 * lazy (no sweeps): active = native AND unexpired, archived = expired,
 * external = pushed by a source app. Guests see isPublic only — identical to
 * the web app's data layer.
 */
public final class QuizDao {

    public record QuizRow(
            String id, String title, String description, String subjectId, String subjectName,
            int questionCount, String feedbackMode, boolean isPublic, String accessCode,
            String sourceApp, Instant expiresAt, Instant createdAt) {}

    /**
     * Whether {@code user} is allowed to edit, expire, restore, or delete a quiz.
     * Admins and the quiz creator are always allowed; legacy quizzes without a
     * stored creator allow any signed-in user.
     */
    public static boolean canManage(SessionUser user, String creatorId) {
        if (user == null) {
            return false;
        }
        if (user.isAdmin()) {
            return true;
        }
        if (creatorId != null && !creatorId.isBlank()) {
            return creatorId.equals(user.id());
        }
        return true;
    }

    public static boolean canManage(SessionUser user, QuizRow quiz) {
        return quiz != null && canManage(user, (String) null);
    }

    public record GroupRef(String groupId, String name, String parentName) {}

    public record Page(List<QuizRow> rows, long total) {}

    public enum Status { ACTIVE, ARCHIVED, EXTERNAL }

    private static String statusClause(Status status) {
        return switch (status) {
            case EXTERNAL -> "q.sourceApp IS NOT NULL";
            case ARCHIVED -> "q.expiresAt <= UTC_TIMESTAMP(3)";
            case ACTIVE -> "q.sourceApp IS NULL AND q.expiresAt > UTC_TIMESTAMP(3)";
        };
    }

    public record Filters(String subjectId, String groupId, String search, Status status,
                          int page, int limit, boolean guestsOnly) {}

    public Page page(Filters f) throws Exception {
        StringBuilder where = new StringBuilder("WHERE ").append(statusClause(f.status));
        List<Object> params = new ArrayList<>();
        if (f.guestsOnly) {
            where.append(" AND q.isPublic = TRUE");
        }
        if (f.subjectId != null && !f.subjectId.isBlank()) {
            where.append(" AND q.subjectId = ?");
            params.add(f.subjectId);
        }
        if (f.groupId != null && !f.groupId.isBlank()) {
            where.append(" AND EXISTS (SELECT 1 FROM QuizGroupMembership m WHERE m.quizId = q.id AND m.groupId = ?)");
            params.add(f.groupId);
        }
        if (f.search != null && !f.search.isBlank()) {
            where.append(" AND (q.title LIKE ? OR q.description LIKE ?)");
            String like = "%" + f.search + "%";
            params.add(like);
            params.add(like);
        }

        long total;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT COUNT(*) FROM Quiz q " + where)) {
            bind(st, params);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                total = rs.getLong(1);
            }
        }

        List<QuizRow> rows = new ArrayList<>();
        String sql = """
                SELECT q.id, q.title, q.description, q.subjectId, s.name AS subjectName,
                       JSON_LENGTH(q.jsonContent, '$.questions') AS questionCount,
                       q.feedbackMode, q.isPublic, q.accessCode, q.sourceApp, q.expiresAt, q.createdAt
                FROM Quiz q LEFT JOIN Subject s ON s.id = q.subjectId
                """ + where + " ORDER BY q.createdAt DESC LIMIT ? OFFSET ?";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql)) {
            bind(st, params);
            st.setInt(params.size() + 1, f.limit);
            st.setInt(params.size() + 2, (Math.max(f.page, 1) - 1) * f.limit);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    rows.add(row(rs));
                }
            }
        }
        return new Page(rows, total);
    }

    public record Counts(long active, long archived, long external) {}

    public Counts counts(String subjectId, String groupId, String search, boolean guestsOnly) throws Exception {
        StringBuilder base = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (guestsOnly) base.append(" AND q.isPublic = TRUE");
        if (subjectId != null && !subjectId.isBlank()) {
            base.append(" AND q.subjectId = ?");
            params.add(subjectId);
        }
        if (groupId != null && !groupId.isBlank()) {
            base.append(" AND EXISTS (SELECT 1 FROM QuizGroupMembership m WHERE m.quizId = q.id AND m.groupId = ?)");
            params.add(groupId);
        }
        if (search != null && !search.isBlank()) {
            base.append(" AND (q.title LIKE ? OR q.description LIKE ?)");
            params.add("%" + search + "%");
            params.add("%" + search + "%");
        }
        long[] out = new long[3];
        String[] clauses = {statusClause(Status.ACTIVE), statusClause(Status.ARCHIVED), statusClause(Status.EXTERNAL)};
        try (Connection c = Database.connection()) {
            for (int i = 0; i < 3; i++) {
                try (PreparedStatement st = c.prepareStatement(
                        "SELECT COUNT(*) FROM Quiz q WHERE " + clauses[i] + base)) {
                    bind(st, params);
                    try (ResultSet rs = st.executeQuery()) {
                        rs.next();
                        out[i] = rs.getLong(1);
                    }
                }
            }
        }
        return new Counts(out[0], out[1], out[2]);
    }

    public record QuizDetail(QuizRow row, String jsonContent, List<GroupRef> groups) {
        public com.kayde.quizrenderer.core.quiz.QuizJson quizJson() {
            try {
                return com.kayde.quizrenderer.core.quiz.QuizJson.fromNode(
                        com.kayde.quizrenderer.core.util.Json.mapper().readTree(jsonContent));
            } catch (Exception e) {
                return new com.kayde.quizrenderer.core.quiz.QuizJson(
                        null, row.title(), row.description(), null, null, null, null, null, List.of());
            }
        }
    }

    public QuizDetail findDetail(String quizId) throws Exception {
        String sql = """
                SELECT q.id, q.title, q.description, q.subjectId, s.name AS subjectName,
                       JSON_LENGTH(q.jsonContent, '$.questions') AS questionCount,
                       q.feedbackMode, q.isPublic, q.accessCode, q.sourceApp, q.expiresAt, q.createdAt,
                       q.jsonContent
                FROM Quiz q LEFT JOIN Subject s ON s.id = q.subjectId
                WHERE q.id = ?
                """;
        QuizRow row;
        String json;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, quizId);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                row = row(rs);
                json = rs.getString("jsonContent");
            }
        }
        List<GroupRef> groups = new ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT m.groupId, g.name, p.name AS parentName
                     FROM QuizGroupMembership m
                     JOIN QuizGroup g ON g.id = m.groupId
                     LEFT JOIN QuizGroup p ON p.id = g.parentId
                     WHERE m.quizId = ?
                     ORDER BY m.sortOrder, g.name""")) {
            st.setString(1, quizId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    groups.add(new GroupRef(rs.getString(1), rs.getString(2), rs.getString(3)));
                }
            }
        }
        return new QuizDetail(row, json, groups);
    }

    /** Title-only lookup (window titles, pickers). */
    public String findTitle(String quizId) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("SELECT title FROM Quiz WHERE id = ?")) {
            st.setString(1, quizId);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public record UserState(String inProgressAttemptId, int submittedCount, boolean uplinked) {}

    public UserState userState(String userId, String quizId) throws Exception {
        String inProgress = null;
        int submitted = 0;
        boolean uplinked = false;
        try (Connection c = Database.connection()) {
            try (PreparedStatement st = c.prepareStatement("""
                    SELECT id FROM QuizAttempt
                    WHERE userId = ? AND quizId = ? AND status = 'IN_PROGRESS'
                    ORDER BY COALESCE(updatedAt, startedAt) DESC, startedAt DESC LIMIT 1""")) {
                st.setString(1, userId);
                st.setString(2, quizId);
                try (ResultSet rs = st.executeQuery()) {
                    if (rs.next()) inProgress = rs.getString(1);
                }
            }
            try (PreparedStatement st = c.prepareStatement(
                    "SELECT COUNT(*) FROM QuizAttempt WHERE userId = ? AND quizId = ? AND status = 'SUBMITTED'")) {
                st.setString(1, userId);
                st.setString(2, quizId);
                try (ResultSet rs = st.executeQuery()) {
                    rs.next();
                    submitted = rs.getInt(1);
                }
            }
            try (PreparedStatement st = c.prepareStatement(
                    "SELECT 1 FROM UplinkEntry WHERE userId = ? AND quizId = ?")) {
                st.setString(1, userId);
                st.setString(2, quizId);
                try (ResultSet rs = st.executeQuery()) {
                    uplinked = rs.next();
                }
            }
        }
        return new UserState(inProgress, submitted, uplinked);
    }

    private static QuizRow row(ResultSet rs) throws java.sql.SQLException {
        Timestamp exp = rs.getTimestamp("expiresAt");
        Timestamp created = rs.getTimestamp("createdAt");
        return new QuizRow(
                rs.getString("id"), rs.getString("title"), rs.getString("description"),
                rs.getString("subjectId"), rs.getString("subjectName"),
                rs.getInt("questionCount"), rs.getString("feedbackMode"),
                rs.getBoolean("isPublic"), rs.getString("accessCode"), rs.getString("sourceApp"),
                exp == null ? null : exp.toInstant(),
                created == null ? null : created.toInstant());
    }

    private static void bind(PreparedStatement st, List<Object> params) throws java.sql.SQLException {
        for (int i = 0; i < params.size(); i++) {
            st.setObject(i + 1, params.get(i));
        }
    }
}
