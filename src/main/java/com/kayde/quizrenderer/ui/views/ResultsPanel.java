package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Results screen: the score on one line, the delivery state, the review of
 * each question, and the actions that lead back into the app.
 *
 * <p>Stock components at look-and-feel defaults: plain labels in a row for the
 * score, one titled box for the review, plain buttons at the end.
 */
public final class ResultsPanel extends JPanel {

    public record Delivery(String status, String app) {
    }

    public ResultsPanel(QuizJson quiz, Map<String, Object> responses, double score,
                        int correctCount, boolean guest, boolean offline,
                        Delivery delivery, String returnHref, String retakeLabel,
                        Runnable onRetake, Runnable onDashboard, Runnable onDetails) {
        super(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

        Grades.GradeBand grade = Grades.forScore(score);
        List<JComponent> sections = new ArrayList<>();
        sections.add(summary(score, correctCount, quiz.questions().size(), grade));
        sections.addAll(notes(guest, offline, delivery));
        if (!QuizJson.FEEDBACK_NONE.equals(quiz.feedbackModeOrDefault())) {
            sections.add(review(quiz, responses));
        }
        sections.add(actions(guest, returnHref, retakeLabel, onRetake, onDashboard, onDetails));

        boolean first = true;
        for (JComponent section : sections) {
            add(section, first ? "growx" : "growx, gaptop " + UiMetrics.SECTION_GAP);
            first = false;
        }
    }

    /** Score, correct count, grade and grade points, each a muted name beside a value. */
    private static JComponent summary(double score, int correctCount, int total,
                                      Grades.GradeBand grade) {
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.add(metric("Score", Math.round(score) + "%", grade.color()));
        row.add(Panels.gap(32));
        row.add(metric("Correct", correctCount + " of " + total, null));
        row.add(Panels.gap(32));
        row.add(metric("Grade", grade.grade() + " · " + grade.description(), grade.color()));
        row.add(Panels.gap(32));
        row.add(metric("Grade points", grade.gradePoint() == null ? "—"
                : String.format("%.1f", grade.gradePoint()), null));
        return row;
    }

    // A BoxLayout row, not a FlowLayout one: FlowLayout pads the start of a
    // row with its gap, which pushed the summary in from the left edge.
    private static JComponent metric(String name, String value, Color valueColor) {
        JPanel metric = new JPanel();
        metric.setLayout(new BoxLayout(metric, BoxLayout.X_AXIS));
        metric.add(Labels.muted(name));
        metric.add(Panels.gap(4));
        metric.add(Labels.of(value, Typography.heading(), valueColor));
        return metric;
    }

    /** What became of the attempt; only the lines that apply are on show. */
    private static List<JLabel> notes(boolean guest, boolean offline, Delivery delivery) {
        List<JLabel> notes = new ArrayList<>();
        if (guest) {
            notes.add(coloured("Completed in guest mode — this attempt is not saved.",
                    Palette.mutedText()));
        } else if (offline) {
            notes.add(coloured("Saved offline — it will sync when the connection returns.",
                    Palette.warning()));
        }
        if (delivery != null && delivery.app() != null) {
            boolean delivered = "DELIVERED".equals(delivery.status());
            notes.add(coloured(delivered
                            ? "Result sent to " + appLabel(delivery.app())
                            + " — it counts toward your progress there."
                            : "Could not reach " + appLabel(delivery.app())
                            + " — the result will be sent again automatically.",
                    delivered ? Palette.success() : Palette.warning()));
        }
        return notes;
    }

    private static JLabel coloured(String text, Color color) {
        return Labels.of(text, Typography.body(), color);
    }

    private static JPanel review(QuizJson quiz, Map<String, Object> responses) {
        JPanel review = Panels.group("Review");
        int number = 1;
        for (Question question : quiz.questions()) {
            review.add(reviewRow(number, question, responses.get(question.id())), "span, growx, gaptop 8");
            number++;
        }
        return review;
    }

    private static JPanel reviewRow(int number, Question question, Object response) {
        boolean correct = Answers.isCorrect(question, response);
        Color tone = correct ? Palette.success() : Palette.danger();

        JPanel row = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 2", "[grow]"));
        row.add(Labels.of(number + ". " + (correct ? "Correct" : "Incorrect"),
                Typography.bold(), tone), "growx");

        MarkdownPane prompt = new MarkdownPane(true);
        prompt.setMarkdown(question.text() == null ? "" : question.text());
        row.add(prompt, "growx");

        row.add(Labels.small("Your answer: " + Answers.answerLabel(question, response)), "growx");

        if (!correct && question.explanation() != null && !question.explanation().isBlank()) {
            row.add(Labels.small("Explanation"), "gaptop 4");
            MarkdownPane explanation = new MarkdownPane(true);
            explanation.setMarkdown(question.explanation());
            row.add(explanation, "growx");
        }
        return row;
    }

    private static JPanel actions(boolean guest, String returnHref, String retakeLabel,
                                  Runnable onRetake, Runnable onDashboard, Runnable onDetails) {
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, UiMetrics.CONTROL_GAP, 0));

        if (returnHref != null) {
            actions.add(button("Return to " + hostOf(returnHref), () -> openBrowser(returnHref)));
        }
        if (onDashboard != null) {
            actions.add(button(guest ? "Browse quizzes" : "Dashboard", onDashboard));
        }
        if (onDetails != null) {
            actions.add(button("Quiz details", onDetails));
        }
        if (onRetake != null) {
            actions.add(button(retakeLabel == null ? "Retake quiz" : retakeLabel, onRetake));
        }
        return actions;
    }

    private static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> action.run());
        return button;
    }

    static String appLabel(String app) {
        return switch (app) {
            case "learnjapanese" -> "Learn Japanese";
            case "learnrussian" -> "Learn Russian";
            default -> app;
        };
    }

    private static String hostOf(String url) {
        try {
            return new java.net.URI(url).getHost();
        } catch (Exception e) {
            return "app";
        }
    }

    private static void openBrowser(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
            }
        } catch (Exception ignored) {
            // Nothing to do: the URL is also visible in the button label.
        }
    }
}
