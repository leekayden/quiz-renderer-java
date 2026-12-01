package com.kayde.quizrenderer.core.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitHubUpdaterTest {

    @TempDir
    Path tempDirectory;

    @Test
    void comparesNumericVersionComponents() {
        assertThat(GitHubUpdater.isNewerVersion("v1.10.0", "1.9.9")).isTrue();
        assertThat(GitHubUpdater.isNewerVersion("1.2.4", "v1.2.3")).isTrue();
        assertThat(GitHubUpdater.isNewerVersion("1.2.3", "1.2.3")).isFalse();
        assertThat(GitHubUpdater.isNewerVersion("1.2.2", "1.2.3")).isFalse();
    }

    @Test
    void rejectsMalformedVersions() throws Exception {
        assertThat(GitHubUpdater.isNewerVersion("latest", "1.2.3")).isFalse();
        assertThat(GitHubUpdater.normalizeVersion("v1.2.3")).isEqualTo("1.2.3");
        assertThatThrownBy(() -> GitHubUpdater.normalizeVersion("v1.2"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void readsVersionedWindowsAssetAndGitHubDigest() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String body = """
                {
                  "tag_name":"v1.2.0",
                  "body":"Bug fixes",
                  "assets":[{
                    "name":"quiz-renderer-java-1.2.0-windows-x64.zip",
                    "browser_download_url":"https://github.com/leekayden/quiz-renderer-java/releases/download/v1.2.0/quiz-renderer-java-1.2.0-windows-x64.zip",
                    "digest":"sha256:%s"
                  }]
                }
                """.formatted("a".repeat(64));
        server.createContext("/latest", exchange -> {
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        server.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/latest");
            Optional<GitHubUpdater.Release> release =
                    new GitHubUpdater(endpoint).latestAvailable("1.1.9");

            assertThat(release).isPresent();
            assertThat(release.orElseThrow().tag()).isEqualTo("v1.2.0");
            assertThat(release.orElseThrow().version()).isEqualTo("1.2.0");
            assertThat(release.orElseThrow().sha256()).isEqualTo("a".repeat(64));
            assertThat(release.orElseThrow().notes()).isEqualTo("Bug fixes");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsZipEntriesThatEscapeTheStagingDirectory() throws Exception {
        Path archive = tempDirectory.resolve("unsafe.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("../outside.txt"));
            output.write("unsafe".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }

        Path staged = tempDirectory.resolve("staged");
        assertThatThrownBy(() -> GitHubUpdater.extractSafely(archive, staged))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unsafe path");
        assertThat(tempDirectory.resolve("outside.txt")).doesNotExist();
    }
}
