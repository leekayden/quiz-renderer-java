package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AssignmentDao;
import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Expiry;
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
 * Dashboard (web parity): welcome, assignments (optional/archived badges,
 * due-soon/overdue colors), recent attempts, grading scale, uplinked chips.
 */
public class DashboardView extends JPanel implements MainFrame.Refreshable {

    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("MMM d");

    private final MainFrame frame;
    private final AppContext ctx;
    private final AssignmentDao assignmentDao = new AssignmentDao();
    private final AttemptDao attemptDao = new AttemptDao();
    private final JPanel body = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    public DashboardView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20", "[grow]"));
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, "grow");
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            body.removeAll();
            body.add(Tasks.muted("Log in to see your dashboard."));
            body.revalidate();
            return;
        }
        body.removeAll();
        body.add(Tasks.muted("Loading…"));
        body.revalidate();

        Tasks.run("Dashboard", () -> new Object[]{
                assignmentDao.forUser(ctx.user().id()),
                attemptDao.listForUser(ctx.user().id(), 8),
                assignmentDao.uplinksForUser(ctx.user().id())
        }, this::render, err -> {
            body.removeAll();
            body.add(Tasks.muted("Could not load dashboard: " + err.getMessage()));
            body.revalidate();
        });
    }

    private void render(Object[] data) {
        @SuppressWarnings("unchecked")
        List<AssignmentDao.AssignmentRow> assignments = (List<AssignmentDao.AssignmentRow>) data[0];
        @SuppressWarnings("unchecked")
        List<AttemptDao.AttemptListRow> attempts = (List<AttemptDao.AttemptListRow>) data[1];
        @SuppressWarnings("unchecked")
        List<AssignmentDao.UplinkRow> uplinks = (List<AssignmentDao.UplinkRow>) data[2];

        body.removeAll();
        body.add(Tasks.heading("Welcome back, " + ctx.user().displayName(), 18f), "wrap 2");
        body.add(Tasks.muted("Here's what's on your plate."), "wrap 12");

        // ── assignments ───────────────────────────────────────────────
        body.add(Tasks.heading("Assignments", 13f), "wrap 6");
        if (assignments.isEmpty()) {
            body.add(dashed("No assignments yet."), "growx, wrap 10");
        } else {
            JPanel grid = new JPanel(new MigLayout("fillx, wrap 2, gapy 8", "[grow][grow]"));
            for (AssignmentDao.AssignmentRow a : assignments) {
                JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 12", "[grow]"));
                card.setBorder(BorderFactory.createLineBorder(
                        UIManager.getColor("Component.borderColor")));
                boolean archived = a.quizId() != null && a.quizExpiresAt() != null
                        && Expiry.isExpired(Instant.parse(a.quizExpiresAt()));

                JPanel top = new JPanel(new MigLayout("insets 0", "[grow]"));
                top.setOpaque(false);
                top.add(new JLabel(a.quizTitle() != null ? a.quizTitle()
                        : (a.groupName() != null ? a.groupName() : "Unknown")) {{
                    setFont(getFont().deriveFont(Font.BOLD, 13f));
                }});
                if (archived) top.add(Badges.muted("▣ archived"), "gapleft push, wrap");
                if (a.isOptional()) top.add(Badges.muted("optional"), "gapleft push, wrap");
                card.add(top, "growx");

                JPanel meta = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
                meta.setOpaque(false);
                if (a.dueAt() != null) {
                    boolean overdue = a.dueAt().isBefore(Instant.now());
                    boolean soon = !overdue
                            && a.dueAt().isBefore(Instant.now().plusSeconds(48 * 3600));
                    JLabel due = new JLabel((overdue ? "⚠ " : "◷ Due ")
                            + SHORT_DATE.format(a.dueAt().atZone(ZoneId.systemDefault())));
                    if (overdue) due.setForeground(ThemeManager.danger());
                    else if (soon) due.setForeground(ThemeManager.warning());
                    meta.add(due);
                }
                if (a.quizId() != null) {
                    meta.add(Tasks.linkLike("open", () -> frame.openQuizDetail(a.quizId())));
                } else if (a.groupId() != null) {
                    meta.add(Tasks.linkLike("browse group", () -> frame.showQuizzesFiltered(null, a.groupId())));
                }
                card.add(meta, "growx, gaptop 4");
                grid.add(card, "growx");
            }
            body.add(grid, "growx, wrap 12");
        }

        // ── recent attempts ───────────────────────────────────────────
        body.add(Tasks.heading("Recent Attempts", 13f), "wrap 6");
        if (attempts.isEmpty()) {
            body.add(Tasks.muted("No attempts yet."), "wrap 12");
        } else {
            JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            list.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            for (AttemptDao.AttemptListRow a : attempts) {
                JPanel row = new JPanel(new MigLayout("fillx, insets 8 14", "[grow][]"));
                row.setOpaque(false);
                if (a != attempts.get(0)) {
                    row.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                            UIManager.getColor("Component.borderColor")));
                }
                JPanel left = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
                left.setOpaque(false);
                left.add(new JLabel(a.quizTitle()));
                Instant when = a.submittedAt() != null ? a.submittedAt() : a.startedAt();
                left.add(Tasks.muted(SHORT_DATE.format(when.atZone(ZoneId.systemDefault()))
                        + ("IN_PROGRESS".equals(a.status()) ? " · in progress" : "")));
                row.add(left, "growx");
                if (a.score() != null) {
                    Grades.GradeBand g = Grades.forScore(a.score());
                    row.add(Badges.pill(String.format("%.0f%% · %s", a.score(), g.grade()), g.color()));
                    String attemptId = a.id();
                    row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    row.addMouseListener(new java.awt.event.MouseAdapter() {
                        @Override
                        public void mouseClicked(java.awt.event.MouseEvent e) {
                            frame.openAttemptReview(attemptId);
                        }
                    });
                } else if ("IN_PROGRESS".equals(a.status())) {
                    String quizId = a.quizId();
                    String attemptId = a.id();
                    row.add(Tasks.linkLike("resume", () -> AttemptFlow.open(frame, ctx, quizId, attemptId)));
                }
                list.add(row, "growx");
            }
            body.add(list, "growx, wrap 12");
        }

        // ── grading scale ─────────────────────────────────────────────
        body.add(Tasks.heading("Grading Scale", 13f), "wrap 6");
        JPanel scale = new JPanel(new MigLayout("fillx, wrap 2, insets 12", "[grow][grow]"));
        scale.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        for (Grades.GradeBand g : Grades.SCALE) {
            JPanel row = new JPanel(new MigLayout("insets 2 0", "[]8[54!][60!][grow]56!"));
            row.setOpaque(false);
            JPanel dot = new JPanel();
            dot.setBackground(g.color());
            dot.setPreferredSize(new Dimension(9, 9));
            row.add(dot);
            row.add(new JLabel(g.grade()) {{
                setFont(getFont().deriveFont(Font.BOLD, 11f));
            }});
            row.add(Tasks.muted(g.rangeLabel()));
            row.add(Tasks.muted(g.description()));
            row.add(Tasks.muted(g.gradePoint() == null ? "—"
                    : String.format("%.1f", g.gradePoint())));
            scale.add(row, "growx");
        }
        body.add(scale, "growx, wrap 12");

        // ── uplinked ──────────────────────────────────────────────────
        if (!uplinks.isEmpty()) {
            body.add(Tasks.heading("Uplinked for Offline", 13f), "wrap 6");
            JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            chips.setOpaque(false);
            for (AssignmentDao.UplinkRow u : uplinks) {
                String quizId = u.quizId();
                chips.add(Tasks.linkLike("⚡ " + u.title(), () -> frame.openQuizDetail(quizId)));
            }
            body.add(chips, "growx, wrap 10");
        }

        body.revalidate();
        body.repaint();
    }

    private static JComponent dashed(String text) {
        JLabel l = Tasks.muted(text);
        l.setBorder(BorderFactory.createDashedBorder(
                UIManager.getColor("Component.borderColor")));
        l.setPreferredSize(new Dimension(0, 60));
        l.setHorizontalAlignment(SwingConstants.CENTER);
        return l;
    }
}
