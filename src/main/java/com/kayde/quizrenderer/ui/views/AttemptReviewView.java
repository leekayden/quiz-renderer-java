package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Shuffle;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import net.miginfocom.swing.MigLayout;

import javax.swing.JPanel;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Read-only review of a submitted attempt, in the order the attempt showed. */
public final class AttemptReviewView extends JPanel {

    private static final DateTimeFormatter SUBMITTED =
            DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm");

    private final Navigator navigator;
    private final AppContext ctx;
    private final AttemptDao attempts = new AttemptDao();
    private final JPanel body = Panels.column();

    public AttemptReviewView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET, "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;
        add(Panels.pageScroll(body), "grow");
    }

    public void load(String attemptId) {
        Panels.clear(body);
        body.add(Labels.muted("Loading attempt…"));
        Tasks.run("Attempt review", () -> attempts.findForReview(ctx.user().id(), attemptId),
                bundle -> {
                    Panels.clear(body);
                    if (bundle == null || bundle.quizDetail() == null) {
                        body.add(Labels.muted("Attempt not found."));
                        return;
                    }
                    render(bundle);
                },
                error -> {
                    Panels.clear(body);
                    body.add(Dialogs.inlineError("Could not load the attempt: "
                            + Dialogs.describe(error)));
                });
    }

    private void render(AttemptDao.ReviewBundle bundle) {
        AttemptDao.AttemptRow attempt = bundle.attempt();
        var detail = bundle.quizDetail();

        body.add(Buttons.back("Back to attempts", () -> navigator.show(View.ATTEMPTS)));

        QuizJson raw = detail.quizJson();
        List<Question> ordered = raw.shuffleQuestionsOrDefault()
                ? Shuffle.shuffleQuestions(raw.questions(), attempt.id())
                : raw.questions();
        int correctCount = (int) ordered.stream()
                .filter(q -> Answers.isCorrect(q, attempt.responses().get(q.id())))
                .count();
        String mode = detail.row().feedbackMode() == null
                ? raw.feedbackModeOrDefault() : detail.row().feedbackMode().toLowerCase();
        QuizJson quiz = new QuizJson(raw.id(), detail.row().title(), detail.row().description(),
                raw.coverNotes(), mode, raw.timeLimit(), raw.shuffleQuestions(),
                raw.shuffleOptions(), ordered);

        double score = attempt.score() == null ? 0 : attempt.score();
        Grades.GradeBand grade = Grades.forScore(score);
        String submitted = attempt.submittedAt() == null ? "not recorded"
                : SUBMITTED.format(attempt.submittedAt().atZone(ZoneId.systemDefault()));

        body.add(Labels.title(detail.row().title()), "gaptop 8");
        body.add(Labels.description("Submitted " + submitted + " · Grade " + grade.grade()
                + " (" + grade.description() + ", "
                + (grade.gradePoint() == null ? "—" : String.format("%.1f", grade.gradePoint()))
                + " grade points)"));
        body.add(new ResultsPanel(quiz, attempt.responses(), score, correctCount,
                        false, false, null, null, "Retake quiz",
                        () -> AttemptFlow.open(navigator, ctx, detail.row().id(), null),
                        () -> navigator.show(View.DASHBOARD),
                        () -> navigator.openQuizDetail(detail.row().id())),
                "growx, gaptop " + UiMetrics.SECTION_GAP);
        body.revalidate();
        body.repaint();
    }
}
