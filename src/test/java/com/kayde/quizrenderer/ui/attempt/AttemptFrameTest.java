package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatLineBorder;
import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.ResultsPanel;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The attempt window shows failures as a JLabel, which drops a plain "\n" and
 * ran a two-line message together. The helper turns the message into HTML.
 * The access-code guard lives here too: it used to let administrators in
 * without asking, which opened protected quizzes unchecked.
 *
 * <p>The screens themselves must be stock Swing: nothing in them may carry a
 * look-and-feel-specific style, so one build serves FlatLaf Light, FlatLaf
 * Dark and the native Windows theme alike.
 */
class AttemptFrameTest {

    @Test
    void accessCodeIsAskedForWhenTheQuizHasOne() {
        assertThat(AttemptFrame.needsAccessCode("niga", false)).isTrue();
        // Entered once in this run: the quiz stays open for the session.
        assertThat(AttemptFrame.needsAccessCode("niga", true)).isFalse();
    }

    @Test
    void quizzesWithoutAnAccessCodeOpenDirectly() {
        assertThat(AttemptFrame.needsAccessCode(null, false)).isFalse();
        assertThat(AttemptFrame.needsAccessCode("   ", false)).isFalse();
    }

    @Test
    void keepsTheAuthorsLineBreak() {
        String html = AttemptFrame.toHtml("Could not start the attempt.\nSecond line");

        assertThat(html).contains("Could not start the attempt.<br>Second line");
    }

    @Test
    void escapesMarkupSoMessagesShowVerbatim() {
        String html = AttemptFrame.toHtml("a & b <c> \"d\"");

        assertThat(html).contains("a &amp; b &lt;c&gt; \"d\"");
    }

    @Test
    void normalisesWindowsLineEndings() {
        String html = AttemptFrame.toHtml("one\r\ntwo");

        assertThat(html).contains("one<br>two");
        assertThat(html).doesNotContain("\r");
    }

    @Test
    void startNewAttemptCreatesFreshAttemptEvenWhenOpenAttemptExists() throws Exception {
        AttemptDao.AttemptRow existingOpen = new AttemptDao.AttemptRow(
                "att-old", "user-1", "quiz-1", "IN_PROGRESS", null,
                Map.of("q1", "a"), Instant.now(), null);
        AttemptDao.AttemptRow createdFresh = new AttemptDao.AttemptRow(
                "att-new", "user-1", "quiz-1", "IN_PROGRESS", null,
                Map.of(), Instant.now(), null);

        AtomicInteger createCalls = new AtomicInteger();
        AttemptFrame.AttemptStore store = new AttemptFrame.AttemptStore() {
            @Override
            public AttemptDao.AttemptRow find(String attemptId) {
                return existingOpen;
            }

            @Override
            public AttemptDao.AttemptRow findInProgress(String userId, String quizId) {
                return existingOpen;
            }

            @Override
            public AttemptDao.AttemptRow create(String userId, String quizId) {
                createCalls.incrementAndGet();
                return createdFresh;
            }
        };

        AttemptDao.AttemptRow resolved = AttemptFrame.resolveAttempt(
                false, "user-1", "quiz-1", null, store);

        assertThat(createCalls.get()).isEqualTo(1);
        assertThat(resolved.id()).isEqualTo("att-new");
        assertThat(resolved.responses()).isEmpty();
    }

    @Test
    void resumeAttemptOpensRequestedAttemptOrFallsBackToLatestOpenAttempt() throws Exception {
        AttemptDao.AttemptRow abandoned = new AttemptDao.AttemptRow(
                "att-abandoned", "user-1", "quiz-1", "ABANDONED", null,
                Map.of("q1", "a"), Instant.now().minusSeconds(60), null);
        AttemptDao.AttemptRow latestOpen = new AttemptDao.AttemptRow(
                "att-latest", "user-1", "quiz-1", "IN_PROGRESS", null,
                Map.of("q1", "b", AttemptSession.META_REMAINING_SECONDS, 180), Instant.now(), null);

        AtomicInteger createCalls = new AtomicInteger();
        AttemptFrame.AttemptStore store = new AttemptFrame.AttemptStore() {
            @Override
            public AttemptDao.AttemptRow find(String attemptId) {
                return switch (attemptId) {
                    case "att-abandoned" -> abandoned;
                    case "att-latest" -> latestOpen;
                    default -> null;
                };
            }

            @Override
            public AttemptDao.AttemptRow findInProgress(String userId, String quizId) {
                return latestOpen;
            }

            @Override
            public AttemptDao.AttemptRow create(String userId, String quizId) {
                createCalls.incrementAndGet();
                return null;
            }
        };

        AttemptDao.AttemptRow direct = AttemptFrame.resolveAttempt(
                false, "user-1", "quiz-1", "att-latest", store);
        assertThat(direct.id()).isEqualTo("att-latest");

        AttemptDao.AttemptRow staleFallback = AttemptFrame.resolveAttempt(
                false, "user-1", "quiz-1", "att-abandoned", store);
        assertThat(staleFallback.id()).isEqualTo("att-latest");
        assertThat(createCalls.get()).isZero();
    }

    @Test
    void questionPanelLocksTheEditorAndHidesTheCheckButtonOnceChecked() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());

        String json = """
                {
                  "title": "Check lock quiz",
                  "feedbackMode": "immediate",
                  "questions": [
                    {
                      "id": "q1",
                      "type": "single",
                      "points": 1,
                      "text": "Pick 4",
                      "options": [
                        { "id": "a", "label": "3" },
                        { "id": "b", "label": "4" }
                      ],
                      "answer": "b"
                    }
                  ]
                }
                """;
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-1", "Check lock quiz", null,
                null, null, 1, "IMMEDIATE", true, null, null, null, null);
        QuizDao.QuizDetail detail = new QuizDao.QuizDetail(row, json, List.of());

        SwingUtilities.invokeAndWait(() -> {
            AttemptDao.AttemptRow uncheckedAttempt = new AttemptDao.AttemptRow(
                    "att-1", "u1", "quiz-1", "IN_PROGRESS", null,
                    Map.of("q1", "b"), Instant.now(), null);
            AttemptSession uncheckedSession = AttemptSession.of(null, detail, uncheckedAttempt, false);
            Question q1 = uncheckedSession.question(0);

            // Answered but not checked: both buttons have something to do.
            QuestionPanel beforeCheck = new QuestionPanel(1, q1, uncheckedSession, () -> { }, () -> { });
            JButton beforeButton = findButton(beforeCheck, I18n.tr("question.check"));
            assertThat(beforeButton).isNotNull();
            assertThat(beforeButton.isVisible()).isTrue();
            assertThat(beforeButton.isEnabled()).isTrue();
            assertThat(findButton(beforeCheck, I18n.tr("question.clearButton")).isVisible()).isTrue();

            // Checked in an earlier run, or with nothing to undo: no way back.
            AttemptDao.AttemptRow checkedAttempt = new AttemptDao.AttemptRow(
                    "att-1", "u1", "quiz-1", "IN_PROGRESS", null,
                    Map.of("q1", "b", AttemptSession.META_GRADED, List.of("q1")),
                    Instant.now(), null);
            AttemptSession resumedCheckedSession = AttemptSession.of(null, detail, checkedAttempt, false);
            QuestionPanel afterResume = new QuestionPanel(
                    1, resumedCheckedSession.question(0), resumedCheckedSession, () -> { }, () -> { });
            JButton afterButton = findButton(afterResume, I18n.tr("question.check"));
            assertThat(afterButton).isNotNull();
            assertThat(afterButton.isVisible()).isFalse();
            assertThat(afterButton.isEnabled()).isFalse();
            assertThat(findButton(afterResume, I18n.tr("question.clearButton")).isVisible()).isFalse();
            assertThat(hasEnabledOptionButtons(afterResume)).isFalse();
        });
    }

    @Test
    void everyScreenIsBuiltFromStockComponentsInEveryTheme() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());

        for (ThemeManager.Theme theme : ThemeManager.Theme.values()) {
            try {
                installTheme(theme);
                QuizDao.QuizDetail quiz = AttemptSamples.sampleQuiz();
                AtomicReference<List<JComponent>> built = new AtomicReference<>();
                SwingUtilities.invokeAndWait(() -> {
                    AttemptSession session = AttemptSamples.sampleSession(quiz);
                    AttemptWorkspace allQuestions = new AttemptWorkspace(session, () -> { }, () -> { });
                    allQuestions.setAllMode(true);

                    List<JComponent> screens = new ArrayList<>();
                    screens.add(new CoverPanel(session, () -> { }));
                    screens.add(new AttemptWorkspace(session, () -> { }, () -> { }));
                    screens.add(allQuestions);
                    screens.add(allQuestions.menuBar());
                    screens.add(results(session, false, false, true));
                    screens.add(results(session, true, false, false));
                    screens.add(results(session, false, true, false));
                    screens.add(results(session, false, false, false));
                    built.set(screens);
                });
                for (JComponent screen : built.get()) {
                    assertStockOnly(screen, theme + " " + screen.getClass().getSimpleName());
                }
            } finally {
                SwingUtilities.invokeAndWait(() -> ThemeManager.applyTheme(ThemeManager.Theme.LIGHT));
            }
        }
    }

    @Test
    void ctrlEnterIsFreeForSubmitWhileAnAnswerBoxHasTheKeyboard() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        KeyStroke ctrlEnter = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK);

        for (ThemeManager.Theme theme : ThemeManager.Theme.values()) {
            try {
                installTheme(theme);
                // The menu's Submit quiz is Ctrl+Enter. A binding on an answer
                // box itself would take the key first and swallow the submit.
                AtomicReference<List<JTextComponent>> found = new AtomicReference<>(new ArrayList<>());
                SwingUtilities.invokeAndWait(() -> {
                    AttemptSession session = AttemptSamples.sampleSession(AttemptSamples.sampleQuiz());
                    AttemptWorkspace allQuestions = new AttemptWorkspace(session, () -> { }, () -> { });
                    allQuestions.setAllMode(true);
                    found.set(textBoxes(allQuestions));
                });

                // The short-answer box and the two fill-blank fields.
                assertThat(found.get()).as(theme + " answer boxes").hasSize(3);
                for (JTextComponent box : found.get()) {
                    assertThat(box.getConditionForKeyStroke(ctrlEnter))
                            .as(theme + " " + box.getClass().getSimpleName() + " binds Ctrl+Enter")
                            .isEqualTo(JComponent.UNDEFINED_CONDITION);
                }
            } finally {
                SwingUtilities.invokeAndWait(() -> ThemeManager.applyTheme(ThemeManager.Theme.LIGHT));
            }
        }
    }

    /** The boxes a learner types in: text fields and text areas, not the read-only Markdown panes. */
    private static List<JTextComponent> textBoxes(Container root) {
        List<JTextComponent> boxes = new ArrayList<>();
        for (Component component : root.getComponents()) {
            if (component instanceof JTextField || component instanceof JTextArea) {
                boxes.add((JTextComponent) component);
            }
            if (component instanceof Container container) {
                boxes.addAll(textBoxes(container));
            }
        }
        return boxes;
    }

    /** Results with every optional line: delivery, guest mode, offline saving. */
    private static ResultsPanel results(AttemptSession session, boolean guest, boolean offline,
                                        boolean delivered) {
        ResultsPanel.Delivery delivery = delivered
                ? new ResultsPanel.Delivery("DELIVERED", "learnjapanese")
                : new ResultsPanel.Delivery("FAILED", "learnrussian");
        return new ResultsPanel(session.quiz(), session.answerResponses(), 43.0, 3,
                guest, offline, delivery, "https://learnjapanese.example.com", "Retake quiz",
                () -> { }, () -> { }, () -> { });
    }

    /** A theme the machine cannot install, such as Windows' own elsewhere, skips the run. */
    private static void installTheme(ThemeManager.Theme theme) {
        try {
            ThemeManager.applyTheme(theme);
        } catch (RuntimeException cannotInstall) {
            org.junit.jupiter.api.Assumptions.abort(theme + " cannot be installed here: "
                    + cannotInstall.getMessage());
        }
    }

    /**
     * Nothing in the tree carries look-and-feel-specific styling from the
     * app's own code: no style string, no button type, no border built with
     * FlatLaf's {@code FlatLineBorder} by hand. Every colour, border and font
     * is the look-and-feel's own. (The look-and-feel itself hands out
     * subclasses of that border, a list's row border for one, so the class is
     * compared exactly.)
     */
    private static void assertStockOnly(Container root, String where) {
        for (Component component : root.getComponents()) {
            String what = where + " > " + component.getClass().getSimpleName();
            if (component instanceof JComponent swing) {
                assertThat(swing.getClientProperty(FlatClientProperties.STYLE))
                        .as(what + " carries a style string").isNull();
                assertThat(swing.getClientProperty(FlatClientProperties.BUTTON_TYPE))
                        .as(what + " carries a button type").isNull();
                assertNoFlatBorder(swing.getBorder(), what);
            }
            if (component instanceof Container container) {
                assertStockOnly(container, where);
            }
        }
    }

    private static void assertNoFlatBorder(Border border, String what) {
        if (border == null) {
            return;
        }
        assertThat(border.getClass()).as(what + " border").isNotEqualTo(FlatLineBorder.class);
        if (border instanceof CompoundBorder compound) {
            assertNoFlatBorder(compound.getOutsideBorder(), what);
            assertNoFlatBorder(compound.getInsideBorder(), what);
        }
    }

    private static JButton findButton(Container root, String text) {
        for (Component c : root.getComponents()) {
            if (c instanceof JButton button && text.equals(button.getText())) {
                return button;
            }
            if (c instanceof Container nested) {
                JButton found = findButton(nested, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean hasEnabledOptionButtons(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof AbstractButton b && !(b instanceof JButton) && b.isEnabled()) {
                return true;
            }
            if (c instanceof Container nested && hasEnabledOptionButtons(nested)) {
                return true;
            }
        }
        return false;
    }
}
