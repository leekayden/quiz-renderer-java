package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.views.ResultsPanel;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sample attempt screens for the development harness ({@code --shot
 * attempt:SCREEN}), built from a quiz held in memory so no database is
 * needed. Tests use the same quiz and session.
 */
public final class AttemptSamples {

    public static final String SCREEN_COVER = "cover";
    public static final String SCREEN_NOTES = "notes";
    public static final String SCREEN_WORKSPACE = "workspace";
    public static final String SCREEN_ALL = "all";
    /** Every question, scrolled to the last: the rest of the list when the screen cuts it off. */
    public static final String SCREEN_ALL_END = "all-end";
    public static final String SCREEN_RESULTS = "results";

    /** Every question type, a hint, an explanation, notes and a time limit. */
    private static final String QUIZ = """
            {
              "title": "Europe after 1648",
              "description": "A short quiz on the **peace settlements** of early modern Europe. Each question can be checked as soon as it is answered.",
              "feedbackMode": "immediate",
              "timeLimit": 600,
              "coverNotes": [
                "Read every question before you answer it.",
                "Some questions carry **two points**; the rest carry one.",
                "You may leave and come back: your answers are saved as a draft."
              ],
              "questions": [
                { "id": "q1", "type": "single", "points": 2,
                  "text": "Which settlement ended the Thirty Years' War in 1648?",
                  "hint": "It gave the German princes the right to choose their own religion.",
                  "explanation": "The Peace of Westphalia ended the war in 1648.",
                  "options": [
                    {"id":"a","label":"The Peace of Augsburg"},
                    {"id":"b","label":"The Peace of Westphalia"},
                    {"id":"c","label":"The Congress of Vienna"},
                    {"id":"d","label":"The Treaty of Utrecht"} ],
                  "answer": "b" },
                { "id": "q2", "type": "multiple", "points": 1,
                  "text": "Which two states emerged as great powers during the 18th century?",
                  "explanation": "Prussia and Russia rose under Frederick William I and Peter the Great.",
                  "options": [
                    {"id":"a","label":"Prussia"},
                    {"id":"b","label":"Portugal"},
                    {"id":"c","label":"Russia"},
                    {"id":"d","label":"Denmark"} ],
                  "answers": ["a","c"] },
                { "id": "q3", "type": "true-false", "points": 1,
                  "text": "The Congress of Vienna was held after the Napoleonic Wars.",
                  "answer": true },
                { "id": "q4", "type": "short-answer", "points": 2,
                  "text": "Name the process by which green plants make sugar from light.",
                  "hint": "It happens in the leaves.",
                  "answer": "photosynthesis" },
                { "id": "q5", "type": "ordering", "points": 1,
                  "text": "Put these events in order, earliest first.",
                  "items": [
                    {"id":"a","label":"The Congress of Vienna"},
                    {"id":"b","label":"The Peace of Westphalia"},
                    {"id":"c","label":"The Storming of the Bastille"} ],
                  "answer": ["b","c","a"] },
                { "id": "q6", "type": "fill-blank", "points": 1,
                  "text": "Water boils at {{blank}} °C and freezes at {{blank}} °C at sea level.",
                  "answers": ["100","0"] },
                { "id": "q7", "type": "matching", "points": 1,
                  "text": "Match each treaty with the war it ended.",
                  "prompts": [
                    {"id":"p1","label":"The Peace of Westphalia"},
                    {"id":"p2","label":"The Treaty of Utrecht"} ],
                  "responses": [
                    {"id":"r1","label":"The War of the Spanish Succession"},
                    {"id":"r2","label":"The Thirty Years' War"} ],
                  "answer": {"p1":"r2","p2":"r1"} }
              ]
            }
            """;

    private AttemptSamples() {
    }

    /** The row's description is what the cover shows, as in the app. */
    public static QuizDao.QuizDetail sampleQuiz() {
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-sample", "Europe after 1648",
                "A short quiz on the **peace settlements** of early modern Europe.",
                null, null, 7, "IMMEDIATE", true, null, null, null, null);
        return new QuizDao.QuizDetail(row, QUIZ, List.of());
    }

    /**
     * An attempt part way through: question 1 checked and right, 2 checked
     * and wrong, 3 and 4 answered but not checked, 5 and 6 half answered,
     * 7 untouched.
     */
    public static AttemptSession sampleSession(QuizDao.QuizDetail quiz) {
        Map<String, Object> responses = new LinkedHashMap<>();
        responses.put("q1", "b");
        responses.put("q2", List.of("a"));
        responses.put("q3", Boolean.TRUE);
        responses.put("q4", "photosynthesis");
        responses.put("q5", List.of("b", "a", "c"));
        responses.put("q6", List.of("100", ""));
        responses.put(AttemptSession.META_GRADED, List.of("q1", "q2"));
        AttemptDao.AttemptRow attempt = new AttemptDao.AttemptRow("att-sample", "u1", "quiz-sample",
                "IN_PROGRESS", null, responses, Instant.now(), null);
        return AttemptSession.of(null, quiz, attempt, false);
    }

    /** The window the harness captures: {@code cover}, {@code notes}, {@code workspace}, {@code all}, {@code all-end} or {@code results}. */
    public static JFrame window(String screen) {
        AttemptSession session = sampleSession(sampleQuiz());
        JFrame frame = new JFrame(I18n.tr("attempt.windowTitle", session.detail().row().title()));
        frame.setSize(1040, 800);
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        switch (screen) {
            case SCREEN_COVER -> {
                CoverPanel cover = new CoverPanel(session, () -> { });
                frame.setContentPane(Panels.pageScroll(cover));
                frame.getRootPane().setDefaultButton(cover.startButton());
            }
            case SCREEN_WORKSPACE, SCREEN_ALL, SCREEN_ALL_END, SCREEN_NOTES -> {
                AttemptWorkspace workspace = new AttemptWorkspace(session, () -> { }, () -> { });
                frame.setJMenuBar(workspace.menuBar());
                frame.setContentPane(workspace);
                if (SCREEN_ALL.equals(screen) || SCREEN_ALL_END.equals(screen)) {
                    // Every question type in one view. The screen sets how much
                    // of it is visible, so "all-end" shows what "all" cannot.
                    frame.setSize(1040, 2000);
                    workspace.setAllMode(true);
                    workspace.showQuestion(SCREEN_ALL_END.equals(screen) ? session.questionCount() - 1 : 0);
                } else {
                    // The short-answer question: a hint, two points, and a check waiting.
                    workspace.showQuestion(3);
                    if (SCREEN_NOTES.equals(screen)) {
                        first(workspace, JTabbedPane.class).setSelectedIndex(1);
                    }
                }
                JLabel timer = workspace.timerLabel();
                timer.setText("09:58");
                timer.setVisible(true);
            }
            case SCREEN_RESULTS -> {
                ResultsPanel results = new ResultsPanel(session.quiz(), session.answerResponses(),
                        43.0, 3, false, false,
                        new ResultsPanel.Delivery("DELIVERED", "learnjapanese"),
                        "https://learnjapanese.example.com", I18n.tr("quizzes.detail.retake"),
                        () -> { }, () -> { }, () -> { });
                frame.setContentPane(Panels.page());
                frame.getContentPane().add(Panels.pageScroll(results), "grow, pushy");
            }
            default -> throw new IllegalArgumentException("Unknown attempt screen: " + screen);
        }
        frame.setLocationRelativeTo(null);
        return frame;
    }

    private static <T extends Component> T first(Container root, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T nested = first(container, type);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }
}
