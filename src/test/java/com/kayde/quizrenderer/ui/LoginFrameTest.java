package com.kayde.quizrenderer.ui;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Handoff-link parsing used by the sign-in window. */
class LoginFrameTest {

    @Test
    void acceptsAHandoffUrlAndExtractsTheToken() {
        assertThat(LoginFrame.handoffToken(
                "https://quiz.example.com/handoff/abc123")).isEqualTo("abc123");
        assertThat(LoginFrame.handoffToken(
                "https://quiz.example.com/handoff/abc123?next=/dashboard"))
                .isEqualTo("abc123");
        assertThat(LoginFrame.handoffToken(
                "https://quiz.example.com/handoff/abc123/extra"))
                .isEqualTo("abc123");
    }

    @Test
    void rejectsUrlsWithoutAHandoffToken() {
        assertThat(LoginFrame.handoffToken("https://quiz.example.com/login")).isNull();
        assertThat(LoginFrame.handoffToken("https://quiz.example.com/handoff/")).isNull();
        assertThat(LoginFrame.handoffToken("")).isNull();
    }
}
