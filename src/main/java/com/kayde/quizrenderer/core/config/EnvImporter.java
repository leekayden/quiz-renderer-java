package com.kayde.quizrenderer.core.config;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parses the web app's .env (DATABASE_URL / EXTERNAL_APPS) so first-run setup
 * can offer a one-click import instead of retyping credentials. Pure parsing —
 * no secrets are ever logged.
 */
public final class EnvImporter {

    public record Imported(String host, int port, String database, String user, String password,
                           Map<String, String> rawVars) {}

    private EnvImporter() {}

    /** Parses KEY=VALUE lines, honouring double quotes. */
    public static Map<String, String> parseEnvFile(Path file) throws IOException {
        Map<String, String> vars = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            String key = trimmed.substring(0, eq).trim();
            String value = trimmed.substring(eq + 1).trim();
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
            }
            vars.put(key, value);
        }
        return vars;
    }

    /**
     * Parses a mysql://user:pass@host:port/db URL into connection pieces.
     *
     * <p>dotenv keeps the credentials percent-encoded, so they are decoded
     * exactly once. {@link java.net.URLDecoder} is deliberately not used:
     * it turns a literal '+' into a space and rejects a decoded '%'. The web
     * app uses {@code decodeURIComponent}, which leaves '+' alone; this
     * matches it.
     */
    public static Imported fromDatabaseUrl(String databaseUrl) {
        URI uri = URI.create(databaseUrl.replaceFirst("^mysql://", "http://"));
        String host = uri.getHost();
        int port = uri.getPort() <= 0 ? 3306 : uri.getPort();
        // getRawUserInfo, not getUserInfo: the latter already decodes once,
        // and decoding its result again aborted the import.
        String userInfo = uri.getRawUserInfo();
        String user = null;
        String password = null;
        if (userInfo != null) {
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                user = percentDecode(userInfo.substring(0, colon));
                password = percentDecode(userInfo.substring(colon + 1));
            } else {
                user = percentDecode(userInfo);
            }
        }
        String path = uri.getPath();
        String database = (path != null && path.startsWith("/")) ? path.substring(1) : "quiz-renderer";
        return new Imported(host, port, database, user, password, Map.of());
    }

    /**
     * Decodes %XX escapes as UTF-8 and leaves every other character alone.
     * A '%' that does not start a valid escape stays a '%'.
     */
    static String percentDecode(String value) {
        if (value == null || value.indexOf('%') < 0) {
            return value;
        }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '%' && i + 2 < value.length()) {
                int high = Character.digit(value.charAt(i + 1), 16);
                int low = Character.digit(value.charAt(i + 2), 16);
                if (high >= 0 && low >= 0) {
                    bytes.write((high << 4) + low);
                    i += 2;
                    continue;
                }
            }
            byte[] raw = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            bytes.write(raw, 0, raw.length);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /** Sibling web repo's .env, if it exists next to this project. */
    public static Path defaultWebEnvPath() {
        return Path.of("..", "quiz-renderer", ".env").toAbsolutePath().normalize();
    }

    /** Applies parsed values onto an AppConfig (host/port/name/user/password). */
    public static void apply(AppConfig config, Imported imported) {
        if (imported.host() != null) config.set("db.host", imported.host());
        config.set("db.port", String.valueOf(imported.port()));
        if (imported.database() != null) config.set("db.name", imported.database());
        if (imported.user() != null) config.set("db.user", imported.user());
        if (imported.password() != null) config.set("db.password", imported.password());
    }
}
