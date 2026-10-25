package com.kayde.quizrenderer.core.quiz;

import java.util.Map;

/** Points-weighted, all-or-nothing-per-question scoring (lib/quiz-parser.ts). */
public final class Scoring {

    public record Score(double score, int correctCount, double totalPoints, double earnedPoints) {}

    private Scoring() {}

    public static Score scoreAttempt(QuizJson quiz, Map<String, Object> responses) {
        double totalPoints = 0;
        double earnedPoints = 0;
        int correctCount = 0;

        for (Question q : quiz.questions()) {
            double pts = q.pointsOrDefault();
            totalPoints += pts;
            if (Answers.isCorrect(q, responses.get(q.id()))) {
                earnedPoints += pts;
                correctCount++;
            }
        }

        double score = totalPoints > 0 ? (earnedPoints / totalPoints) * 100 : 0;
        return new Score(score, correctCount, totalPoints, earnedPoints);
    }
}
