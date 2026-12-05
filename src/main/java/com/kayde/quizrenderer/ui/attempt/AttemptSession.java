package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.api.ApiException;
import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.offline.UplinkService;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;
import com.kayde.quizrenderer.core.quiz.Shuffle;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.views.ResultsPanel;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * State of one quiz attempt: the questions in the order this attempt shows
 * them, the draft answers, which answers were checked, and submission.
 *
 * <p>No Swing code lives here. The window renders this state and calls the
 * mutators; that keeps the "what is the user's progress" logic testable and
 * out of a 900-line frame class.
 */
final class AttemptSession {

    static final String META_GRADED = "__graded";
    static final String META_REMAINING_SECONDS = "__remainingSeconds";

    /** Result of a submit, ready for the results screen. */
    record Outcome(double score, int correctCount, boolean offline,
                   ResultsPanel.Delivery delivery) {
    }

    private final AppContext ctx;
    private final QuizDao.QuizDetail detail;
    private final AttemptDao attempts = new AttemptDao();
    private final boolean guest;
    private final String attemptId;
    private final QuizJson quiz;
    private final Map<String, Object> responses = new LinkedHashMap<>();
    private final Set<String> graded = new HashSet<>();
    private final boolean resumed;
    private Integer remainingSeconds;
    private boolean submitted;

    private AttemptSession(AppContext ctx, QuizDao.QuizDetail detail, boolean guest,
                           String attemptId, QuizJson quiz, Map<String, Object> answers,
                           Set<String> gradedIds, Integer remainingSeconds, boolean resumed) {
        this.ctx = ctx;
        this.detail = detail;
        this.guest = guest;
        this.attemptId = attemptId;
        this.quiz = quiz;
        this.remainingSeconds = remainingSeconds;
        this.resumed = resumed;
        if (answers != null) {
            responses.putAll(answers);
        }
        if (gradedIds != null) {
            graded.addAll(gradedIds);
        }
    }

    /**
     * Builds the session for a freshly created or resumed attempt, applying
     * the per-attempt shuffle the web app also uses.
     */
    static AttemptSession of(AppContext ctx, QuizDao.QuizDetail detail,
                             AttemptDao.AttemptRow attempt, boolean guest) {
        QuizJson raw = detail.quizJson();
        String seed = guest ? "guest-" + detail.row().id() : attempt.id();
        List<Question> questions = raw.shuffleQuestionsOrDefault()
                ? Shuffle.shuffleQuestions(raw.questions(), seed)
                : raw.questions();
        String mode = detail.row().feedbackMode() == null
                ? raw.feedbackModeOrDefault()
                : detail.row().feedbackMode().toLowerCase();
        QuizJson ordered = new QuizJson(raw.id(), detail.row().title(),
                detail.row().description(), raw.coverNotes(), mode, raw.timeLimit(),
                raw.shuffleQuestions(), raw.shuffleOptions(), questions);

        Map<String, Object> rawResponses = attempt.responses();
        Map<String, Object> cleanResponses = new LinkedHashMap<>();
        Set<String> validQuestionIds = ordered.questions().stream()
                .map(Question::id)
                .collect(Collectors.toSet());
        Set<String> restoredGraded = new HashSet<>();
        Integer savedRemaining = null;

        if (rawResponses != null) {
            for (Map.Entry<String, Object> entry : rawResponses.entrySet()) {
                String key = entry.getKey();
                if (META_GRADED.equals(key)) {
                    if (entry.getValue() instanceof Collection<?> items) {
                        for (Object item : items) {
                            if (item != null) {
                                String qid = String.valueOf(item);
                                if (validQuestionIds.contains(qid)) {
                                    restoredGraded.add(qid);
                                }
                            }
                        }
                    }
                } else if (META_REMAINING_SECONDS.equals(key)) {
                    if (entry.getValue() instanceof Number n) {
                        savedRemaining = Math.max(0, n.intValue());
                    }
                } else {
                    cleanResponses.put(key, entry.getValue());
                }
            }
        }

        Integer limitSeconds = ordered.timeLimit() != null && ordered.timeLimit() > 0
                ? ordered.timeLimit().intValue() : null;
        Integer effectiveRemaining = limitSeconds == null ? null
                : (savedRemaining != null ? Math.min(limitSeconds, savedRemaining) : limitSeconds);
        boolean timerAdvanced = limitSeconds != null && savedRemaining != null
                && effectiveRemaining < limitSeconds;
        boolean resumed = !cleanResponses.isEmpty() || !restoredGraded.isEmpty() || timerAdvanced;

        return new AttemptSession(ctx, detail, guest, attempt.id(), ordered,
                cleanResponses, restoredGraded, effectiveRemaining, resumed);
    }

    /** Second entry point used by a retake: new attempt id, same quiz detail. */
    AttemptSession retake(String newAttemptId) {
        QuizJson raw = detail.quizJson();
        List<Question> questions = raw.shuffleQuestionsOrDefault()
                ? Shuffle.shuffleQuestions(raw.questions(), newAttemptId)
                : raw.questions();
        QuizJson reordered = new QuizJson(raw.id(), quiz.title(), quiz.description(),
                raw.coverNotes(), quiz.feedbackMode(), raw.timeLimit(),
                raw.shuffleQuestions(), raw.shuffleOptions(), questions);
        Integer limitSeconds = reordered.timeLimit() != null && reordered.timeLimit() > 0
                ? reordered.timeLimit().intValue() : null;
        return new AttemptSession(ctx, detail, guest, newAttemptId, reordered,
                Map.of(), Set.of(), limitSeconds, false);
    }

    // ── data ────────────────────────────────────────────────────────────────

    QuizDao.QuizDetail detail() {
        return detail;
    }

    QuizJson quiz() {
        return quiz;
    }

    List<Question> questions() {
        return quiz.questions();
    }

    int questionCount() {
        return quiz.questions().size();
    }

    Question question(int index) {
        return quiz.questions().get(index);
    }

    String attemptId() {
        return attemptId;
    }

    boolean guest() {
        return guest;
    }

    boolean resumed() {
        return resumed;
    }

    boolean submitted() {
        return submitted;
    }

    void markSubmitted() {
        submitted = true;
    }

    Map<String, Object> responses() {
        return responses;
    }

    Object response(String questionId) {
        return responses.get(questionId);
    }

    boolean hasResponse(Question question) {
        return Answers.hasResponse(question, responses.get(question.id()));
    }

    boolean isGraded(Question question) {
        return graded.contains(question.id());
    }

    void answer(Question question, Object value) {
        if (isGraded(question)) {
            return;
        }
        responses.put(question.id(), value);
    }

    void clear(Question question) {
        if (!isGraded(question)) {
            responses.remove(question.id());
        }
    }

    void markGraded(Question question) {
        graded.add(question.id());
    }

    void checkAllAnswered() {
        for (Question question : quiz.questions()) {
            if (hasResponse(question)) {
                graded.add(question.id());
            }
        }
    }

    // ── progress ────────────────────────────────────────────────────────────

    int answeredCount() {
        return (int) quiz.questions().stream().filter(this::hasResponse).count();
    }

    int unansweredCount() {
        return questionCount() - answeredCount();
    }

    int progressPercent() {
        return questionCount() == 0 ? 0 : answeredCount() * 100 / questionCount();
    }

    boolean allAnswered() {
        return unansweredCount() == 0;
    }

    /** One-line state shown next to a question in the navigator. */
    String status(Question question) {
        if (isGraded(question)) {
            return Answers.isCorrect(question, responses.get(question.id()))
                    ? I18n.tr("question.status.checkedCorrect")
                    : I18n.tr("question.status.checkedIncorrect");
        }
        return hasResponse(question)
                ? I18n.tr("question.status.answered") : I18n.tr("question.status.needsAnswer");
    }

    Scoring.Score score() {
        return Scoring.scoreAttempt(quiz, responses);
    }

    Integer timeLimitSeconds() {
        return quiz.timeLimit() != null && quiz.timeLimit() > 0
                ? quiz.timeLimit().intValue() : null;
    }

    Integer remainingSeconds() {
        return remainingSeconds;
    }

    void setRemainingSeconds(Integer seconds) {
        if (timeLimitSeconds() == null || seconds == null) {
            return;
        }
        this.remainingSeconds = Math.max(0, Math.min(timeLimitSeconds(), seconds));
    }

    boolean hasUncheckedAnswers() {
        if (!immediateFeedback()) {
            return false;
        }
        for (Question q : quiz.questions()) {
            if (hasResponse(q) && !isGraded(q)) {
                return true;
            }
        }
        return false;
    }

    /** Snapshot persisted for IN_PROGRESS drafts (answers + checked questions + timer). */
    Map<String, Object> draftSnapshot() {
        Map<String, Object> snapshot = new LinkedHashMap<>(responses);
        if (!graded.isEmpty()) {
            snapshot.put(META_GRADED, graded.stream().sorted().toList());
        }
        if (remainingSeconds != null && timeLimitSeconds() != null) {
            snapshot.put(META_REMAINING_SECONDS, remainingSeconds);
        }
        return snapshot;
    }

    /** Pure question responses without draft metadata keys. */
    Map<String, Object> answerResponses() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(responses));
    }

    boolean immediateFeedback() {
        return QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault());
    }

    // ── persistence ─────────────────────────────────────────────────────────

    /** Saves a draft; called from a background thread by {@link DraftSaver}. */
    void saveDraft(Map<String, Object> snapshot) {
        if (guest || submitted) {
            return;
        }
        attempts.saveDraft(attemptId, snapshot);
    }

    /**
     * Submits the attempt. Runs on a worker thread; falls back to the offline
     * queue when the database is unreachable, exactly like the web client.
     */
    Outcome submit() throws Exception {
        Scoring.Score local = score();
        if (guest) {
            submitted = true;
            return new Outcome(local.score(), local.correctCount(), false, null);
        }

        try {
            Map<String, Object> finalAnswers = answerResponses();
            AttemptDao.SubmitResult result = attempts.submit(
                    ctx.user().id(), attemptId, quiz, finalAnswers);
            submitted = true;
            return new Outcome(result.score(), result.correctCount(), false, delivery(result.delivery()));
        } catch (ApiException serverError) {
            // Only a server that cannot be reached sends the attempt to the
            // offline queue. A refusal (locked quiz, expired attempt) has to
            // be shown, not stored to fail again on every later sync.
            if (serverError.status() != 0) {
                throw serverError;
            }
            try {
                new UplinkService().saveOfflineAttempt(ctx.user().id(), detail.row().id(),
                        answerResponses(), quiz, Instant.now());
                submitted = true;
                return new Outcome(local.score(), local.correctCount(), true, null);
            } catch (Exception offlineError) {
                throw serverError;
            }
        }
    }

    /** What the server reports about sending the result to the outside app. */
    private ResultsPanel.Delivery delivery(AttemptDao.Delivery delivery) {
        return delivery == null ? null
                : new ResultsPanel.Delivery(delivery.status(), delivery.app());
    }
}
