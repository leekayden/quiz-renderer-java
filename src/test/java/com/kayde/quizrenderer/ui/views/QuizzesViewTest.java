package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.db.QuizDao;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The status filter shows how many quizzes sit behind each tab. Before the
 * first fetch those numbers are unknown, and showing "0" made the library look
 * empty while it was still loading.
 */
class QuizzesViewTest {

    @Test
    void countsAreHiddenUntilTheyAreKnown() {
        assertThat(new QuizzesView.StatusOption(QuizDao.Status.ACTIVE, null).toString())
                .isEqualTo("Active");
        assertThat(new QuizzesView.StatusOption(QuizDao.Status.ARCHIVED, null).toString())
                .isEqualTo("Archived");
    }

    @Test
    void knownCountsAreShownInBrackets() {
        assertThat(new QuizzesView.StatusOption(QuizDao.Status.ACTIVE, 3L).toString())
                .isEqualTo("Active (3)");
        assertThat(new QuizzesView.StatusOption(QuizDao.Status.EXTERNAL, 0L).toString())
                .isEqualTo("External (0)");
    }

    @Test
    void creatorAndAdminsCanManageQuizzesWhileGuestsCannot() {
        SessionUser admin = new SessionUser("u1", "Admin", "a@example.com", "ADMIN");
        SessionUser creator = new SessionUser("u2", "Creator", "c@example.com", "USER");
        SessionUser other = new SessionUser("u3", "Other", "o@example.com", "USER");

        assertThat(QuizDao.canManage(admin, "u2")).isTrue();
        assertThat(QuizDao.canManage(creator, "u2")).isTrue();
        assertThat(QuizDao.canManage(other, "u2")).isFalse();
        assertThat(QuizDao.canManage(other, (String) null)).isTrue();
        assertThat(QuizDao.canManage(null, (String) null)).isFalse();
    }

    @Test
    void expireSelectionRequiresAllSelectedQuizzesToBeActiveAndManageable() {
        SessionUser user = new SessionUser("u1", "User", "u@example.com", "USER");
        Instant future = Instant.now().plusSeconds(3600);
        Instant past = Instant.now().minusSeconds(3600);
        QuizDao.QuizRow active1 = new QuizDao.QuizRow("q1", "Q1", null, null, null,
                5, "IMMEDIATE", true, null, null, future, past);
        QuizDao.QuizRow active2 = new QuizDao.QuizRow("q2", "Q2", null, null, null,
                5, "IMMEDIATE", true, null, null, future, past);
        QuizDao.QuizRow expired = new QuizDao.QuizRow("q3", "Q3", null, null, null,
                5, "IMMEDIATE", true, null, null, past, past);

        assertThat(QuizzesView.canExpireSelection(user, List.of(active1, active2))).isTrue();
        assertThat(QuizzesView.canExpireSelection(user, List.of(active1, expired))).isFalse();
        assertThat(QuizzesView.canExpireSelection(null, List.of(active1))).isFalse();
        assertThat(QuizzesView.canDeleteSelection(user, List.of(active1, expired))).isTrue();
        assertThat(QuizzesView.canDeleteSelection(null, List.of(active1))).isFalse();
    }
}
