package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Shuffle;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Attempt review screen: submitted date, grade + grade point, the full
 * results + review (in the attempt's shuffled order) and a retake entry
 * point (web /attempts/[id] parity).
 */
public class AttemptReviewView extends JPanel {

    private static final DateTimeFormatter SUBMITTED =
            DateTimeFormatter.ofPattern("MMMM d, yyyy 'at' h:mm a");

    private final MainFrame frame;
    private final AppContext ctx;
    private final AttemptDao attemptDao = new AttemptDao();
    private final JPanel body = new JPanel(new MigLayout("fillx, insets 0, wrap 1", "[grow]"));

    public AttemptReviewView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20", "[grow]"));
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, "grow");
    }

    public void load(String attemptId) {
        body.removeAll();
        body.add(Tasks.muted("Loading…"));
        body.revalidate();

        Tasks.run("Attempt review", () -> attemptDao.findForReview(ctx.user().id(), attemptId),
                bundle -> {
                    body.removeAll();
                    if (bundle == null || bundle.quizDetail() == null) {
                        body.add(Tasks.muted("Attempt not found."));
                        body.revalidate();
                        return;
                    }
                    render(bundle);
                },
                err -> {
                    body.removeAll();
                    body.add(Tasks.muted("Could not load review: " + err.getMessage()));
                    body.revalidate();
                });
    }

    private void render(AttemptDao.ReviewBundle bundle) {
        var attempt = bundle.attempt();
        var detail = bundle.quizDetail();

        JButton back = Tasks.linkLike("< All attempts", () -> frame.showView(MainFrame.View.ATTEMPTS));
        body.add(back, "growx, wrap 4");

        QuizJson raw = detail.quizJson();
        List<com.kayde.quizrenderer.core.quiz.Question> questions = raw.shuffleQuestionsOrDefault()
                ? Shuffle.shuffleQuestions(raw.questions(), attempt.id())
                : raw.questions();
        // Present questions in the order this attempt showed them.
        int correctCount = (int) questions.stream()
                .filter(q -> Answers.isCorrect(q, attempt.responses().get(q.id()))).count();
        String mode = detail.row().feedbackMode() == null
                ? raw.feedbackModeOrDefault() : detail.row().feedbackMode().toLowerCase();
        QuizJson ordered = new QuizJson(raw.id(), detail.row().title(), detail.row().description(),
                raw.coverNotes(), mode, raw.timeLimit(), raw.shuffleQuestions(),
                raw.shuffleOptions(), questions);

        Grades.GradeBand grade = Grades.forScore(attempt.score() == null ? 0 : attempt.score());

        body.add(Tasks.heading(detail.row().title(), 18f), "growx, wrap 2");
        String submitted = attempt.submittedAt() == null ? ""
                : SUBMITTED.format(attempt.submittedAt().atZone(ZoneId.systemDefault()));
        body.add(Tasks.muted("Submitted " + submitted
                        + " · Grade " + grade.grade() + " (" + grade.description()
                        + ", GP " + String.format("%.1f", grade.gradePoint()) + ")"),
                "growx, wrap 10");

        ResultsPanel results = new ResultsPanel(
                ordered, detail.row().id(), attempt.responses(),
                attempt.score() == null ? 0 : attempt.score(), correctCount,
                false, false, null, null, "Retake Quiz",
                () -> AttemptFlow.open(frame, ctx, detail.row().id(), null),
                () -> frame.showView(MainFrame.View.DASHBOARD),
                () -> frame.openQuizDetail(detail.row().id()));
        body.add(results, "growx");
        body.revalidate();
        body.repaint();
    }
}
