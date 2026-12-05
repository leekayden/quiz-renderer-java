package com.kayde.quizrenderer.core.db;

import com.kayde.quizrenderer.core.auth.Cuid2;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * Quiz writes: create, update, delete, restore. Every write stamps
 * updatedAt = NOW(3) explicitly — the column has no DB default because
 * Prisma sets it client-side.
 */
public final class QuizMutations {

    public record CreateInput(String title, String description, String subjectId,
                              String jsonContent, String feedbackMode, boolean isPublic,
                              String accessCode, List<String> groupIds, Instant expiresAt) {}

    public String create(String userId, CreateInput in) throws Exception {
        String id = Cuid2.next();
        Instant now = Instant.now();
        Instant expiresAt = in.expiresAt() != null ? in.expiresAt()
                : com.kayde.quizrenderer.core.quiz.Expiry.defaultExpiresAt(now);
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            try (PreparedStatement st = c.prepareStatement("""
                    INSERT INTO Quiz (id, title, description, subjectId, jsonContent, feedbackMode,
                                      isPublic, accessCode, sourceApp, externalId, expiresAt, createdAt, updatedAt)
                    VALUES (?, ?, ?, ?, CAST(? AS JSON), ?, ?, ?, NULL, NULL, ?, ?, ?)""")) {
                st.setString(1, id);
                st.setString(2, in.title());
                st.setString(3, in.description());
                st.setString(4, in.subjectId());
                st.setString(5, in.jsonContent());
                st.setString(6, in.feedbackMode());
                st.setBoolean(7, in.isPublic());
                st.setString(8, emptyToNull(in.accessCode()));
                st.setTimestamp(9, Timestamp.from(expiresAt));
                st.setTimestamp(10, Timestamp.from(now));
                st.setTimestamp(11, Timestamp.from(now));
                st.executeUpdate();
            }
            insertMemberships(c, id, in.groupIds());
            c.commit();
            return id;
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
    }

    public record UpdateInput(String title, String description, String subjectId,
                              String jsonContent, String feedbackMode, Boolean isPublic,
                              String accessCode, List<String> groupIds) {}

    public void update(String quizId, UpdateInput in) throws Exception {
        Instant now = Instant.now();
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            StringBuilder sql = new StringBuilder("""
                    UPDATE Quiz SET title = ?, description = ?, subjectId = ?, feedbackMode = ?,
                                    updatedAt = ?""");
            if (in.jsonContent() != null) sql.append(", jsonContent = CAST(? AS JSON)");
            if (in.isPublic() != null) sql.append(", isPublic = ?");
            sql.append(", accessCode = ? WHERE id = ?");
            try (PreparedStatement st = c.prepareStatement(sql.toString())) {
                int i = 1;
                st.setString(i++, in.title());
                st.setString(i++, in.description());
                st.setString(i++, in.subjectId());
                st.setString(i++, in.feedbackMode());
                st.setTimestamp(i++, Timestamp.from(now));
                if (in.jsonContent() != null) st.setString(i++, in.jsonContent());
                if (in.isPublic() != null) st.setBoolean(i++, in.isPublic());
                st.setString(i++, emptyToNull(in.accessCode()));
                st.setString(i, quizId);
                st.executeUpdate();
            }
            if (in.groupIds() != null) {
                try (PreparedStatement del = c.prepareStatement(
                        "DELETE FROM QuizGroupMembership WHERE quizId = ?")) {
                    del.setString(1, quizId);
                    del.executeUpdate();
                }
                insertMemberships(c, quizId, in.groupIds());
            }
            c.commit();
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
    }

    private static void insertMemberships(Connection c, String quizId, List<String> groupIds) throws Exception {
        if (groupIds == null || groupIds.isEmpty()) return;
        for (int idx = 0; idx < groupIds.size(); idx++) {
            try (PreparedStatement st = c.prepareStatement("""
                    INSERT INTO QuizGroupMembership (quizId, groupId, sortOrder) VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE sortOrder = VALUES(sortOrder)""")) {
                st.setString(1, quizId);
                st.setString(2, groupIds.get(idx));
                st.setInt(3, idx);
                st.executeUpdate();
            }
        }
    }

    public void delete(String quizId) throws Exception {
        deleteAll(List.of(quizId));
    }

    public void deleteAll(List<String> quizIds) throws Exception {
        if (quizIds == null || quizIds.isEmpty()) {
            return;
        }
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            try (PreparedStatement st = c.prepareStatement("DELETE FROM Quiz WHERE id = ?")) {
                for (String quizId : quizIds) {
                    st.setString(1, quizId);
                    st.addBatch();
                }
                st.executeBatch();
            }
            c.commit();
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
    }

    /** Expire immediately: move active quiz(zes) into the archived state. */
    public void expire(String quizId) throws Exception {
        expireAll(List.of(quizId));
    }

    public void expireAll(List<String> quizIds) throws Exception {
        if (quizIds == null || quizIds.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        Instant expiredAt = now.minusSeconds(1);
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            try (PreparedStatement st = c.prepareStatement(
                    "UPDATE Quiz SET expiresAt = ?, updatedAt = ? WHERE id = ?")) {
                for (String quizId : quizIds) {
                    st.setTimestamp(1, Timestamp.from(expiredAt));
                    st.setTimestamp(2, Timestamp.from(now));
                    st.setString(3, quizId);
                    st.addBatch();
                }
                st.executeBatch();
            }
            c.commit();
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
    }

    /** Restore: move an archived quiz back by setting a future expiresAt. */
    public void restore(String quizId, Instant newExpiresAt) throws Exception {
        restoreAll(List.of(quizId), newExpiresAt);
    }

    public void restoreAll(List<String> quizIds, Instant newExpiresAt) throws Exception {
        if (quizIds == null || quizIds.isEmpty()) {
            return;
        }
        if (!newExpiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException("New expiry must be in the future");
        }
        Instant now = Instant.now();
        Connection c = Database.connection();
        try {
            c.setAutoCommit(false);
            try (PreparedStatement st = c.prepareStatement(
                    "UPDATE Quiz SET expiresAt = ?, updatedAt = ? WHERE id = ?")) {
                for (String quizId : quizIds) {
                    st.setTimestamp(1, Timestamp.from(newExpiresAt));
                    st.setTimestamp(2, Timestamp.from(now));
                    st.setString(3, quizId);
                    st.addBatch();
                }
                st.executeBatch();
            }
            c.commit();
        } catch (Exception e) {
            c.rollback();
            throw e;
        } finally {
            c.close();
        }
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
