package com.kayde.quizrenderer.core.quiz;

import com.kayde.quizrenderer.core.i18n.I18n;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Correctness and "has a draft answer" checks shared by scoring, live
 * feedback and the review screens — one implementation of the exact rules in
 * the web app's lib/quiz-parser.ts + lib/quiz-feedback.ts.
 *
 * <p>A response value is one of: String (single/short-answer), Boolean
 * (true-false), List&lt;String&gt; (multiple/ordering/fill-blank),
 * Map&lt;String,String&gt; (matching) — mirroring the JSON shapes.
 */
public final class Answers {

    private Answers() {}

    public static boolean hasResponse(Question q, Object response) {
        if (response == null) return false;
        return switch (q.type()) {
            case Question.TYPE_SINGLE, Question.TYPE_TRUE_FALSE ->
                    response instanceof String s ? !s.isEmpty()
                            : response instanceof Boolean; // "" counts as unanswered (web: !== null && !== "")
            case Question.TYPE_SHORT_ANSWER ->
                    response instanceof String s && !s.trim().isEmpty();
            case Question.TYPE_MULTIPLE, Question.TYPE_ORDERING ->
                    response instanceof List<?> list && !list.isEmpty();
            case Question.TYPE_FILL_BLANK ->
                    response instanceof List<?> list && !list.isEmpty()
                            && list.stream().anyMatch(v -> v instanceof String s && !s.trim().isEmpty());
            case Question.TYPE_MATCHING ->
                    response instanceof Map<?, ?> map && !map.isEmpty();
            default -> false;
        };
    }

    public static boolean isCorrect(Question q, Object response) {
        if (response == null) return false;
        return switch (q.type()) {
            case Question.TYPE_SINGLE ->
                    q.answerText() != null && q.answerText().equals(response);
            case Question.TYPE_MULTIPLE -> {
                if (!(response instanceof List<?> resp)) yield false;
                Set<String> correct = Set.copyOf(q.answers() == null ? List.of() : q.answers());
                Set<String> given = Set.copyOf(resp.stream().map(String::valueOf).toList());
                yield correct.size() == given.size() && correct.containsAll(given);
            }
            case Question.TYPE_TRUE_FALSE ->
                    q.answerBool() != null && q.answerBool().equals(response);
            case Question.TYPE_SHORT_ANSWER -> {
                if (q.answerText() == null) yield false; // manually graded
                yield response instanceof String s
                        && s.trim().equalsIgnoreCase(q.answerText().trim());
            }
            case Question.TYPE_ORDERING -> {
                if (!(response instanceof List<?> resp)) yield false;
                List<String> answer = q.answerOrder() == null ? List.of() : q.answerOrder();
                if (resp.size() != answer.size()) yield false;
                boolean all = true;
                for (int i = 0; i < answer.size(); i++) {
                    if (!answer.get(i).equals(resp.get(i))) {
                        all = false;
                        break;
                    }
                }
                yield all;
            }
            case Question.TYPE_FILL_BLANK -> {
                if (!(response instanceof List<?> resp)) yield false;
                List<String> answers = q.answers() == null ? List.of() : q.answers();
                if (resp.size() != answers.size()) yield false;
                boolean ci = q.caseInsensitiveOrDefault();
                boolean all = true;
                for (int i = 0; i < answers.size(); i++) {
                    String val = String.valueOf(resp.get(i));
                    String expected = answers.get(i);
                    boolean match = ci
                            ? val.trim().equalsIgnoreCase(expected.trim())
                            : val.trim().equals(expected.trim());
                    if (!match) {
                        all = false;
                        break;
                    }
                }
                yield all;
            }
            case Question.TYPE_MATCHING -> {
                if (!(response instanceof Map<?, ?> resp)) yield false;
                Map<String, String> answer = q.answerMap() == null ? Map.of() : q.answerMap();
                for (var e : answer.entrySet()) {
                    if (!resp.containsKey(e.getKey()) || !e.getValue().equals(String.valueOf(resp.get(e.getKey())))) {
                        yield false;
                    }
                }
                yield true;
            }
            default -> false;
        };
    }

    /** Human label for a stored response, used by the review screen. */
    public static String answerLabel(Question q, Object response) {
        if (response == null) return "—";
        return switch (q.type()) {
            case Question.TYPE_SINGLE -> labelOf(q.options(), String.valueOf(response));
            case Question.TYPE_MULTIPLE -> ((List<?>) response).stream()
                    .map(id -> labelOf(q.options(), String.valueOf(id)))
                    .reduce((a, b) -> a + ", " + b).orElse("—");
            case Question.TYPE_TRUE_FALSE ->
                    response instanceof Boolean b ? (b ? I18n.tr("answer.true") : I18n.tr("answer.false")) : "—";
            case Question.TYPE_SHORT_ANSWER -> String.valueOf(response);
            case Question.TYPE_ORDERING -> ((List<?>) response).stream()
                    .map(id -> labelOf(q.items(), String.valueOf(id)))
                    .reduce((a, b) -> a + " > " + b).orElse("—");
            case Question.TYPE_FILL_BLANK -> String.join(", ",
                    ((List<?>) response).stream().map(String::valueOf).toList());
            case Question.TYPE_MATCHING -> ((Map<?, ?>) response).entrySet().stream()
                    .map(e -> labelOf(q.prompts(), String.valueOf(e.getKey())) + " = "
                            + labelOf(q.responses(), String.valueOf(e.getValue())))
                    .reduce((a, b) -> a + "; " + b).orElse("—");
            default -> "—";
        };
    }

    private static String labelOf(List<QOption> opts, String id) {
        if (opts == null) return id;
        for (QOption o : opts) {
            if (o.id() != null && o.id().equals(id)) return o.label();
        }
        return id;
    }
}
