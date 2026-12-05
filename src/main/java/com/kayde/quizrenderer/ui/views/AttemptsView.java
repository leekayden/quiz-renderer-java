package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableRenderers;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Attempt history: review submitted work, resume an attempt, or open the quiz. */
public final class AttemptsView extends JPanel implements Refreshable {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern(I18n.tr("attempts.date.time"));

    private final Navigator navigator;
    private final AppContext ctx;
    private final AttemptDao attempts = new AttemptDao();
    private final TableView<AttemptDao.AttemptListRow> table;
    private final JLabel summary = Labels.description(" ");
    private final JButton openButton;

    public AttemptsView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;

        table = TableView.of("Attempt history",
                Columns.text(I18n.tr("attempts.col.quiz"), 360, AttemptDao.AttemptListRow::quizTitle),
                Columns.text(I18n.tr("attempts.col.status"), 110, row -> displayStatus(row.status())),
                Columns.of(I18n.tr("attempts.col.score"), 130, Double.class, AttemptDao.AttemptListRow::score,
                        TableRenderers.semantic(AttemptsView::scoreLabel,
                                value -> Palette.text())),
                Columns.of(I18n.tr("attempts.col.date"), 160, Instant.class, AttemptsView::when,
                        TableRenderers.date(DATE_TIME)));
        table.onActivate(row -> open(navigator, ctx, row));
        table.setEmptyText(I18n.tr("attempts.loading"));
        table.onSelection(this::describeSelection);

        openButton = table.openButton(I18n.tr("attempts.open"));
        openButton.setEnabled(false);

        add(Panels.header(I18n.tr("attempts.title"),
                I18n.tr("attempts.description"),
                Panels.actions(openButton)), "growx");
        add(table, "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);
        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            table.setMessage(I18n.tr("attempts.signIn"));
            summary.setText(I18n.tr("attempts.notSignedIn"));
            return;
        }
        summary.setText(I18n.tr("attempts.loading"));
        table.setLoading(I18n.tr("attempts.loading"));
        Tasks.run("Attempts", () -> attempts.listForUser(ctx.user().id(), 200),
                rows -> {
                    if (rows.isEmpty()) {
                        table.setEmptyText(I18n.tr("attempts.empty"));
                    }
                    table.setRows(rows);
                    summary.setText(I18n.plural("attempts.count", rows.size()));
                },
                error -> {
                    table.setMessage(I18n.tr("attempts.loadError", Dialogs.describe(error)));
                    summary.setText(" ");
                });
    }

    private void describeSelection(AttemptDao.AttemptListRow row) {
        if (row == null) {
            openButton.setText(I18n.tr("attempts.open"));
            openButton.setEnabled(false);
            return;
        }
        openButton.setText(actionLabel(row));
        openButton.setEnabled(true);
    }

    static void open(Navigator navigator, AppContext ctx, AttemptDao.AttemptListRow attempt) {
        if (attempt.score() != null) {
            navigator.openAttemptReview(attempt.id());
        } else if ("IN_PROGRESS".equals(attempt.status())) {
            AttemptFlow.open(navigator, ctx, attempt.quizId(), attempt.id());
        } else {
            navigator.openQuizDetail(attempt.quizId());
        }
    }

    private static String actionLabel(AttemptDao.AttemptListRow attempt) {
        if (attempt.score() != null) {
            return I18n.tr("attempts.review");
        }
        return "IN_PROGRESS".equals(attempt.status())
                ? I18n.tr("attempts.resume") : I18n.tr("attempts.openQuiz");
    }

    static String displayStatus(String status) {
        return switch (status) {
            case "IN_PROGRESS" -> I18n.tr("attempts.status.inProgress");
            case "SUBMITTED" -> I18n.tr("attempts.status.submitted");
            case "ABANDONED" -> I18n.tr("attempts.status.abandoned");
            default -> status;
        };
    }

    static String scoreLabel(Object value) {
        if (!(value instanceof Number number)) {
            return "—";
        }
        double score = number.doubleValue();
        return I18n.tr("attempts.score", score, Grades.forScore(score).grade());
    }

    private static Instant when(AttemptDao.AttemptListRow row) {
        return row.submittedAt() != null ? row.submittedAt() : row.startedAt();
    }

    /** Rows currently shown, for tests. */
    List<AttemptDao.AttemptListRow> rows() {
        return table.model().rows();
    }
}
