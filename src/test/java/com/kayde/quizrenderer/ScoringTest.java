package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ScoringTest {

    private static QuizJson parse(String json) throws Exception {
        return QuizJson.fromNode(com.kayde.quizrenderer.core.util.Json.mapper().readTree(json));
    }

    @Test
    void scoresEveryQuestionType() throws Exception {
        QuizJson quiz = parse("""
                {"title":"All types","questions":[
                  {"id":"q1","type":"single","text":"pick","options":[{"id":"a","label":"A"},{"id":"b","label":"B"}],"answer":"a"},
                  {"id":"q2","type":"multiple","text":"pick two","options":[{"id":"a","label":"A"},{"id":"b","label":"B"},{"id":"c","label":"C"}],"answers":["a","b"]},
                  {"id":"q3","type":"true-false","text":"tf","answer":true},
                  {"id":"q4","type":"short-answer","text":"say","answer":"  Paris "},
                  {"id":"q5","type":"ordering","text":"order","items":[{"id":"1","label":"1"},{"id":"2","label":"2"}],"answer":["1","2"]},
                  {"id":"q6","type":"fill-blank","text":"x {{blank}}","answers":["Foo"]},
                  {"id":"q7","type":"matching","text":"match","prompts":[{"id":"p1","label":"P1"},{"id":"p2","label":"P2"}],"responses":[{"id":"r1","label":"R1"},{"id":"r2","label":"R2"}],"answer":{"p1":"r1","p2":"r2"}}
                ]}
                """);

        Map<String, Object> allCorrect = new HashMap<>();
        allCorrect.put("q1", "a");
        allCorrect.put("q2", List.of("b", "a"));          // order-insensitive set
        allCorrect.put("q3", Boolean.TRUE);
        allCorrect.put("q4", "paris");                      // trimmed, case-insensitive
        allCorrect.put("q5", List.of("1", "2"));
        allCorrect.put("q6", List.of(" foo "));
        allCorrect.put("q7", Map.of("p1", "r1", "p2", "r2"));

        Scoring.Score score = Scoring.scoreAttempt(quiz, allCorrect);
        assertThat(score.score()).isCloseTo(100.0, within(1e-9));
        assertThat(score.correctCount()).isEqualTo(7);

        Map<String, Object> partial = new HashMap<>();
        partial.put("q1", "b");                              // wrong
        partial.put("q2", List.of("a"));                     // incomplete set → wrong
        partial.put("q3", Boolean.FALSE);                    // wrong
        partial.put("q4", "london");                         // wrong
        partial.put("q5", List.of("2", "1"));                // wrong order
        partial.put("q6", List.of("foo", "extra"));          // length mismatch → wrong
        partial.put("q7", Map.of("p1", "r1"));               // incomplete map → wrong

        assertThat(Scoring.scoreAttempt(quiz, partial).score()).isCloseTo(0.0, within(1e-9));

        Map<String, Object> middle = new HashMap<>();
        middle.put("q1", "a");
        middle.put("q3", Boolean.TRUE);
        middle.put("q7", Map.of("p1", "r1", "p2", "r2"));
        assertThat(Scoring.scoreAttempt(quiz, middle).score()).isCloseTo(3.0 / 7.0 * 100, within(1e-9));
    }

    @Test
    void pointsWeightTheScore() throws Exception {
        QuizJson quiz = parse("""
                {"title":"Weighted","questions":[
                  {"id":"q1","type":"true-false","text":"tf","answer":true,"points":3},
                  {"id":"q2","type":"true-false","text":"tf2","answer":false}
                ]}
                """);
        Map<String, Object> resp = Map.of("q1", Boolean.TRUE); // 3 of 4 points
        assertThat(Scoring.scoreAttempt(quiz, resp).score()).isCloseTo(75.0, within(1e-9));
    }

    @Test
    void fillBlankCaseSensitivityFlag() throws Exception {
        QuizJson quiz = parse("""
                {"title":"CI","questions":[
                  {"id":"q1","type":"fill-blank","text":"{{blank}}","answers":["Foo"],"caseInsensitive":false}
                ]}
                """);
        assertThat(Scoring.scoreAttempt(quiz, Map.of("q1", List.of("foo"))).score())
                .isCloseTo(0.0, within(1e-9));
        assertThat(Scoring.scoreAttempt(quiz, Map.of("q1", List.of("Foo"))).score())
                .isCloseTo(100.0, within(1e-9));
    }

    @Test
    void hasResponseFollowsWebRules() throws Exception {
        var q = parse("""
                {"title":"x","questions":[
                  {"id":"q1","type":"single","text":"t","options":[{"id":"a","label":"A"},{"id":"b","label":"B"}],"answer":"a"}
                ]}
                """).questions().get(0);
        assertThat(Answers.hasResponse(q, null)).isFalse();
        assertThat(Answers.hasResponse(q, "")).isFalse();
        assertThat(Answers.hasResponse(q, "a")).isTrue();
    }
}
