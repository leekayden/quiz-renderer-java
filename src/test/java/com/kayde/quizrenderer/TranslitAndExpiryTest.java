package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.util.Translit;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TranslitAndExpiryTest {

    @Test
    void russianTransliteration() {
        assertThat(Translit.toRussian("privet")).isEqualTo("привет");
        assertThat(Translit.toRussian("shch")).isEqualTo("щ");
        // The web map has no apostrophe rule, so soft signs pass through —
        // matching the web output exactly.
        assertThat(Translit.toRussian("shchast'ye")).isEqualTo("щаст'е");
        // Lowercase matching applies to every Latin letter (web behaviour):
        // mixed-case English converts; digits and punctuation pass through.
        assertThat(Translit.toRussian("Hello, world! 123")).isEqualTo("хелло, ворлд! 123");
    }

    @Test
    void japaneseTransliteration() {
        assertThat(Translit.toJapanese("arigatou")).isEqualTo("ありがとう");
        assertThat(Translit.toJapanese("sumimasen")).isEqualTo("すみません");
        assertThat(Translit.toJapanese("konnichiwa")).isEqualTo("こんにちわ");
        assertThat(Translit.toJapanese("konna")).isEqualTo("こんな");
        assertThat(Translit.toJapanese("tte")).isEqualTo("って"); // sokuon
        assertThat(Translit.toJapanese("kya")).isEqualTo("きゃ");  // yōon
        assertThat(Translit.toJapanese("ra-men")).isEqualTo("らーめん");
        assertThat(Translit.toJapanese("n'")).isEqualTo("ん");
    }

    @Test
    void expiryLabelsAndRestore() {
        Instant now = Instant.parse("2026-10-25T12:00:00Z");
        assertThat(Expiry.label(now.plusSeconds(3 * 86400), now)).isEqualTo("3 days left");
        assertThat(Expiry.label(now.plusSeconds(23 * 3600), now)).isEqualTo("Expires tomorrow");
        assertThat(Expiry.label(now.minusSeconds(60), now)).isEqualTo("Expired");
        assertThat(Expiry.label(now.plusSeconds(30L * 86400), now)).isEqualTo("Expires Nov 24, 2026");

        assertThat(Expiry.defaultExpiresAt(now)).isEqualTo(now.plusSeconds(7L * 86400));
        assertThat(Expiry.minRestoreDate(now)).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(Expiry.defaultRestoreDate(now)).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(Expiry.restoreEndOfDay(LocalDate.of(2026, 10, 26)).isAfter(now)).isTrue();
    }
}
