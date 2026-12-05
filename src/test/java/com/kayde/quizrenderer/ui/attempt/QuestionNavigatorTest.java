package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import org.junit.jupiter.api.Test;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The question list beside the attempt: one row per question, its number and
 * a mark for the question's state (a tick for checked correct, a cross for
 * checked wrong, a dot for answered), each in the state's colour (green, red,
 * accent), clickable to jump, and kept out of the keyboard's order so a typed
 * digit can never pick a row.
 */
class QuestionNavigatorTest {

    private static final String QUIZ = """
            {
              "title": "Navigator quiz",
              "feedbackMode": "immediate",
              "questions": [
                { "id": "q1", "type": "single", "points": 1, "text": "First",
                  "options": [{"id":"a","label":"Right"},{"id":"b","label":"Wrong"}], "answer": "a" },
                { "id": "q2", "type": "single", "points": 1, "text": "Second",
                  "options": [{"id":"a","label":"Wrong"},{"id":"b","label":"Right"}], "answer": "b" },
                { "id": "q3", "type": "single", "points": 1, "text": "Third",
                  "options": [{"id":"a","label":"Right"},{"id":"b","label":"Wrong"}], "answer": "a" },
                { "id": "q4", "type": "true-false", "points": 1, "text": "Fourth", "answer": false },
                { "id": "q5", "type": "short-answer", "points": 1, "text": "Fifth", "answer": "x" }
              ]
            }
            """;

    /** Question 1 checked correct, 2 checked wrong, 3 unanswered, 4 answered, 5 unanswered. */
    private static AttemptSession session() {
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-nav", "Navigator quiz", null,
                null, null, 5, null, true, null, null, null, null);
        QuizDao.QuizDetail detail = new QuizDao.QuizDetail(row, QUIZ, List.of());
        AttemptDao.AttemptRow attempt = new AttemptDao.AttemptRow("att-nav", "u1", "quiz-nav",
                "IN_PROGRESS", null,
                Map.of("q1", "a", "q2", "a", "q4", false,
                        AttemptSession.META_GRADED, List.of("q1", "q2")),
                Instant.now(), null);
        return AttemptSession.of(null, detail, attempt, false);
    }

    /** The label the list paints a row with. */
    private static JLabel row(JList<Integer> list, int index, boolean selected) {
        return (JLabel) list.getCellRenderer()
                .getListCellRendererComponent(list, index + 1, index, selected, false);
    }

    @Test
    void aRowShowsAMarkForTheStateInTheStatesColour() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
            QuestionNavigator navigator = new QuestionNavigator(session(), index -> { });
            JList<Integer> list = navigator.questionList();
            assertThat(list.getModel().getSize()).isEqualTo(5);

            JLabel right = row(list, 0, false);
            assertThat(right.getText()).isEqualTo("1 ✓");
            assertThat(right.getForeground()).isEqualTo(Palette.success());
            assertThat(right.getToolTipText()).isEqualTo(I18n.tr("question.tooltip", 1, "First",
                    I18n.tr("question.status.checkedCorrect")));

            JLabel wrong = row(list, 1, false);
            assertThat(wrong.getText()).isEqualTo("2 ✗");
            assertThat(wrong.getForeground()).isEqualTo(Palette.danger());
            assertThat(wrong.getToolTipText()).isEqualTo(I18n.tr("question.tooltip", 2, "Second",
                    I18n.tr("question.status.checkedIncorrect")));

            // No mark at all: every number starts in the same place.
            JLabel blank = row(list, 2, false);
            assertThat(blank.getText()).isEqualTo("3");
            assertThat(blank.getForeground()).isEqualTo(list.getForeground());
            assertThat(blank.getToolTipText()).isEqualTo(I18n.tr("question.tooltip", 3, "Third",
                    I18n.tr("question.status.needsAnswer")));

            JLabel answered = row(list, 3, false);
            assertThat(answered.getText()).isEqualTo("4 ●");
            assertThat(answered.getForeground()).isEqualTo(Palette.accent());
            assertThat(answered.getToolTipText()).isEqualTo(I18n.tr("question.tooltip", 4, "Fourth",
                    I18n.tr("question.status.answered")));
        });
    }

    @Test
    void aSelectedRowKeepsTheListsOwnHighlight() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
            JList<Integer> list = new QuestionNavigator(session(), index -> { }).questionList();

            JLabel selected = row(list, 0, true);

            // The mark stays; the colour is the highlight's, not the state's.
            assertThat(selected.getText()).isEqualTo("1 ✓");
            assertThat(selected.getForeground()).isEqualTo(list.getSelectionForeground());
            assertThat(selected.getBackground()).isEqualTo(list.getSelectionBackground());
        });
    }

    @Test
    void choosingARowReportsTheQuestionAndNeverTakesTheKeyboard() {
        AtomicInteger jumpedTo = new AtomicInteger(-1);
        QuestionNavigator navigator = new QuestionNavigator(session(), jumpedTo::set);
        JList<Integer> list = navigator.questionList();

        // A Swing list that holds the keyboard jumps to the row a typed digit starts.
        assertThat(list.isFocusable()).isFalse();

        list.setSelectedIndex(3);
        assertThat(jumpedTo.get()).isEqualTo(3);
    }

    @Test
    void aSelectionMadeByTheCodeIsNotReportedAsASecondJump() {
        AtomicInteger jumpedTo = new AtomicInteger(-1);
        QuestionNavigator navigator = new QuestionNavigator(session(), jumpedTo::set);

        navigator.setSelectedIndex(2);

        assertThat(navigator.questionList().getSelectedIndex()).isEqualTo(2);
        assertThat(jumpedTo.get()).isEqualTo(-1);
    }

    @Test
    void theStateFollowsTheSession() {
        QuestionNavigator navigator = new QuestionNavigator(session(), index -> { });

        assertThat(navigator.stateOf(0)).isEqualTo(QuestionNavigator.State.CORRECT);
        assertThat(navigator.stateOf(1)).isEqualTo(QuestionNavigator.State.WRONG);
        assertThat(navigator.stateOf(2)).isEqualTo(QuestionNavigator.State.UNANSWERED);
        assertThat(navigator.stateOf(3)).isEqualTo(QuestionNavigator.State.ANSWERED);
        assertThat(navigator.stateOf(4)).isEqualTo(QuestionNavigator.State.UNANSWERED);
    }

    @Test
    void anUnansweredRowTakesTheColourItIsGiven() {
        // The list's own colour is whatever the theme uses for a row.
        assertThat(QuestionNavigator.colour(QuestionNavigator.State.UNANSWERED, java.awt.Color.GRAY))
                .isEqualTo(java.awt.Color.GRAY);
    }
}
