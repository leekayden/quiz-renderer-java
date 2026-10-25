package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.Map;

/**
 * Results screen (web QuizResults parity): score circle, grade badge, scale
 * legend, guest/offline notes, delivery status, return-to-app link, and the
 * per-question review list in attempt order.
 */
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

        // ── score card ────────────────────────────────────────────────
        JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 20", "[grow]"));
        card.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));

        card.add(new ScoreCircle(pct, grade.color()), "alignx center, span 1, wrap");

        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        badgeRow.setOpaque(false);
        JLabel gradeBadge = new JLabel(grade.grade());
        gradeBadge.setForeground(Color.WHITE);
        gradeBadge.setBackground(grade.color());
        gradeBadge.setOpaque(true);
        gradeBadge.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        badgeRow.add(gradeBadge);
        badgeRow.add(new JLabel(grade.description()));
        card.add(badgeRow, "alignx center, wrap");

        card.add(new JLabel(correctCount + " of " + quiz.questions().size() + " correct"),
                "alignx center, wrap 4");

        // Grade scale legend
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        legend.setOpaque(false);
        for (Grades.GradeBand g : Grades.SCALE) {
            JPanel dot = new JPanel();
            dot.setBackground(g.color());
            dot.setPreferredSize(new Dimension(8, 8));
            JPanel item = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
            item.setOpaque(false);
            item.add(dot);
            item.add(new JLabel(g.grade()) {{
                setFont(getFont().deriveFont(10f));
                setForeground(ThemeManager.mutedFg());
                setToolTipText(g.description() + " · " + g.rangeLabel());
            }});
            legend.add(item);
        }
        card.add(legend, "alignx center, wrap 6");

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
                JPanel row = new JPanel(new MigLayout("fillx, wrap 1, insets 10 14 10 28", "[grow]"));
                Color tone = correct ? new Color(0x16A34A) : new Color(0xDC2626);
                Color bg = ThemeManager.isDark() ? tone.darker().darker() : tone.brighter().brighter();
                row.setBackground(bg);
                row.setOpaque(true);
                row.setBorder(BorderFactory.createLineBorder(tone));

                JPanel head = new JPanel(new MigLayout("insets 0", "[]8[grow]"));
                head.setOpaque(false);
                JPanel marker = new JPanel();
                marker.setBackground(tone);
                marker.setPreferredSize(new Dimension(10, 10));
                head.add(marker);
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
                }}, "growx, indent 20");

                if (!correct && q.explanation() != null && !q.explanation().isBlank()) {
                    MarkdownPane expl = new MarkdownPane();
                    expl.setFont(expl.getFont().deriveFont(11f));
                    expl.setMarkdown(q.explanation());
                    row.add(expl, "growx, indent 20, gaptop 2");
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

    /** Big circular score badge, custom-painted. */
    private static final class ScoreCircle extends JComponent {
        private final int pct;
        private final Color color;

        ScoreCircle(int pct, Color color) {
            this.pct = pct;
            this.color = color;
            setPreferredSize(new Dimension(88, 88));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int size = 84;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;
            int stroke = 6;
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 40));
            g2.setStroke(new BasicStroke(stroke));
            g2.drawOval(x + stroke / 2, y + stroke / 2, size - stroke, size - stroke);
            g2.setColor(color);
            g2.drawArc(x + stroke / 2, y + stroke / 2, size - stroke, size - stroke, 90,
                    -(int) (360 * Math.min(1, Math.max(0, pct / 100.0))));
            String text = pct + "%";
            Font f = g2.getFont().deriveFont(Font.BOLD, 22f);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(getForeground());
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2,
                    getHeight() / 2 + fm.getAscent() / 2 - 2);
            g2.dispose();
        }
    }
}
