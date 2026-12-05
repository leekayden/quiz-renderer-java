package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.quiz.Question;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Attempt state: progress, scoring, grading locks and guest submission. */
class AttemptSessionTest {

    private static final String QUIZ_JSON = """
            {
              "title": "Fixture quiz",
              "feedbackMode": "immediate",
              "questions": [
                {
                  "id": "q1",
                  "type": "single",
                  "points": 1,
                  "text": "What is 2 + 2?",
                  "options": [
                    { "id": "a", "label": "3" },
                    { "id": "b", "label": "4" }
                  ],
                  "answer": "b"
                },
                {
                  "id": "q2",
                  "type": "single",
                  "points": 1,
                  "text": "What is 3 + 3?",
                  "options": [
                    { "id": "a", "label": "6" },
                    { "id": "b", "label": "7" }
                  ],
                  "answer": "a"
                }
              ]
            }
            """;

    private static AttemptSession session(Map<String, Object> responses) {
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-1", "Fixture quiz", null,
                null, null, 2, "IMMEDIATE", true, null, null, null, null);
        QuizDao.QuizDetail detail = new QuizDao.QuizDetail(row, QUIZ_JSON, List.of());
        AttemptDao.AttemptRow attempt = new AttemptDao.AttemptRow("attempt-1", null,
                "quiz-1", "IN_PROGRESS", null, responses, Instant.now(), null);
        // Guest sessions never touch the database, so no context is needed.
        return AttemptSession.of(null, detail, attempt, true);
    }

    @Test
    void quizWithoutCoverNotesStartsWithAnEmptyList() {
        // The window asks coverNotes().isEmpty() before it builds the cover.
        // A quiz that simply has no cover notes used to throw there.
        AttemptSession session = session(Map.of());

        assertThat(session.quiz().coverNotes()).isNotNull().isEmpty();
    }

    @Test
    void tracksProgressAndScore() {
        AttemptSession session = session(Map.of("q1", "b"));

        assertThat(session.questionCount()).isEqualTo(2);
        assertThat(session.answeredCount()).isEqualTo(1);
        assertThat(session.unansweredCount()).isEqualTo(1);
        assertThat(session.progressPercent()).isEqualTo(50);
        assertThat(session.allAnswered()).isFalse();
        assertThat(session.immediateFeedback()).isTrue();
        assertThat(session.timeLimitSeconds()).isNull();

        assertThat(session.score().score()).isEqualTo(50.0);
        assertThat(session.score().correctCount()).isEqualTo(1);

        Question second = session.question(1);
        session.answer(second, "a");
        assertThat(session.allAnswered()).isTrue();
        assertThat(session.progressPercent()).isEqualTo(100);
        assertThat(session.score().score()).isEqualTo(100.0);
    }

    @Test
    void gradedQuestionsLockTheirAnswer() {
        AttemptSession session = session(Map.of("q1", "b"));
        Question first = session.question(0);

        assertThat(session.status(first)).isEqualTo(I18n.tr("question.status.answered"));
        session.markGraded(first);
        assertThat(session.isGraded(first)).isTrue();
        assertThat(session.status(first)).isEqualTo(I18n.tr("question.status.checkedCorrect"));

        session.answer(first, "a");
        session.clear(first);
        assertThat(session.response(first.id())).isEqualTo("b");
    }

    @Test
    void checkAllGradesEveryAnsweredQuestion() {
        AttemptSession session = session(Map.of("q1", "b"));
        session.checkAllAnswered();

        assertThat(session.isGraded(session.question(0))).isTrue();
        assertThat(session.isGraded(session.question(1))).isFalse();
    }

    private static final String TIMED_QUIZ_JSON = """
            {
              "title": "Timed quiz",
              "feedbackMode": "immediate",
              "timeLimit": 300,
              "questions": [
                {
                  "id": "q1",
                  "type": "single",
                  "points": 1,
                  "text": "What is 2 + 2?",
                  "options": [
                    { "id": "a", "label": "3" },
                    { "id": "b", "label": "4" }
                  ],
                  "answer": "b"
                },
                {
                  "id": "q2",
                  "type": "single",
                  "points": 1,
                  "text": "What is 3 + 3?",
                  "options": [
                    { "id": "a", "label": "6" },
                    { "id": "b", "label": "7" }
                  ],
                  "answer": "a"
                }
              ]
            }
            """;

    private static AttemptSession timedSession(String attemptId, Map<String, Object> responses) {
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-1", "Timed quiz", null,
                null, null, 2, "IMMEDIATE", true, null, null, null, null);
        QuizDao.QuizDetail detail = new QuizDao.QuizDetail(row, TIMED_QUIZ_JSON, List.of());
        AttemptDao.AttemptRow attempt = new AttemptDao.AttemptRow(attemptId, "u1",
                "quiz-1", "IN_PROGRESS", null, responses, Instant.now(), null);
        return AttemptSession.of(null, detail, attempt, false);
    }

    @Test
    void draftSnapshotPersistsGradedQuestionsAndRemainingTimeAcrossResume() {
        AttemptSession original = timedSession("att-1", Map.of());
        Question q1 = original.question(0);
        Question q2 = original.question(1);

        assertThat(original.remainingSeconds()).isEqualTo(300);
        assertThat(original.resumed()).isFalse();
        assertThat(original.hasUncheckedAnswers()).isFalse();

        original.answer(q1, "b");
        assertThat(original.hasUncheckedAnswers()).isTrue();
        original.markGraded(q1);
        assertThat(original.hasUncheckedAnswers()).isFalse();
        original.setRemainingSeconds(187);

        Map<String, Object> snapshot = original.draftSnapshot();
        assertThat(snapshot).containsEntry("q1", "b");
        assertThat(snapshot).containsEntry(AttemptSession.META_REMAINING_SECONDS, 187);
        assertThat(original.answerResponses()).containsOnlyKeys("q1");

        // Re-open the same attempt from its persisted draft responses.
        AttemptSession resumed = timedSession("att-1", snapshot);
        assertThat(resumed.resumed()).isTrue();
        assertThat(resumed.remainingSeconds()).isEqualTo(187);
        assertThat(resumed.response("q1")).isEqualTo("b");
        assertThat(resumed.isGraded(resumed.question(0))).isTrue();
        assertThat(resumed.isGraded(q2)).isFalse();

        // Already-checked question cannot be changed or cleared after resume.
        resumed.answer(resumed.question(0), "a");
        resumed.clear(resumed.question(0));
        assertThat(resumed.response("q1")).isEqualTo("b");
    }

    @Test
    void resumingWithElapsedTimerPreservesRemainingSecondsEvenWithoutAnswers() {
        AttemptSession resumed = timedSession("att-2",
                Map.of(AttemptSession.META_REMAINING_SECONDS, 215));

        assertThat(resumed.resumed()).isTrue();
        assertThat(resumed.answeredCount()).isZero();
        assertThat(resumed.remainingSeconds()).isEqualTo(215);
    }

    @Test
    void retakeClearsAnswersGradedChecksAndResetsRemainingTime() {
        AttemptSession initial = timedSession("att-1",
                Map.of("q1", "b", AttemptSession.META_GRADED, List.of("q1"),
                        AttemptSession.META_REMAINING_SECONDS, 120));
        AttemptSession retaken = initial.retake("att-2");

        assertThat(retaken.resumed()).isFalse();
        assertThat(retaken.answeredCount()).isZero();
        assertThat(retaken.isGraded(retaken.question(0))).isFalse();
        assertThat(retaken.remainingSeconds()).isEqualTo(300);
    }

    @Test
    void guestSubmitScoresLocally() throws Exception {
        AttemptSession session = session(Map.of("q1", "b", "q2", "a"));

        AttemptSession.Outcome outcome = session.submit();

        assertThat(outcome.score()).isEqualTo(100.0);
        assertThat(outcome.correctCount()).isEqualTo(2);
        assertThat(outcome.offline()).isFalse();
        assertThat(outcome.delivery()).isNull();
        assertThat(session.submitted()).isTrue();
    }
}
