package com.kayde.quizrenderer.core.quiz;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One question in the quiz JSON payload. The web schema is a Zod
 * discriminated union on "type" that reuses the JSON keys "answer"/"answers"
 * with different shapes per type, so this is a deliberately "wide" record:
 * every possible field exists, exactly one shape per type is populated, and
 * parsing/serialisation goes through explicit node mapping.
 */
public record Question(
        String id,
        String type,
        String text,
        String hint,
        Double points,
        String explanation,
        List<QOption> options,          // single, multiple
        String answerText,              // single.answer, short-answer.answer
        Boolean answerBool,             // true-false.answer
        List<String> answers,           // multiple.answers, fill-blank.answers
        List<QOption> items,            // ordering.items
        List<String> answerOrder,       // ordering.answer
        Boolean caseInsensitive,        // fill-blank
        List<QOption> prompts,          // matching.prompts
        List<QOption> responses,        // matching.responses
        Map<String, String> answerMap   // matching.answer
) {

    public static final String TYPE_SINGLE = "single";
    public static final String TYPE_MULTIPLE = "multiple";
    public static final String TYPE_TRUE_FALSE = "true-false";
    public static final String TYPE_SHORT_ANSWER = "short-answer";
    public static final String TYPE_ORDERING = "ordering";
    public static final String TYPE_FILL_BLANK = "fill-blank";
    public static final String TYPE_MATCHING = "matching";

    public double pointsOrDefault() {
        return points == null ? 1.0 : points;
    }

    public boolean caseInsensitiveOrDefault() {
        return caseInsensitive == null || caseInsensitive;
    }

    /** "true-false" → "true false", matching the web's badge labels. */
    public String displayType() {
        return type == null ? "?" : type.replace("-", " ");
    }

    public static Question fromNode(JsonNode n) {
        List<QOption> options = optList(n.get("options"));
        List<QOption> items = optList(n.get("items"));
        List<QOption> prompts = optList(n.get("prompts"));
        List<QOption> responses = optList(n.get("responses"));
        List<String> answers = strList(n.get("answers"));
        List<String> answerOrder = strList(n.get("answer"));
        Map<String, String> answerMap = strMap(n.get("answer"));
        String type = text(n, "type");
        String answerText = n.path("answer").isTextual() ? n.get("answer").asText() : null;
        Boolean answerBool = n.path("answer").isBoolean() ? n.get("answer").asBoolean() : null;
        Double points = n.path("points").isNumber() ? n.get("points").asDouble() : null;

        return new Question(
                text(n, "id"), type, text(n, "text"), textOrNull(n, "hint"), points, textOrNull(n, "explanation"),
                options, answerText, answerBool, answers, items, answerOrder,
                n.path("caseInsensitive").isBoolean() ? n.get("caseInsensitive").asBoolean() : null,
                prompts, responses, answerMap);
    }

    public JsonNode toNode() {
        ObjectNode n = Jsons.newObject();
        n.put("id", id);
        if (type != null) n.put("type", type);
        if (text != null) n.put("text", text);
        if (hint != null) n.put("hint", hint);
        if (points != null) n.put("points", points);
        if (explanation != null) n.put("explanation", explanation);
        if (options != null) n.set("options", Jsons.toArray(options));
        if (answerText != null) n.put("answer", answerText);
        if (answerBool != null) n.put("answer", answerBool);
        if (answers != null) n.set("answers", Jsons.toStringArray(answers));
        if (items != null) n.set("items", Jsons.toArray(items));
        if (answerOrder != null) n.set("answer", Jsons.toStringArray(answerOrder));
        if (caseInsensitive != null) n.put("caseInsensitive", caseInsensitive);
        if (prompts != null) n.set("prompts", Jsons.toArray(prompts));
        if (responses != null) n.set("responses", Jsons.toArray(responses));
        if (answerMap != null) n.set("answer", Jsons.toMapNode(answerMap));
        return n;
    }

    // ── node helpers ────────────────────────────────────────────────────────

    private static String text(JsonNode n, String field) {
        return n.path(field).isTextual() ? n.get(field).asText() : null;
    }

    private static String textOrNull(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return (v == null || v.isNull()) ? null : (v.isTextual() ? v.asText() : null);
    }

    private static List<QOption> optList(JsonNode v) {
        if (v == null || !v.isArray()) return null;
        List<QOption> out = new ArrayList<>();
        for (JsonNode o : v) {
            out.add(new QOption(o.path("id").asText(null), o.path("label").asText(null)));
        }
        return out;
    }

    private static List<String> strList(JsonNode v) {
        if (v == null || !v.isArray()) return null;
        List<String> out = new ArrayList<>();
        for (JsonNode s : v) out.add(s.asText());
        return out;
    }

    private static Map<String, String> strMap(JsonNode v) {
        if (v == null || !v.isObject()) return null;
        Map<String, String> out = new LinkedHashMap<>();
        v.fields().forEachRemaining(e -> out.put(e.getKey(), e.getValue().asText()));
        return out;
    }

    /** Small factory namespace kept close to the record it serves. */
    static final class Jsons {
        static ObjectNode newObject() {
            return (ObjectNode) com.kayde.quizrenderer.core.util.Json.mapper().createObjectNode();
        }

        static ArrayNode toArray(List<QOption> opts) {
            ArrayNode arr = newObject().arrayNode();
            for (QOption o : opts) {
                ObjectNode on = newObject();
                on.put("id", o.id());
                on.put("label", o.label());
                arr.add(on);
            }
            return arr;
        }

        static ArrayNode toStringArray(List<String> values) {
            ArrayNode arr = newObject().arrayNode();
            values.forEach(arr::add);
            return arr;
        }

        static ObjectNode toMapNode(Map<String, String> map) {
            ObjectNode on = newObject();
            map.forEach(on::put);
            return on;
        }
    }
}
