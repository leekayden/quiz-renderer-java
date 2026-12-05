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
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GitHubUpdaterTest {

    @TempDir
    Path tempDirectory;

    @Test
    void applyScriptRefreshesTheAppsListAndDropsTheOldProgramPackage() throws Exception {
        // The same folders the trial fills: the script works in them.
        Path work = tempDirectory.resolve("work");
        String script = GitHubUpdater.createApplyScriptForTest(
                work.resolve("install"), work.resolve("update").resolve("staged"), work.resolve("update").resolve("a.zip"));

        // The apps list entry is found by the app's name and folder, in every
        // place the installer may have written it, and gets the staged version.
        assertThat(script).contains("SetValue('DisplayVersion', $version");
        assertThat(script).contains("[Microsoft.Win32.RegistryHive]::CurrentUser");
        assertThat(script).contains("[Microsoft.Win32.RegistryHive]::LocalMachine");
        assertThat(script).contains("GetValue('InstallLocation')");
        assertThat(script).contains("app\\Quiz Renderer.cfg");
        // Only packages that the staged image does not bring are removed.
        assertThat(script).contains("Where-Object { $keep -notcontains $_.Name }");
        // A failure here must not fail the update: the files are already in place.
        assertThat(script).contains("Could not refresh the apps list");
        // The old plain copy step is still the one that installs the files.
        assertThat(script).contains("robocopy.exe $staged $root");

        runApplyScriptTrial(script, work);
    }

    /**
     * Runs the real script on Windows, with the things it hard-codes pointed
     * at a scratch area: the apps list, the launch, the admin prompt, the wait
     * and the log. The trial script prints one "name: value" line per check.
     */
    private void runApplyScriptTrial(String script, Path work) throws Exception {
        Path powershell = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"),
                "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        assumeTrue(isWindows() && Files.isRegularFile(powershell),
                "the apply script only runs on Windows");

        Path scriptFile = tempDirectory.resolve("apply-update.ps1");
        Files.writeString(scriptFile, script, StandardCharsets.UTF_8);
        Path trial;
        try (var in = GitHubUpdaterTest.class.getResourceAsStream("/updater/apply-trial.ps1")) {
            assertThat(in).as("trial script").isNotNull();
            trial = tempDirectory.resolve("apply-trial.ps1");
            Files.copy(in, trial, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.createDirectory(work);

        Process process = new ProcessBuilder(powershell.toString(), "-NoProfile", "-ExecutionPolicy",
                "Bypass", "-File", trial.toString(), scriptFile.toString(), work.toString())
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("output of the trial:%n%s", output).isEqualTo(0);

        assertThat(output).as(output).contains("script-exit-code: 0");
        // The pretend files add up to less than a kilobyte, so the size is 0.
        assertThat(output).contains("entry right: DisplayVersion=9.9.9 EstimatedSize=0");
        assertThat(output).contains("entry blank-location: DisplayVersion=9.9.9 EstimatedSize=0");
        assertThat(output).contains("entry decoy-other-folder: DisplayVersion=0.0.1 EstimatedSize=1");
        assertThat(output).contains("entry decoy-other-name: DisplayVersion=0.0.1 EstimatedSize=1");
        assertThat(output).contains("launcher-replaced: True");
        assertThat(output).contains("config-replaced: True");
        assertThat(output).contains("packages-left: quiz-renderer-java-9.9.9-all.jar");
        assertThat(output).contains("untouched-file-kept: True");
        assertThat(output).contains("staged-removed: True");
        assertThat(output).contains("zip-removed: True");
        assertThat(output).contains("scratch-key-removed: True");
        assertThat(output).contains("set to 9.9.9");
        // The copy tool's summary has a column headed "FAILED", so look for
        // the script's own error lines only.
        assertThat(output).doesNotContain("UPDATE FAILED");
        assertThat(output).doesNotContain("Could not refresh the apps list");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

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
