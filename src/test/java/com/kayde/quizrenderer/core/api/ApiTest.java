package com.kayde.quizrenderer.core.api;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiTest {

    @Test
    void refusesPlainHttpExceptOnThisMachine() {
        Api.setBaseUrl("https://quiz-renderer.vercel.app/");
        assertThat(Api.baseUrl()).isEqualTo("https://quiz-renderer.vercel.app");

        Api.setBaseUrl("http://localhost:3000");
        assertThat(Api.baseUrl()).isEqualTo("http://localhost:3000");
        Api.setBaseUrl("http://127.0.0.1:3000/");
        assertThat(Api.baseUrl()).isEqualTo("http://127.0.0.1:3000");

        // A token sent over plain http could be read by anyone on the path.
        assertThatThrownBy(() -> Api.setBaseUrl("http://quiz-renderer.example.com"))
                .isInstanceOf(IllegalArgumentException.class);
        Api.setBaseUrl(null);
    }

    @Test
    void buildsAQueryStringFromTheFiltersThatAreSet() {
        String query = Api.query(java.util.Map.of("status", "active", "search", "a b"));
        assertThat(query).startsWith("?").contains("status=active").contains("search=a+b").hasSize(25);
        assertThat(Api.query(java.util.Map.of())).isEmpty();
    }

    @Test
    void readsServerFieldsWithoutNullTrouble() {
        var node = com.kayde.quizrenderer.core.util.Json.mapper().createObjectNode();
        node.put("id", "q1").put("score", 7.5).put("done", true)
                .put("at", "2026-12-05T10:15:30Z").putNull("missing");
        assertThat(Api.text(node, "id")).isEqualTo("q1");
        assertThat(Api.text(node, "absent")).isNull();
        assertThat(Api.text(node, "missing")).isNull();
        assertThat(Api.decimal(node, "score")).isEqualTo(7.5);
        assertThat(Api.decimal(node, "absent")).isNull();
        assertThat(Api.bool(node, "done")).isTrue();
        assertThat(Api.bool(node, "absent")).isFalse();
        assertThat(Api.instant(node, "at")).isEqualTo("2026-12-05T10:15:30Z");
        assertThat(Api.instant(node, "absent")).isNull();
    }

    @Test
    void explainsAServerRefusalInWords() {
        assertThat(new ApiException(403, "Forbidden").status()).isEqualTo(403);
        assertThat(new ApiException(401, "x").isUnauthorized()).isTrue();
        assertThat(new ApiException(0, "offline").isUnauthorized()).isFalse();
    }

    /** Reads the stored token straight from disk, bypassing the in-memory copy. */
    private static String fromDisk() throws Exception {
        Path file = com.kayde.quizrenderer.core.config.AppConfig.CONFIG_DIR.resolve("session.bin");
        assertThat(Files.isRegularFile(file)).isTrue();
        byte[] all = Files.readAllBytes(file);
        assertThat(new String(all, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("QRS1");
        return new String(all, 4, all.length - 4, java.nio.charset.StandardCharsets.US_ASCII);
    }

    @Test
    void storedSessionIsEncryptedOnDiskAndReadsBack() throws Exception {
        SessionStore.clear();
        String token = "session-token-that-must-not-be-readable-0123456789";
        SessionStore.save(token);

        // Windows DPAPI protects the file: the token itself is not in it.
        assertThat(fromDisk()).doesNotContain(token);
        assertThat(fromDisk()).isNotEqualTo(token);

        // A fresh process (or the next run) gets the token back.
        Field loaded = SessionStore.class.getDeclaredField("loaded");
        loaded.setAccessible(true);
        loaded.set(null, false);
        assertThat(SessionStore.token()).isEqualTo(token);

        SessionStore.clear();
        loaded.set(null, false);
        assertThat(SessionStore.token()).isNull();
    }
}
