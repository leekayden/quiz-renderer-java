package com.kayde.quizrenderer.core.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The first-run import reads the web app's DATABASE_URL. dotenv keeps the
 * credentials percent-encoded, so they must be decoded exactly once: a second
 * decode turns a decoded '%' into an invalid escape and aborts the import.
 */
class EnvImporterTest {

    @Test
    void decodesPercentEscapesOnce() {
        EnvImporter.Imported imported = EnvImporter.fromDatabaseUrl(
                "mysql://quiz:p%25ss%40word@127.0.0.1:3306/quiz-renderer");

        assertThat(imported.user()).isEqualTo("quiz");
        assertThat(imported.password()).isEqualTo("p%ss@word");
        assertThat(imported.host()).isEqualTo("127.0.0.1");
        assertThat(imported.port()).isEqualTo(3306);
        assertThat(imported.database()).isEqualTo("quiz-renderer");
    }

    @Test
    void decodesEscapedSeparatorsInThePassword() {
        EnvImporter.Imported imported = EnvImporter.fromDatabaseUrl(
                "mysql://admin:p%40ss%3Aword@db.local:3307/quizzes");

        assertThat(imported.user()).isEqualTo("admin");
        assertThat(imported.password()).isEqualTo("p@ss:word");
        assertThat(imported.port()).isEqualTo(3307);
        assertThat(imported.database()).isEqualTo("quizzes");
    }

    @Test
    void keepsPlusAndPlainTextUntouched() {
        EnvImporter.Imported imported = EnvImporter.fromDatabaseUrl(
                "mysql://user:a+b@localhost/db");

        assertThat(imported.password()).isEqualTo("a+b");
        assertThat(imported.port()).isEqualTo(3306);
    }

    @Test
    void acceptsAUrlWithoutCredentials() {
        EnvImporter.Imported imported = EnvImporter.fromDatabaseUrl(
                "mysql://localhost:3308/only-db");

        assertThat(imported.user()).isNull();
        assertThat(imported.password()).isNull();
        assertThat(imported.database()).isEqualTo("only-db");
    }
}
