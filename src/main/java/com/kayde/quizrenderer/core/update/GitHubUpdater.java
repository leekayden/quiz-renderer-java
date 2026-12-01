package com.kayde.quizrenderer.core.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Downloads and stages verified Windows app-image releases from GitHub. */
public final class GitHubUpdater {

    private static final Logger LOG = LoggerFactory.getLogger(GitHubUpdater.class);
    private static final String REPOSITORY = "leekayden/quiz-renderer-java";
    private static final String EXECUTABLE = "quiz-renderer-java.exe";
    private static final Pattern VERSION = Pattern.compile("^v?(\\d+)\\.(\\d+)\\.(\\d+)$");
    private static final long MAX_DOWNLOAD_BYTES = 2L * 1024 * 1024 * 1024;
    private static final long MAX_EXTRACTED_BYTES = 2L * 1024 * 1024 * 1024;
    private static final int MAX_ARCHIVE_ENTRIES = 100_000;
    private static final Path UPDATE_DIRECTORY = AppConfig.CONFIG_DIR.resolve("update");
    private static final URI LATEST_RELEASE = URI.create(
            "https://api.github.com/repos/" + REPOSITORY + "/releases/latest");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public record Release(String tag, String version, URI downloadUri, String sha256, String notes) {}

    public record PreparedUpdate(Path installRoot, Path stagedDirectory, Path archive, Path applyScript) {}

    private final URI latestReleaseUri;

    public GitHubUpdater() {
        this(LATEST_RELEASE);
    }

    GitHubUpdater(URI latestReleaseUri) {
        this.latestReleaseUri = latestReleaseUri;
    }

    public static Optional<Path> installationRoot() {
        try {
            Path location = Path.of(App.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI()).toAbsolutePath().normalize();
            Path appDirectory = location.getParent();
            if (appDirectory == null || appDirectory.getFileName() == null
                    || !appDirectory.getFileName().toString().equalsIgnoreCase("app")) {
                return Optional.empty();
            }
            Path root = appDirectory.getParent();
            if (root == null || !Files.isDirectory(appDirectory)
                    || !Files.isRegularFile(root.resolve(EXECUTABLE))) {
                return Optional.empty();
            }
            return Optional.of(root);
        } catch (URISyntaxException e) {
            LOG.warn("Cannot locate the installed application image", e);
            return Optional.empty();
        }
    }

    public Optional<Release> latestAvailable(String installedVersion)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(latestReleaseUri)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "quiz-renderer-java-updater")
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            throw new IOException("No public GitHub release is accessible for " + REPOSITORY
                    + ". The repository must be public and have a published release.");
        }
        if (response.statusCode() != 200) {
            throw new IOException("GitHub release check failed with HTTP " + response.statusCode() + ".");
        }

        JsonNode releaseJson = JSON.readTree(response.body());
        String tag = requiredText(releaseJson, "tag_name");
        String version = normalizeVersion(tag);
        if (!isNewerVersion(version, installedVersion)) return Optional.empty();

        String assetName = "quiz-renderer-java-" + version + "-windows-x64.zip";
        JsonNode assets = releaseJson.path("assets");
        if (!assets.isArray()) throw new IOException("GitHub release has no assets array.");
        for (JsonNode asset : assets) {
            if (!assetName.equals(asset.path("name").asText())) continue;
            URI downloadUri = parseDownloadUri(requiredText(asset, "browser_download_url"));
            String digest = requiredText(asset, "digest");
            if (!digest.matches("(?i)^sha256:[0-9a-f]{64}$")) {
                throw new IOException("Release asset is missing a valid GitHub SHA-256 digest.");
            }
            return Optional.of(new Release(
                    tag, version, downloadUri, digest.substring("sha256:".length()).toLowerCase(),
                    releaseJson.path("body").asText("")));
        }
        throw new IOException("Release " + tag + " is missing " + assetName + ".");
    }

    public PreparedUpdate downloadAndStage(Release release, IntConsumer progress)
            throws IOException, InterruptedException {
        Path installRoot = installationRoot().orElseThrow(() ->
                new IOException("In-place updates are available only from an installed app image."));
        Files.createDirectories(UPDATE_DIRECTORY);

        Path partialArchive = UPDATE_DIRECTORY.resolve("quiz-renderer-java-update.zip.part");
        Path archive = UPDATE_DIRECTORY.resolve("quiz-renderer-java-update.zip");
        Path stagedDirectory = UPDATE_DIRECTORY.resolve("staged");
        Files.deleteIfExists(partialArchive);
        deleteTree(stagedDirectory);

        HttpRequest request = HttpRequest.newBuilder(release.downloadUri())
                .timeout(Duration.ofMinutes(15))
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "quiz-renderer-java-updater")
                .GET()
                .build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            try (InputStream ignored = response.body()) {
                throw new IOException("Release download failed with HTTP " + response.statusCode() + ".");
            }
        }

        try (InputStream input = response.body();
             OutputStream output = Files.newOutputStream(partialArchive,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
             DigestInputStream digestInput = new DigestInputStream(input, sha256())) {
            long totalBytes = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (totalBytes > MAX_DOWNLOAD_BYTES) {
                throw new IOException("Release archive exceeds the download size limit.");
            }
            byte[] buffer = new byte[64 * 1024];
            long downloaded = 0;
            int read;
            int lastProgress = -1;
            while ((read = digestInput.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                downloaded += read;
                if (downloaded > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("Release archive exceeds the download size limit.");
                }
                int currentProgress = totalBytes > 0
                        ? (int) Math.min(99, downloaded * 100 / totalBytes)
                        : 0;
                if (currentProgress != lastProgress) {
                    progress.accept(currentProgress);
                    lastProgress = currentProgress;
                }
            }
            String actualDigest = HexFormat.of().formatHex(digestInput.getMessageDigest().digest());
            if (!actualDigest.equalsIgnoreCase(release.sha256())) {
                throw new IOException("Downloaded release failed its SHA-256 integrity check.");
            }
            progress.accept(100);
        } catch (IOException e) {
            Files.deleteIfExists(partialArchive);
            throw e;
        }

        Files.move(partialArchive, archive, StandardCopyOption.REPLACE_EXISTING);
        try {
            extractSafely(archive, stagedDirectory);
        } catch (IOException e) {
            deleteTree(stagedDirectory);
            throw e;
        }
        if (!Files.isRegularFile(stagedDirectory.resolve(EXECUTABLE))
                || !Files.isDirectory(stagedDirectory.resolve("app"))) {
            deleteTree(stagedDirectory);
            throw new IOException("Release archive is not a Quiz Renderer Windows app image.");
        }

        Path applyScript = UPDATE_DIRECTORY.resolve("apply-update.ps1");
        Files.writeString(applyScript, createApplyScript(installRoot, stagedDirectory, archive));
        return new PreparedUpdate(installRoot, stagedDirectory, archive, applyScript);
    }

    public void startApplier(PreparedUpdate update) throws IOException {
        if (!System.getProperty("os.name").toLowerCase().contains("win")) {
            throw new IOException("In-place update installation is supported only on Windows.");
        }
        new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-File", update.applyScript().toString())
                .start();
    }

    static boolean isNewerVersion(String candidate, String installed) {
        int[] candidateParts;
        int[] installedParts;
        try {
            candidateParts = versionParts(candidate);
            installedParts = versionParts(installed);
        } catch (IllegalArgumentException e) {
            return false;
        }
        for (int i = 0; i < candidateParts.length; i++) {
            if (candidateParts[i] != installedParts[i]) {
                return candidateParts[i] > installedParts[i];
            }
        }
        return false;
    }

    static String normalizeVersion(String tag) throws IOException {
        Matcher matcher = VERSION.matcher(tag);
        if (!matcher.matches()) {
            throw new IOException("Release tag must use vMAJOR.MINOR.PATCH.");
        }
        return matcher.group(1) + "." + matcher.group(2) + "." + matcher.group(3);
    }

    private static int[] versionParts(String value) {
        Matcher matcher = VERSION.matcher(value);
        if (!matcher.matches()) throw new IllegalArgumentException("Invalid version");
        try {
            return new int[] {
                    Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3))
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Version component is too large", e);
        }
    }

    private static String requiredText(JsonNode node, String field) throws IOException {
        String value = node.path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new IOException("GitHub release response is missing " + field + ".");
        }
        return value;
    }

    private static URI parseDownloadUri(String value) throws IOException {
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"github.com".equalsIgnoreCase(uri.getHost())
                    || !uri.getPath().startsWith("/" + REPOSITORY + "/releases/download/")) {
                throw new IOException("GitHub returned an unexpected release download URL.");
            }
            return uri;
        } catch (IllegalArgumentException e) {
            throw new IOException("GitHub returned an invalid release download URL.", e);
        }
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable.", e);
        }
    }

    static void extractSafely(Path archive, Path destination) throws IOException {
        Files.createDirectories(destination);
        long extractedBytes = 0;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            byte[] buffer = new byte[64 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ARCHIVE_ENTRIES || entry.getName().isBlank()) {
                    throw new IOException("Release archive contains an invalid number of entries.");
                }
                Path target = destination.resolve(entry.getName()).normalize();
                if (!target.startsWith(destination)) {
                    throw new IOException("Release archive contains an unsafe path.");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Path parent = target.getParent();
                    if (parent != null) Files.createDirectories(parent);
                    try (OutputStream output = Files.newOutputStream(target,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        int read;
                        while ((read = zip.read(buffer)) != -1) {
                            extractedBytes += read;
                            if (extractedBytes > MAX_EXTRACTED_BYTES) {
                                throw new IOException("Release archive exceeds the extraction size limit.");
                            }
                            output.write(buffer, 0, read);
                        }
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var entries = Files.walk(path)) {
            for (Path entry : entries.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private static String createApplyScript(Path installRoot, Path stagedDirectory, Path archive) {
        String root = psLiteral(installRoot.toString());
        String staged = psLiteral(stagedDirectory.toString());
        String zip = psLiteral(archive.toString());
        String log = psLiteral(UPDATE_DIRECTORY.resolve("apply.log").toString());
        return """
                param([switch]$Elevated)
                $ErrorActionPreference = 'Stop'
                $root = '%s'
                $staged = '%s'
                $zip = '%s'
                $log = '%s'
                $exe = Join-Path $root '%s'
                function Write-Log([string]$message) {
                    $line = "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $message"
                    [System.IO.File]::AppendAllText($log, $line + [Environment]::NewLine)
                }
                try {
                    Start-Sleep -Seconds 3
                    if (-not $Elevated) {
                        try {
                            $probe = Join-Path $root '.quiz-renderer-update-test'
                            [System.IO.File]::WriteAllText($probe, '')
                            Remove-Item -LiteralPath $probe -Force
                        } catch {
                            Write-Log 'Install directory requires elevation; requesting UAC.'
                            $scriptPath = '"' + $PSCommandPath + '"'
                            $arguments = '-NoProfile -ExecutionPolicy Bypass -File ' + $scriptPath + ' -Elevated'
                            try {
                                Start-Process -FilePath 'powershell.exe' -Verb RunAs -ArgumentList $arguments
                                exit 0
                            } catch {
                                Write-Log ('Elevation request failed: ' + $_.Exception.Message)
                                exit 1
                            }
                        }
                    }
                    Write-Log ('Applying update to ' + $root)
                    $output = & robocopy.exe $staged $root /E /COPY:DAT /DCOPY:DAT /R:2 /W:1 /NP 2>&1
                    $copyCode = $LASTEXITCODE
                    $output | ForEach-Object { Write-Log ([string]$_) }
                    if ($copyCode -ge 8) { throw ('robocopy failed with exit code ' + $copyCode) }
                    Write-Log 'robocopy ok'
                    Remove-Item -LiteralPath $staged -Recurse -Force
                    Remove-Item -LiteralPath $zip -Force
                    Start-Process -FilePath $exe -WorkingDirectory $root
                    Write-Log 'relaunched'
                } catch {
                    Write-Log ('UPDATE FAILED: ' + $_.Exception.Message)
                    exit 1
                }
                """.formatted(root, staged, zip, log, EXECUTABLE);
    }

    private static String psLiteral(String value) {
        return value.replace("'", "''");
    }
}
