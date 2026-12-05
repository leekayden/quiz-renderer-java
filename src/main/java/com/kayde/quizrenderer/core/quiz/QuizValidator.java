package com.kayde.quizrenderer.core.quiz;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.i18n.I18n;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Port of the web app's Zod quiz schema (lib/quiz-schema.ts). Error strings
 * follow the web format "path — message" so users see familiar diagnostics
 * when pasting JSON.
 */
public final class QuizValidator {

    public record Result(boolean ok, List<String> errors) {
        public static Result valid() {
            return new Result(true, List.of());
        }

        public static Result invalid(List<String> errors) {
            return new Result(false, errors);
        }
    }

    private static final Set<String> FEEDBACK_MODES = Set.of("immediate", "deferred", "none");
    private static final Set<String> QUESTION_TYPES = Set.of(
            Question.TYPE_SINGLE, Question.TYPE_MULTIPLE, Question.TYPE_TRUE_FALSE,
            Question.TYPE_SHORT_ANSWER, Question.TYPE_ORDERING, Question.TYPE_FILL_BLANK,
            Question.TYPE_MATCHING);

    private QuizValidator() {}

    /** Validates a raw JSON string: JSON syntax first, then schema rules. */
    public static Result parseAndValidate(String rawJson) {
        JsonNode root;
        try {
            root = com.kayde.quizrenderer.core.util.Json.mapper().readTree(rawJson);
        } catch (Exception e) {
            return Result.invalid(List.of(I18n.tr("validation.invalidJson")));
        }
        if (!root.isObject()) {
            return Result.invalid(List.of(I18n.tr("validation.rootObject", "")));
        }
        return validate(root);
    }

    public static Result validate(JsonNode n) {
        List<String> errors = new ArrayList<>();

        requireText(n, "title", "title", errors);

        JsonNode coverNotes = n.get("coverNotes");
        if (coverNotes != null && !coverNotes.isNull()) {
            if (!coverNotes.isArray()) {
                errors.add(I18n.tr("validation.coverNotesArray", kind(coverNotes)));
            }
        }

        JsonNode feedbackMode = n.get("feedbackMode");
        if (feedbackMode != null && !feedbackMode.isNull()
                && (!feedbackMode.isTextual() || !FEEDBACK_MODES.contains(feedbackMode.asText()))) {
            errors.add(I18n.tr("validation.feedbackMode"));
        }

        JsonNode timeLimit = n.get("timeLimit");
        if (timeLimit != null && !timeLimit.isNull()) {
            if (!timeLimit.isNumber() || timeLimit.asDouble() < 0) {
                errors.add(I18n.tr("validation.timeLimit"));
            }
        }

        for (String boolField : List.of("shuffleQuestions", "shuffleOptions")) {
            JsonNode v = n.get(boolField);
            if (v != null && !v.isNull() && !v.isBoolean()) {
                errors.add(I18n.tr("validation.expectedBooleanReceived", boolField, kind(v)));
            }
        }

        JsonNode questions = n.get("questions");
        if (questions == null || !questions.isArray()) {
            errors.add(I18n.tr("validation.required", "questions"));
        } else if (questions.isEmpty()) {
            errors.add(atLeast("questions", 1));
        } else {
            for (int i = 0; i < questions.size(); i++) {
                validateQuestion(questions.get(i), "questions." + i, errors);
            }
        }

        return errors.isEmpty() ? Result.valid() : Result.invalid(errors);
    }

    private static void validateQuestion(JsonNode q, String path, List<String> errors) {
        if (!q.isObject()) {
            errors.add(I18n.tr("validation.expectedObject", path));
            return;
        }

        requireText(q, "id", path + ".id", errors);
        JsonNode type = q.get("type");
        String typeStr = (type != null && type.isTextual()) ? type.asText() : null;
        if (typeStr == null || !QUESTION_TYPES.contains(typeStr)) {
            String allowed = "single | multiple | true-false | short-answer | ordering | fill-blank | matching";
            errors.add(I18n.tr("validation.questionType", path, allowed));
            return; // cannot validate type-specific parts further
        }

        // fill-blank overrides text to a plain (possibly empty) string; every
        // other type requires min(1).
        requireText(q, "text", path + ".text", errors, !Question.TYPE_FILL_BLANK.equals(typeStr));

        JsonNode points = q.get("points");
        if (points != null && !points.isNull() && (!points.isNumber() || points.asDouble() <= 0)) {
            errors.add(I18n.tr("validation.pointsPositive", path));
        }

        switch (typeStr) {
            case Question.TYPE_SINGLE -> {
                validateOptions(q.get("options"), path + ".options", errors);
                if (q.get("answer") == null || !q.get("answer").isTextual()) {
                    errors.add(I18n.tr("validation.expectedString", path + ".answer"));
                }
            }
            case Question.TYPE_MULTIPLE -> {
                validateOptions(q.get("options"), path + ".options", errors);
                JsonNode answers = q.get("answers");
                if (answers == null || !answers.isArray()) {
                    errors.add(I18n.tr("validation.expectedArray", path + ".answers"));
                } else if (answers.isEmpty()) {
                    errors.add(atLeast(path + ".answers", 1));
                }
            }
            case Question.TYPE_TRUE_FALSE -> {
                if (q.get("answer") == null || !q.get("answer").isBoolean()) {
                    errors.add(I18n.tr("validation.expectedBoolean", path + ".answer"));
                }
            }
            case Question.TYPE_SHORT_ANSWER -> {
                JsonNode answer = q.get("answer");
                if (answer != null && !answer.isNull() && !answer.isTextual()) {
                    errors.add(I18n.tr("validation.expectedString", path + ".answer"));
                }
            }
            case Question.TYPE_ORDERING -> {
                validateOptions(q.get("items"), path + ".items", errors);
                JsonNode answer = q.get("answer");
                if (answer == null || !answer.isArray()) {
                    errors.add(I18n.tr("validation.expectedArray", path + ".answer"));
                }
            }
            case Question.TYPE_FILL_BLANK -> {
                JsonNode answers = q.get("answers");
                if (answers == null || !answers.isArray()) {
                    errors.add(I18n.tr("validation.expectedArray", path + ".answers"));
                } else if (answers.isEmpty()) {
                    errors.add(atLeast(path + ".answers", 1));
                }
                JsonNode ci = q.get("caseInsensitive");
                if (ci != null && !ci.isNull() && !ci.isBoolean()) {
                    errors.add(I18n.tr("validation.expectedBoolean", path + ".caseInsensitive"));
                }
            }
            case Question.TYPE_MATCHING -> {
                validateOptions(q.get("prompts"), path + ".prompts", errors);
                validateOptions(q.get("responses"), path + ".responses", errors);
                JsonNode answer = q.get("answer");
                if (answer == null || !answer.isObject()) {
                    errors.add(I18n.tr("validation.expectedObject", path + ".answer"));
                }
            }
            default -> { /* unreachable; set membership checked above */ }
        }
    }

    private static void validateOptions(JsonNode v, String path, List<String> errors) {
        if (v == null || !v.isArray()) {
            errors.add(I18n.tr("validation.expectedArray", path));
            return;
        }
        if (v.size() < 2) {
            errors.add(atLeast(path, 2));
            return;
        }
        for (int i = 0; i < v.size(); i++) {
            JsonNode o = v.get(i);
            if (!o.isObject()) {
                errors.add(I18n.tr("validation.expectedObject", path + "." + i));
                continue;
            }
            requireText(o, "id", path + "." + i + ".id", errors);
            requireText(o, "label", path + "." + i + ".label", errors);
        }
    }

    private static void requireText(JsonNode n, String field, String path, List<String> errors) {
        requireText(n, field, path, errors, true);
    }

    private static void requireText(JsonNode n, String field, String path, List<String> errors, boolean minOne) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) {
            errors.add(I18n.tr("validation.required", path));
        } else if (!v.isTextual()) {
            errors.add(I18n.tr("validation.expectedStringReceived", path, kind(v)));
        } else if (minOne && v.asText().isEmpty()) {
            errors.add(minLength(path, 1));
        }
    }

    /** "path — Array must contain at least N element(s)". */
    private static String atLeast(String path, int count) {
        return I18n.tr(count == 1 ? "validation.atLeastOne" : "validation.atLeastMany", path, count);
    }

    private static String minLength(String path, int count) {
        return I18n.tr(count == 1 ? "validation.minLengthOne" : "validation.minLengthMany", path, count);
    }

    private static String kind(JsonNode v) {
        String key = v.isNumber() ? "number" : v.isBoolean() ? "boolean" : v.isArray() ? "array"
                : v.isObject() ? "object" : v.isNull() ? "null" : "unknown";
        return I18n.tr("validation.kind." + key);
    }
}
