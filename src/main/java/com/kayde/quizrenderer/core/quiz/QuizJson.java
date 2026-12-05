package com.kayde.quizrenderer.core.quiz;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kayde.quizrenderer.core.util.Json;

import java.util.ArrayList;
import java.util.List;

/**
 * The quiz JSON payload stored in Quiz.jsonContent (the web app's QuizJson).
 * Fields keep Zod's defaults nullable; accessors apply the same defaults so
 * both apps interpret absent fields identically.
 */
public record QuizJson(
        String id,
        String title,
        String description,
        List<String> coverNotes,
        String feedbackMode,
        Double timeLimit,
        Boolean shuffleQuestions,
        Boolean shuffleOptions,
        List<Question> questions
) {

    public static final String FEEDBACK_IMMEDIATE = "immediate";
    public static final String FEEDBACK_DEFERRED = "deferred";
    public static final String FEEDBACK_NONE = "none";

    public String feedbackModeOrDefault() {
        return (feedbackMode == null || feedbackMode.isBlank()) ? FEEDBACK_IMMEDIATE : feedbackMode;
    }

    public boolean shuffleQuestionsOrDefault() {
        return Boolean.TRUE.equals(shuffleQuestions);
    }

    /** Applied defaults, exactly like Zod parse on the web side. */
    public QuizJson withDefaults() {
        return new QuizJson(
                id, title, description, coverNotes == null ? List.of() : coverNotes,
                feedbackModeOrDefault(),
                (timeLimit != null && timeLimit == 0) ? null : timeLimit,
                shuffleQuestionsOrDefault(),
                Boolean.TRUE.equals(shuffleOptions),
                questions);
    }

    public static QuizJson fromNode(JsonNode n) {
        // Absent means empty, never null: the web app's schema defaults the
        // field to [], so a quiz without cover notes is an ordinary quiz.
        List<String> coverNotes = new ArrayList<>();
        if (n.get("coverNotes") != null && n.get("coverNotes").isArray()) {
            for (JsonNode c : n.get("coverNotes")) coverNotes.add(c.asText());
        }
        List<Question> questions = new ArrayList<>();
        if (n.get("questions") != null && n.get("questions").isArray()) {
            for (JsonNode q : n.get("questions")) questions.add(Question.fromNode(q));
        }
        return new QuizJson(
                n.path("id").isTextual() ? n.get("id").asText() : null,
                n.path("title").isTextual() ? n.get("title").asText() : null,
                n.path("description").isTextual() ? n.get("description").asText() : null,
                coverNotes,
                n.path("feedbackMode").isTextual() ? n.get("feedbackMode").asText() : null,
                n.path("timeLimit").isNumber() ? n.get("timeLimit").asDouble() : null,
                n.path("shuffleQuestions").isBoolean() ? n.get("shuffleQuestions").asBoolean() : null,
                n.path("shuffleOptions").isBoolean() ? n.get("shuffleOptions").asBoolean() : null,
                questions);
    }

    public JsonNode toNode() {
        ObjectNode n = Json.mapper().createObjectNode();
        if (id != null) n.put("id", id);
        if (title != null) n.put("title", title);
        if (description != null) n.put("description", description);
        if (coverNotes != null) {
            var arr = n.arrayNode();
            coverNotes.forEach(arr::add);
            n.set("coverNotes", arr);
        }
        if (feedbackMode != null) n.put("feedbackMode", feedbackMode);
        if (timeLimit != null) n.put("timeLimit", timeLimit);
        if (shuffleQuestions != null) n.put("shuffleQuestions", shuffleQuestions);
        if (shuffleOptions != null) n.put("shuffleOptions", shuffleOptions);
        if (questions != null) {
            var arr = n.arrayNode();
            questions.forEach(q -> arr.add(q.toNode()));
            n.set("questions", arr);
        }
        return n;
    }

    public String toJson() {
        return Json.write(toNode());
    }
}
