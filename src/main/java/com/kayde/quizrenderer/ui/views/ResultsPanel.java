package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.Map;

/** Desktop results summary, delivery status, and per-question review. */
public final class ResultsPanel extends JPanel {

    public record Delivery(String status, String app) {}

    /**
     * @param onRetake    may be null (read-only review contexts)
     * @param returnHref  external app URL to return to, if any
     * @param retakeLabel e.g. "Retake Quiz"
     */
    public ResultsPanel(QuizJson quiz, String quizId, Map<String, Object> responses,
                        double score, int correctCount, boolean guest, boolean offline,
                        Delivery delivery, String returnHref, String retakeLabel,
                        Runnable onRetake, Runnable onDashboard, Runnable onDetails) {
        setLayout(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

        Grades.GradeBand grade = Grades.forScore(score);
        int pct = (int) Math.round(score);

        // ── score summary ─────────────────────────────────────────────
        JPanel card = new JPanel(new MigLayout(
                "fillx, insets 14 16, gapx 16", "[grow][grow][grow][grow]"));
        card.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
        card.add(metric("Score", pct + "%", grade.color()), "growx");
        card.add(metric("Correct", correctCount + " of "
                + quiz.questions().size(), null), "growx");
        card.add(metric("Grade", grade.grade() + " · " + grade.description(),
                grade.color()), "growx");
        card.add(metric("Grade points", grade.gradePoint() == null ? "—"
                : String.format("%.1f", grade.gradePoint()), null), "growx");

        if (guest) {
            card.add(note("Completed in Guest Mode — attempts are not saved.", ThemeManager.mutedFg()),
                    "alignx center, wrap");
        } else if (offline) {
            card.add(note("Score saved offline — will sync when you reconnect.", ThemeManager.warning()),
                    "alignx center, wrap");
        }
        if (delivery != null && delivery.app() != null) {
            boolean delivered = "DELIVERED".equals(delivery.status());
            card.add(note(delivered
                            ? "Result saved to " + appLabel(delivery.app()) + " — it counts toward your progress there."
                            : "Couldn't reach " + appLabel(delivery.app())
                            + " just now — your result will retry automatically.",
                    delivered ? ThemeManager.success() : ThemeManager.warning()),
                    "alignx center, wrap");
        }
        add(card, "growx");

        // ── review ────────────────────────────────────────────────────
        if (!QuizJson.FEEDBACK_NONE.equals(quiz.feedbackModeOrDefault())) {
            JLabel heading = com.kayde.quizrenderer.ui.components.Tasks.heading("Review", 13f);
            add(heading, "growx, gaptop 14, gapbottom 4");
            int i = 1;
            for (Question q : quiz.questions()) {
                boolean correct = Answers.isCorrect(q, responses.get(q.id()));
                JPanel row = new JPanel(new MigLayout("fillx, wrap 1, insets 8 12", "[grow]"));
                Color tone = correct ? ThemeManager.success() : ThemeManager.danger();
                row.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 3, 0, 0, tone),
                        BorderFactory.createEmptyBorder(8, 10, 8, 10)));

                JPanel head = new JPanel(new MigLayout("insets 0", "[][grow]"));
                head.setOpaque(false);
                JLabel verdict = new JLabel(correct ? "Correct" : "Incorrect");
                verdict.setForeground(tone);
                verdict.setFont(verdict.getFont().deriveFont(Font.BOLD));
                head.add(verdict);
                MarkdownPane text = new MarkdownPane();
                text.setFont(text.getFont().deriveFont(12f));
                text.setMarkdown("Q" + i + " · " + q.text());
                text.setForeground(row.getForeground());
                head.add(text, "growx");
                row.add(head, "growx, wrap 4");

                String answerLabel = Answers.answerLabel(q, responses.get(q.id()));
                row.add(new JLabel("Your answer: " + answerLabel) {{
                    setForeground(ThemeManager.mutedFg());
                    setFont(getFont().deriveFont(11f));
                }}, "growx, gapleft 20");

                if (!correct && q.explanation() != null && !q.explanation().isBlank()) {
                    JPanel explRow = new JPanel(new MigLayout("fillx, insets 0, wrap 1", "[grow]"));
                    explRow.setOpaque(false);
                    JLabel explLabel = new JLabel("Explanation:") {{
                        setForeground(ThemeManager.mutedFg());
                        setFont(getFont().deriveFont(Font.BOLD, 11f));
                    }};
                    explRow.add(explLabel, "wrap 2");
                    MarkdownPane expl = new MarkdownPane();
                    expl.setFont(expl.getFont().deriveFont(11f));
                    expl.setMarkdown(q.explanation());
                    explRow.add(expl, "growx");
                    row.add(explRow, "growx, gapleft 20, gaptop 2");
                }
                add(row, "growx, gapbottom 6");
                i++;
            }
        }

        // ── actions ───────────────────────────────────────────────────
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        if (returnHref != null) {
            JButton back = new JButton("Return to " + hostOf(returnHref));
            back.addActionListener(e -> openBrowser(returnHref));
            actions.add(back);
        }
        if (onDashboard != null) {
            JButton dash = new JButton(guest ? "Browse Quizzes" : "Dashboard");
            dash.addActionListener(e -> onDashboard.run());
            actions.add(dash);
        }
        if (onDetails != null) {
            JButton details = new JButton("Quiz Details");
            details.addActionListener(e -> onDetails.run());
            actions.add(details);
        }
        if (onRetake != null) {
            JButton retake = new JButton(retakeLabel == null ? "Retake Quiz" : retakeLabel);
            retake.addActionListener(e -> onRetake.run());
            actions.add(retake);
        }
        add(actions, "growx, gaptop 8");
    }

    private static JPanel metric(String label, String value, Color valueColor) {
        JPanel panel = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 3", "[grow]"));
        panel.setOpaque(false);
        panel.add(Tasks.muted(label), "growx");
        JLabel text = new JLabel(value);
        text.setFont(text.getFont().deriveFont(Font.BOLD, 16f));
        if (valueColor != null) text.setForeground(valueColor);
        panel.add(text, "growx");
        return panel;
    }

    private static JLabel note(String text, Color color) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(l.getFont().deriveFont(11f));
        l.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(color), BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        return l;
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
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(new java.net.URI(url));
            }
        } catch (Exception ignored) {
        }
    }

}
