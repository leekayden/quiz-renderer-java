package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * "My Attempts" list: status chips, score badges, and routing — submitted →
 * review, in-progress → resume, abandoned → quiz details (web parity).
 */
public class AttemptsView extends JPanel implements MainFrame.Refreshable {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a");

    private final MainFrame frame;
    private final AppContext ctx;
    private final AttemptDao attemptDao = new AttemptDao();
    private final JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    public AttemptsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("My Attempts", 18f));
        add(Tasks.muted("Review your past quiz attempts and answers."), "wrap 10");

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 0));
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll, "grow, pushy");
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            show("Log in to track your attempts.");
            return;
        }
        list.removeAll();
        list.add(Tasks.muted("Loading…"));
        list.revalidate();
        Tasks.run("Attempts", () -> attemptDao.listForUser(ctx.user().id(), 200),
                this::render, err -> show("Could not load attempts: " + err.getMessage()));
    }

    private void render(List<AttemptDao.AttemptListRow> attempts) {
        list.removeAll();
        if (attempts.isEmpty()) {
            show("No attempts yet.");
            return;
        }
        for (AttemptDao.AttemptListRow a : attempts) {
            boolean resumable = "IN_PROGRESS".equals(a.status());
            boolean abandoned = "ABANDONED".equals(a.status());

            JPanel row = new JPanel(new MigLayout("fillx, insets 10 14", "[grow][]"));
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                    UIManager.getColor("Component.borderColor")));
            row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JPanel left = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
            left.setOpaque(false);
            left.add(new JLabel(a.quizTitle()) {{
                setFont(getFont().deriveFont(Font.BOLD, 13f));
            }});
            Instant when = a.submittedAt() != null ? a.submittedAt() : a.startedAt();
            String meta = DATE_TIME.format(when.atZone(ZoneId.systemDefault()));
            if (resumable) meta += " · in progress";
            if (abandoned) meta += " · abandoned";
            if ("SYNCED_FROM_OFFLINE".equals(a.status())) meta += " · synced from offline";
            left.add(Tasks.muted(meta));
            row.add(left, "growx");

            if (a.score() != null) {
                Grades.GradeBand grade = Grades.forScore(a.score());
                row.add(Badges.pill(String.format("%.0f%% · %s", a.score(), grade.grade()), grade.color()));
            } else if (resumable) {
                row.add(Badges.pill("Resume", ThemeManager.accent()));
            } else if (abandoned) {
                row.add(Badges.muted("Abandoned"));
            }

            row.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (a.score() != null) {
                        frame.openAttemptReview(a.id());
                    } else if (resumable) {
                        AttemptFlow.open(frame, ctx, a.quizId(), a.id());
                    } else {
                        frame.openQuizDetail(a.quizId());
                    }
                }
            });
            list.add(row, "growx");
        }
        list.revalidate();
        list.repaint();
    }

    private void show(String message) {
        list.removeAll();
        list.add(Tasks.muted(message), "growx, gaptop 30");
        list.revalidate();
        list.repaint();
    }
}
