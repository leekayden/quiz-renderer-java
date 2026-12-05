package com.kayde.quizrenderer.core.quiz;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Absent fields in the stored quiz JSON must read as the web app's Zod defaults.
 * A quiz saved without cover notes crashed the attempt window, so these are the
 * fields the UI reads directly.
 */
class QuizJsonTest {

    private static final String MINIMAL = """
            {
              "title": "No extras",
              "questions": [
                {
                  "id": "q1",
                  "type": "single",
                  "points": 1,
                  "text": "Pick one",
                  "options": [
                    { "id": "a", "label": "A" },
                    { "id": "b", "label": "B" }
                  ],
                  "answer": "a"
                }
              ]
            }
            """;

    @Test
    void absentCoverNotesReadAsAnEmptyList() throws Exception {
        QuizJson quiz = QuizJson.fromNode(com.kayde.quizrenderer.core.util.Json.mapper()
                .readTree(MINIMAL));

        assertThat(quiz.coverNotes()).isNotNull().isEmpty();
        assertThat(quiz.withDefaults().coverNotes()).isNotNull().isEmpty();
    }

    @Test
    void absentSettingsFallBackToTheWebDefaults() throws Exception {
        QuizJson quiz = QuizJson.fromNode(com.kayde.quizrenderer.core.util.Json.mapper()
                .readTree(MINIMAL)).withDefaults();

        assertThat(quiz.feedbackMode()).isEqualTo(QuizJson.FEEDBACK_IMMEDIATE);
        assertThat(quiz.shuffleQuestions()).isFalse();
        assertThat(quiz.shuffleOptions()).isFalse();
        assertThat(quiz.timeLimit()).isNull();
        assertThat(quiz.questions()).hasSize(1);
    }
}
