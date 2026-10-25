package com.kayde.quizrenderer.core.config;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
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
     * Parses a mysql://user:pass@host:port/db URL (password URL-decoded, as
     * dotenv keeps it percent-encoded) into connection pieces.
     */
    public static Imported fromDatabaseUrl(String databaseUrl) {
        URI uri = URI.create(databaseUrl.replaceFirst("^mysql://", "http://"));
        String host = uri.getHost();
        int port = uri.getPort() <= 0 ? 3306 : uri.getPort();
        String userInfo = uri.getUserInfo();
        String user = null;
        String password = null;
        if (userInfo != null) {
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                user = URLDecoder.decode(userInfo.substring(0, colon), StandardCharsets.UTF_8);
                password = URLDecoder.decode(userInfo.substring(colon + 1), StandardCharsets.UTF_8);
            } else {
                user = userInfo;
            }
        }
        String path = uri.getPath();
        String database = (path != null && path.startsWith("/")) ? path.substring(1) : "quiz-renderer";
        return new Imported(host, port, database, user, password, Map.of());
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
