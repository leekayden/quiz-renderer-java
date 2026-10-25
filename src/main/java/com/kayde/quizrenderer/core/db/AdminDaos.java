package com.kayde.quizrenderer.core.db;

import com.kayde.quizrenderer.core.auth.Cuid2;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin mutations + directory reads (app/actions/admin.ts parity). Callers
 * are responsible for checking role == ADMIN before invoking.
 */
public final class AdminDaos {

    // ── users ─────────────────────────────────────────────────────────────

    public record UserRow(String id, String name, String email, String role,
                          Instant createdAt, long attempts, long assignments, long uplinks) {}

    public List<UserRow> users() throws Exception {
        List<UserRow> out = new ArrayList<>();
        String sql = """
                SELECT u.id, u.name, u.email, u.role, u.createdAt,
                       (SELECT COUNT(*) FROM QuizAttempt a WHERE a.userId = u.id) AS attempts,
                       (SELECT COUNT(*) FROM QuizAssignment s WHERE s.userId = u.id) AS assignments,
                       (SELECT COUNT(*) FROM UplinkEntry e WHERE e.userId = u.id) AS uplinks
                FROM User u ORDER BY u.createdAt DESC""";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql);
             ResultSet rs = st.executeQuery()) {
            while (rs.next()) {
                out.add(new UserRow(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getTimestamp(5).toInstant(),
                        rs.getLong(6), rs.getLong(7), rs.getLong(8)));
            }
        }
        return out;
    }

    public void updateUserRole(String userId, String role) throws Exception {
        if (!role.equals("ADMIN") && !role.equals("USER")) {
            throw new IllegalArgumentException("Invalid role");
        }
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "UPDATE User SET role = ?, updatedAt = ? WHERE id = ?")) {
            st.setString(1, role);
            st.setTimestamp(2, Timestamp.from(Instant.now()));
            st.setString(3, userId);
            st.executeUpdate();
        }
    }

    // ── subjects ──────────────────────────────────────────────────────────

    public void createSubject(String name, String slug, String description) throws Exception {
        if (!slug.matches("^[a-z0-9-]+$")) {
            throw new IllegalArgumentException("Slug may only contain a-z, 0-9 and dashes");
        }
        Instant now = Instant.now();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO Subject (id, name, slug, description, createdAt, updatedAt)
                     VALUES (?, ?, ?, ?, ?, ?)""")) {
            st.setString(1, Cuid2.next());
            st.setString(2, name);
            st.setString(3, slug);
            st.setString(4, description == null || description.isBlank() ? null : description);
            st.setTimestamp(5, Timestamp.from(now));
            st.setTimestamp(6, Timestamp.from(now));
            st.executeUpdate();
        }
    }

    public void updateSubject(String id, String name, String slug, String description) throws Exception {
        if (!slug.matches("^[a-z0-9-]+$")) {
            throw new IllegalArgumentException("Slug may only contain a-z, 0-9 and dashes");
        }
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     UPDATE Subject SET name = ?, slug = ?, description = ?, updatedAt = ?
                     WHERE id = ?""")) {
            st.setString(1, name);
            st.setString(2, slug);
            st.setString(3, description == null || description.isBlank() ? null : description);
            st.setTimestamp(4, Timestamp.from(Instant.now()));
            st.setString(5, id);
            st.executeUpdate();
        }
    }

    public void deleteSubject(String id) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("DELETE FROM Subject WHERE id = ?")) {
            st.setString(1, id);
            st.executeUpdate();
        }
    }

    // ── groups ────────────────────────────────────────────────────────────

    public void createGroup(String name, String description, String parentId, int sortOrder) throws Exception {
        Instant now = Instant.now();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO QuizGroup (id, name, description, parentId, sortOrder, createdAt, updatedAt)
                     VALUES (?, ?, ?, ?, ?, ?, ?)""")) {
            st.setString(1, Cuid2.next());
            st.setString(2, name);
            st.setString(3, description == null || description.isBlank() ? null : description);
            st.setString(4, parentId == null || parentId.isBlank() ? null : parentId);
            st.setInt(5, sortOrder);
            st.setTimestamp(6, Timestamp.from(now));
            st.setTimestamp(7, Timestamp.from(now));
            st.executeUpdate();
        }
    }

    public void updateGroup(String id, String name, String description,
                            String parentId, int sortOrder) throws Exception {
        if (id.equals(parentId)) {
            throw new IllegalArgumentException("A group cannot be its own parent");
        }
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     UPDATE QuizGroup SET name = ?, description = ?, parentId = ?, sortOrder = ?, updatedAt = ?
                     WHERE id = ?""")) {
            st.setString(1, name);
            st.setString(2, description == null || description.isBlank() ? null : description);
            st.setString(3, parentId == null || parentId.isBlank() ? null : parentId);
            st.setInt(4, sortOrder);
            st.setTimestamp(5, Timestamp.from(Instant.now()));
            st.setString(6, id);
            st.executeUpdate();
        }
    }

    public void deleteGroup(String id) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("DELETE FROM QuizGroup WHERE id = ?")) {
            st.setString(1, id);
            st.executeUpdate();
        }
    }

    public void addQuizToGroup(String groupId, String quizId, int sortOrder) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO QuizGroupMembership (quizId, groupId, sortOrder) VALUES (?, ?, ?)
                     ON DUPLICATE KEY UPDATE sortOrder = VALUES(sortOrder)""")) {
            st.setString(1, quizId);
            st.setString(2, groupId);
            st.setInt(3, sortOrder);
            st.executeUpdate();
        }
    }

    public void removeQuizFromGroup(String groupId, String quizId) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     DELETE FROM QuizGroupMembership WHERE quizId = ? AND groupId = ?""")) {
            st.setString(1, quizId);
            st.setString(2, groupId);
            st.executeUpdate();
        }
    }

    public record GroupQuizRow(String quizId, String title, boolean archived) {}

    public List<GroupQuizRow> groupQuizzes(String groupId) throws Exception {
        List<GroupQuizRow> out = new ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT q.id, q.title, q.expiresAt <= UTC_TIMESTAMP(3) AS archived
                     FROM QuizGroupMembership m JOIN Quiz q ON q.id = m.quizId
                     WHERE m.groupId = ? ORDER BY m.sortOrder, q.title""")) {
            st.setString(1, groupId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(new GroupQuizRow(rs.getString(1), rs.getString(2), rs.getBoolean(3)));
                }
            }
        }
        return out;
    }

    // ── assignments ───────────────────────────────────────────────────────

    public record AdminAssignmentRow(String id, String userId, String userName,
                                     String quizId, String quizTitle,
                                     String groupId, String groupName,
                                     boolean isOptional, Instant dueAt, Instant createdAt) {}

    public List<AdminAssignmentRow> allAssignments() throws Exception {
        List<AdminAssignmentRow> out = new ArrayList<>();
        String sql = """
                SELECT a.id, a.userId, u.name, a.quizId, q.title, a.groupId, g.name AS groupName,
                       a.isOptional, a.dueAt, a.createdAt
                FROM QuizAssignment a
                JOIN User u ON u.id = a.userId
                LEFT JOIN Quiz q ON q.id = a.quizId
                LEFT JOIN QuizGroup g ON g.id = a.groupId
                ORDER BY a.createdAt DESC""";
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql);
             ResultSet rs = st.executeQuery()) {
            while (rs.next()) {
                out.add(new AdminAssignmentRow(
                        rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getBoolean(8),
                        rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(),
                        rs.getTimestamp(10).toInstant()));
            }
        }
        return out;
    }

    public void createAssignment(String userId, String quizId, String groupId,
                                 boolean isOptional, Instant dueAt) throws Exception {
        if ((quizId == null) == (groupId == null)) {
            throw new IllegalArgumentException("Either a quiz or a group must be selected (not both)");
        }
        Instant now = Instant.now();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO QuizAssignment (id, userId, quizId, groupId, isOptional, dueAt, createdAt, updatedAt)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")) {
            st.setString(1, Cuid2.next());
            st.setString(2, userId);
            st.setString(3, quizId);
            st.setString(4, groupId);
            st.setBoolean(5, isOptional);
            st.setTimestamp(6, dueAt == null ? null : Timestamp.from(dueAt));
            st.setTimestamp(7, Timestamp.from(now));
            st.setTimestamp(8, Timestamp.from(now));
            st.executeUpdate();
        }
    }

    public void updateAssignment(String id, String userId, String quizId, String groupId,
                                 boolean isOptional, Instant dueAt) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     UPDATE QuizAssignment
                     SET userId = ?, quizId = ?, groupId = ?, isOptional = ?, dueAt = ?, updatedAt = ?
                     WHERE id = ?""")) {
            st.setString(1, userId);
            st.setString(2, quizId);
            st.setString(3, groupId);
            st.setBoolean(4, isOptional);
            st.setTimestamp(5, dueAt == null ? null : Timestamp.from(dueAt));
            st.setTimestamp(6, Timestamp.from(Instant.now()));
            st.setString(7, id);
            st.executeUpdate();
        }
    }

    public void deleteAssignment(String id) throws Exception {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("DELETE FROM QuizAssignment WHERE id = ?")) {
            st.setString(1, id);
            st.executeUpdate();
        }
    }
}
