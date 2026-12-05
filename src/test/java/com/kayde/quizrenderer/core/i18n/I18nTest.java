package com.kayde.quizrenderer.core.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class I18nTest {

    @AfterEach
    void restoreEnglish() {
        I18n.setLanguage(I18n.Language.ENGLISH);
    }

    @Test
    void allSupportedLanguagesProvideNonEmptyTranslationsForEveryKey() {
        ResourceBundle base = ResourceBundle.getBundle(
                "com.kayde.quizrenderer.i18n.messages", Locale.ROOT);
        for (I18n.Language language : I18n.Language.values()) {
            I18n.setLanguage(language);
            for (String key : base.keySet()) {
                String value = I18n.tr(key);
                assertThat(value)
                        .as("key %s for %s", key, language)
                        .isNotBlank()
                        .isNotEqualTo(key);
            }
        }
    }

    @Test
    void languageCodeParsingHandlesAliasesAndFallbacks() {
        assertThat(I18n.Language.fromCode("en")).isEqualTo(I18n.Language.ENGLISH);
        assertThat(I18n.Language.fromCode("zh-CN")).isEqualTo(I18n.Language.CHINESE_SIMPLIFIED);
        assertThat(I18n.Language.fromCode("zh")).isEqualTo(I18n.Language.CHINESE_SIMPLIFIED);
        assertThat(I18n.Language.fromCode("ru")).isEqualTo(I18n.Language.RUSSIAN);
        assertThat(I18n.Language.fromCode("ja")).isEqualTo(I18n.Language.JAPANESE);
        assertThat(I18n.Language.fromCode("unknown")).isEqualTo(I18n.Language.ENGLISH);
    }
}
