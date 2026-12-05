package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AssignmentDao;
import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableRenderers;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Landing screen: assignments, recent attempts, the grading scale and uplinked quizzes. */
public final class DashboardView extends JPanel implements Refreshable {

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm");

    private final Navigator navigator;
    private final AppContext ctx;
    private final AssignmentDao assignments = new AssignmentDao();
    private final AttemptDao attempts = new AttemptDao();

    private final JLabel pageTitle = Labels.title(I18n.tr("dashboard.title"));
    private final JPanel body = Panels.sections();

    public DashboardView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;

        JPanel header = Panels.column();
        header.add(pageTitle);
        header.add(Labels.description(I18n.tr("dashboard.description")));

        add(header, "growx");
        add(Panels.pageScroll(body), "grow, pushy");
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            Panels.clear(body);
            body.add(Labels.muted("Sign in to see your dashboard."));
            return;
        }
        body.removeAll();
        body.add(Labels.muted("Loading your dashboard…"));
        body.revalidate();

        Tasks.run("Dashboard", () -> new Data(
                        assignments.forUser(ctx.user().id()),
                        attempts.listForUser(ctx.user().id(), 8),
                        assignments.uplinksForUser(ctx.user().id())),
                this::render,
                error -> {
                    Panels.clear(body);
                    body.add(Dialogs.inlineError("Could not load the dashboard: "
                            + Dialogs.describe(error)));
                });
    }

    private void render(Data data) {
        Panels.clear(body);
        pageTitle.setText(I18n.tr("dashboard.welcome", ctx.user().displayName()));

        body.add(assignmentSection(data.assignments()), "growx");
        body.add(attemptSection(data.attempts()), "growx");
        body.add(gradingScale(), "growx");
        if (!data.uplinks().isEmpty()) {
            body.add(uplinkSection(data.uplinks()), "growx");
        }
    }

    // ── assignments ─────────────────────────────────────────────────────────

    private JPanel assignmentSection(List<AssignmentDao.AssignmentRow> rows) {
        JPanel section = Panels.column();
        section.add(Panels.sectionHeader(I18n.tr("dashboard.assignments"),
                Buttons.compactLink(I18n.tr("dashboard.browseAll"),
                        () -> navigator.show(View.QUIZZES))), "growx");

        TableView<AssignmentDao.AssignmentRow> table = TableView.of("Assignments",
                Columns.text("Assignment", 340, row -> row.quizTitle() != null
                        ? row.quizTitle() : row.groupName() != null ? row.groupName() : "Unknown"),
                Columns.text("Type", 80, row -> row.quizId() != null ? "Quiz" : "Group"),
                Columns.of("Due", 150, Instant.class, AssignmentDao.AssignmentRow::dueAt,
                        TableRenderers.colored(value -> dueLabel((Instant) value),
                                value -> dueColor((Instant) value))),
                Columns.text("Status", 140, this::statusLabel));
        table.onActivate(row -> openAssignment(row));
        table.setEmptyText("No assignments yet — browse the quiz library to get started.");
        table.table().getAccessibleContext().setAccessibleDescription(
                "Select an assignment and press Enter to open it.");

        JPanel footer = Panels.actions(table.openButton(I18n.tr("dashboard.openAssignment")));
        section.add(table, "growx, h 190!");
        section.add(footer, "growx");
        return section;
    }

    private void openAssignment(AssignmentDao.AssignmentRow assignment) {
        if (assignment.quizId() != null) {
            navigator.openQuizDetail(assignment.quizId());
        } else if (assignment.groupId() != null) {
            navigator.showQuizzesFiltered(null, assignment.groupId());
        }
    }

    private String statusLabel(AssignmentDao.AssignmentRow assignment) {
        boolean archived = assignment.quizId() != null
                && assignment.quizExpiresAt() != null
                && Expiry.isExpired(Instant.parse(assignment.quizExpiresAt()));
        if (archived) {
            return assignment.isOptional() ? "Archived · optional" : "Archived";
        }
        return assignment.isOptional() ? "Optional" : "Required";
    }

    private String dueLabel(Instant dueAt) {
        if (dueAt == null) {
            return "None";
        }
        Instant now = Instant.now();
        String prefix = dueAt.isBefore(now) ? "Overdue · "
                : dueAt.isBefore(now.plusSeconds(48 * 3600)) ? "Due soon · " : "Due ";
        return prefix + SHORT_DATE.format(dueAt.atZone(ZoneId.systemDefault()));
    }

    private java.awt.Color dueColor(Instant dueAt) {
        if (dueAt == null) {
            return Palette.mutedText();
        }
        Instant now = Instant.now();
        if (dueAt.isBefore(now)) {
            return Palette.danger();
        }
        return dueAt.isBefore(now.plusSeconds(48 * 3600))
                ? Palette.warning() : Palette.text();
    }

    // ── recent attempts ─────────────────────────────────────────────────────

    private JPanel attemptSection(List<AttemptDao.AttemptListRow> rows) {
        JPanel section = Panels.column();
        section.add(Panels.sectionHeader(I18n.tr("dashboard.recentAttempts"),
                Buttons.compactLink(I18n.tr("dashboard.viewAll"),
                        () -> navigator.show(View.ATTEMPTS))), "growx");

        TableView<AttemptDao.AttemptListRow> table = TableView.of("Recent attempts",
                Columns.text("Quiz", 340, AttemptDao.AttemptListRow::quizTitle),
                Columns.text("Status", 110, row -> AttemptsView.displayStatus(row.status())),
                Columns.of("Score", 130, Double.class, AttemptDao.AttemptListRow::score,
                        TableRenderers.semantic(AttemptsView::scoreLabel,
                                value -> Palette.text())),
                Columns.of("Date", 150, Instant.class,
                        row -> row.submittedAt() != null ? row.submittedAt() : row.startedAt(),
                        TableRenderers.date(DATE_TIME)));
        table.onActivate(row -> AttemptsView.open(navigator, ctx, row));
        table.setEmptyText("No attempts yet — take a quiz to see it here.");
        table.table().getAccessibleContext().setAccessibleDescription(
                "Select an attempt and press Enter to review or resume it.");

        section.add(table, "growx, h 210!");
        section.add(Panels.actions(table.openButton(I18n.tr("dashboard.openAttempt"))), "growx");
        return section;
    }

    // ── grading scale ───────────────────────────────────────────────────────

    private JPanel gradingScale() {
        JPanel section = Panels.column();
        section.add(Labels.heading(I18n.tr("dashboard.gradingScale")), "growx");

        JPanel card = new JPanel(new MigLayout("fillx, insets 12, wrap 1", "[grow]"));
        card.setBorder(BorderFactory.createLineBorder(Palette.border()));
        for (Grades.GradeBand band : Grades.SCALE) {
            JPanel row = new JPanel(new MigLayout("insets 3 0", "[]10[82!][96!][grow]60!"));
            row.setOpaque(false);
            row.add(new ColorDot(band.color()), "aligny center");
            row.add(Labels.bold(band.grade()));
            row.add(Labels.small(band.rangeLabel()));
            row.add(Labels.small(band.description()));
            row.add(Labels.small(band.gradePoint() == null ? "—"
                    : String.format("%.1f", band.gradePoint())), "alignx right");
            card.add(row, "growx");
        }
        section.add(card, "growx");
        return section;
    }

    // ── uplinked ────────────────────────────────────────────────────────────

    private JPanel uplinkSection(List<AssignmentDao.UplinkRow> uplinks) {
        JPanel section = Panels.column();
        section.add(Panels.sectionHeader(I18n.tr("dashboard.uplinked"),
                Buttons.compactLink(I18n.tr("dashboard.manage"),
                        () -> navigator.show(View.UPLINK))), "growx");

        JPanel chips = new JPanel(new MigLayout("insets 0, wrap 4", "[]8"));
        chips.setOpaque(false);
        for (AssignmentDao.UplinkRow uplink : uplinks) {
            String quizId = uplink.quizId();
            chips.add(Buttons.link(uplink.title(), () -> navigator.openQuizDetail(quizId)));
        }
        section.add(chips, "growx");
        return section;
    }

    private record Data(List<AssignmentDao.AssignmentRow> assignments,
                        List<AttemptDao.AttemptListRow> attempts,
                        List<AssignmentDao.UplinkRow> uplinks) {
    }

    /** Small painted colour marker for the grading scale. */
    private static final class ColorDot extends JPanel {

        private final java.awt.Color color;

        ColorDot(java.awt.Color color) {
            this.color = color;
            setOpaque(false);
            setPreferredSize(new Dimension(10, 10));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color);
                g.fillOval(0, 0, getWidth(), getHeight());
            } finally {
                g.dispose();
            }
        }
    }
}
