package com.kayde.quizrenderer.core.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The generator shows its prompt from the start and rebuilds it as the form
 * changes, so the template has to be assembled from the same pieces on every
 * call — and still be the same bytes as the web app's prompt.
 */
class PromptTemplatesTest {

    @Test
    void anEmptyRequestOmitsTheTopicSectionAndPlaceholder() {
        String prompt = PromptTemplates.buildAIPrompt("  ", false, null);

        assertThat(prompt).startsWith("Please generate a quiz according to the following");
        assertThat(prompt).doesNotContain("Create a comprehensive 5-question quiz");
        assertThat(prompt).doesNotContain("=== QUIZ TOPIC / REQUIREMENTS ===");
        assertThat(prompt).contains("=== OUTPUT INSTRUCTIONS & JSON SCHEMA ===");
    }

    @Test
    void repeatedCallsReturnTheSameText() {
        String first = PromptTemplates.buildAIPrompt("Photosynthesis", true, "Mention ATP.");
        String second = PromptTemplates.buildAIPrompt("Photosynthesis", true, "Mention ATP.");

        assertThat(second).isEqualTo(first);
        assertThat(first).contains("Photosynthesis");
        assertThat(first).contains("Mention ATP.");
    }

    @Test
    void theCoverNotesSectionIsOptional() {
        assertThat(PromptTemplates.buildAIPrompt("Topic", false, "Mention ATP."))
                .doesNotContain("Mention ATP.");
        assertThat(PromptTemplates.buildAIPrompt("Topic", true, "Mention ATP."))
                .contains("Mention ATP.");
    }
}
