package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.api.QuizDao;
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
    void theServerDecidesWhoMayManageAQuiz() {
        SessionUser creator = new SessionUser("u2", "Creator", "c@example.com", "USER");
        QuizDao.QuizRow own = manageable("q1", true, Instant.now().plusSeconds(3600));
        QuizDao.QuizRow foreign = manageable("q2", false, Instant.now().plusSeconds(3600));

        assertThat(QuizDao.canManage(creator, own)).isTrue();
        assertThat(QuizDao.canManage(creator, foreign)).isFalse();
        // No account, no changes, whatever the row says.
        assertThat(QuizDao.canManage(null, own)).isFalse();
        assertThat(QuizDao.canManage(creator, (QuizDao.QuizRow) null)).isFalse();
    }

    private static QuizDao.QuizRow manageable(String id, boolean canManage, Instant expiresAt) {
        return new QuizDao.QuizRow(id, "Q", null, null, null, 5, "IMMEDIATE", true,
                null, null, expiresAt, Instant.now().minusSeconds(3600), "u2", canManage, false);
    }

    @Test
    void expireSelectionRequiresAllSelectedQuizzesToBeActiveAndManageable() {
        SessionUser user = new SessionUser("u1", "User", "u@example.com", "USER");
        Instant future = Instant.now().plusSeconds(3600);
        Instant past = Instant.now().minusSeconds(3600);
        QuizDao.QuizRow active1 = manageable("q1", true, future);
        QuizDao.QuizRow active2 = manageable("q2", true, future);
        QuizDao.QuizRow expired = manageable("q3", true, past);

        assertThat(QuizzesView.canExpireSelection(user, List.of(active1, active2))).isTrue();
        assertThat(QuizzesView.canExpireSelection(user, List.of(active1, expired))).isFalse();
        assertThat(QuizzesView.canExpireSelection(null, List.of(active1))).isFalse();
        assertThat(QuizzesView.canDeleteSelection(user, List.of(active1, expired))).isTrue();
        assertThat(QuizzesView.canDeleteSelection(null, List.of(active1))).isFalse();
    }
}
