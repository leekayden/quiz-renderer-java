package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.core.quiz.QuizValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GradesAndValidatorTest {

    @Test
    void gradeBoundariesMatchWebScale() {
        assertThat(Grades.forScore(100).grade()).isEqualTo("Distinction");
        assertThat(Grades.forScore(85).grade()).isEqualTo("Distinction");
        assertThat(Grades.forScore(84.9).grade()).isEqualTo("A");
        assertThat(Grades.forScore(80).grade()).isEqualTo("A");
        assertThat(Grades.forScore(75).grade()).isEqualTo("B+");
        assertThat(Grades.forScore(70).grade()).isEqualTo("B");
        assertThat(Grades.forScore(65).grade()).isEqualTo("C+");
        assertThat(Grades.forScore(60).grade()).isEqualTo("C");
        assertThat(Grades.forScore(55).grade()).isEqualTo("D+");
        assertThat(Grades.forScore(50).grade()).isEqualTo("D");
        assertThat(Grades.forScore(49.9).grade()).isEqualTo("F");
        assertThat(Grades.forScore(0).grade()).isEqualTo("F");
        assertThat(Grades.forScore(-5).grade()).isEqualTo("F");
        assertThat(Grades.forScore(150).grade()).isEqualTo("Distinction");
    }

    @Test
    void rangeLabels() {
        assertThat(Grades.forScore(85).rangeLabel()).isEqualTo("85–100");
        assertThat(Grades.forScore(0).rangeLabel()).isEqualTo("0–49");
        assertThat(Grades.forScore(72).rangeLabel()).isEqualTo("70–74");
    }

    @Test
    void validatorAcceptsCompleteQuiz() {
        String json = """
                {"title":"Good","feedbackMode":"deferred","timeLimit":600,"shuffleQuestions":true,
                 "coverNotes":["note one"],"questions":[
                  {"id":"q1","type":"single","text":"pick","hint":"h","points":2,"explanation":"e",
                   "options":[{"id":"a","label":"A"},{"id":"b","label":"B"}],"answer":"a"},
                  {"id":"q2","type":"true-false","text":"tf","answer":true}
                ]}
                """;
        assertThat(QuizValidator.parseAndValidate(json).ok()).isTrue();
    }

    @Test
    void validatorFlagsEachBrokenRule() {
        String json = """
                {"title":"","feedbackMode":"sometimes","timeLimit":-1,"questions":[
                  {"id":"","type":"bogus","text":"x"},
                  {"id":"q2","type":"single","text":"","options":[{"id":"a","label":""}],"answer":null},
                  {"id":"q3","type":"fill-blank","text":"a {{blank}} b","answers":[]}
                ]}
                """;
        var result = QuizValidator.parseAndValidate(json);
        assertThat(result.ok()).isFalse();
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("title"));
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("feedbackMode"));
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("timeLimit"));
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("questions.0.type"));
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("questions.1.options"));
        assertThat(result.errors()).anySatisfy(e -> assertThat(e).contains("questions.2.answers"));
    }

    @Test
    void invalidJsonSyntaxFailsCleanly() {
        var result = QuizValidator.parseAndValidate("{nope");
        assertThat(result.ok()).isFalse();
        assertThat(result.errors()).containsExactly("Invalid JSON string");
    }
}
