package com.kayde.quizrenderer.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * AI prompt assembly — byte-identical to the web app's lib/prompt-templates
 * (constants bundled verbatim as resources extracted from the TS source).
 */
public final class PromptTemplates {

    /** Bundled text read once per run; the prompt rebuilds on every edit. */
    private static final java.util.Map<String, String> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private PromptTemplates() {}

    public static String promptDocs() {
        return resource("/docs/ai-prompt-docs.txt");
    }

    public static String coverNotesSection(String extraInstructions) {
        String section = resource("/docs/ai-prompt-cover-notes.txt");
        if (extraInstructions != null && !extraInstructions.isBlank()) {
            section += "Additional instructions from the user for the cover notes (follow these too):\n"
                    + extraInstructions.trim() + "\n";
        }
        return section;
    }

    public static String buildAIPrompt(String userPrompt, boolean includeCoverNotes,
                                       String coverNotesInstructions) {
        String clean = userPrompt == null ? "" : userPrompt.trim();
        String cover = includeCoverNotes ? coverNotesSection(coverNotesInstructions) : "";
        String topicSection = clean.isEmpty() ? ""
                : "=== QUIZ TOPIC / REQUIREMENTS ===\n" + clean + "\n\n";
        return "Please generate a quiz according to the following requirements:\n\n"
                + topicSection
                + "=== OUTPUT INSTRUCTIONS & JSON SCHEMA ===\n"
                + promptDocs() + cover;
    }

    public record PlatformUrls(String chatgpt, String gemini, String claude) {}

    public static PlatformUrls platformUrls(String fullPrompt) {
        String encoded = URLEncoder.encode(fullPrompt, StandardCharsets.UTF_8);
        return new PlatformUrls(
                "https://chatgpt.com/?q=" + encoded,
                "https://gemini.google.com/app?prompt=" + encoded,
                "https://claude.ai/new?q=" + encoded);
    }

    private static String resource(String path) {
        return CACHE.computeIfAbsent(path, PromptTemplates::readResource);
    }

    private static String readResource(String path) {
        try (InputStream in = PromptTemplates.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException("Missing resource " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
