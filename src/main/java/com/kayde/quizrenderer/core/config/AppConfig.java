package com.kayde.quizrenderer.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * User-local configuration, kept in ~/.quiz-renderer-java/config.properties.
 * A committed config.example.properties in the project root documents every
 * key; the app bootstraps the user copy from the bundled resource on first
 * run. Credentials must never be committed or logged.
 */
public final class AppConfig {

    public static final Path CONFIG_DIR =
            Path.of(System.getProperty("user.home"), ".quiz-renderer-java");
    public static final Path CONFIG_FILE = CONFIG_DIR.resolve("config.properties");

    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    private final Properties props;
    private final boolean freshInstall;

    private AppConfig(Properties props, boolean freshInstall) {
        this.props = props;
        this.freshInstall = freshInstall;
    }

    public static AppConfig load() throws IOException {
        Files.createDirectories(CONFIG_DIR);
        Properties props = new Properties();
        boolean fresh = false;
        if (Files.exists(CONFIG_FILE)) {
            try (InputStream in = Files.newInputStream(CONFIG_FILE)) {
                props.load(in);
            }
        } else {
            try (InputStream in = AppConfig.class.getResourceAsStream("/config.example.properties")) {
                if (in != null) props.load(in);
            }
            fresh = true;
            try (OutputStream out = Files.newOutputStream(CONFIG_FILE)) {
                props.store(out, "quiz-renderer-java configuration (see config.example.properties in the repo)");
            }
        }
        return new AppConfig(props, fresh);
    }

    /** True when the config file was just created and still holds placeholders. */
    public boolean isFreshInstall() {
        return freshInstall;
    }

    public boolean isConfigured() {
        return !"REPLACE_ME".equals(props.getProperty("db.user", "REPLACE_ME"))
                && props.getProperty("db.host") != null;
    }

    public String jdbcUrl() {
        String host = get("db.host", "localhost");
        String port = get("db.port", "3306");
        String name = get("db.name", "quiz-renderer");
        // Prisma treats MySQL DATETIME as UTC instants, so the desktop client
        // pins the session to UTC for identical read/write semantics.
        return "jdbc:mysql://" + host + ":" + port + "/" + name
                + "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
                + "&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=true";
    }

    public String dbUser() {
        return get("db.user", "");
    }

    public String dbPassword() {
        return get("db.password", "");
    }

    public String webBaseUrl() {
        String url = get("web.baseUrl", "http://localhost:3000");
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Raw EXTERNAL_APPS JSON, same shape as the web app's env var. */
    public String externalAppsJson() {
        return props.getProperty("externalApps", "{}");
    }

    /** "light" or "dark"; anything else is treated as light. */
    public String theme() {
        return THEME_DARK.equals(get("theme", THEME_LIGHT)) ? THEME_DARK : THEME_LIGHT;
    }

    public boolean checkUpdatesOnStart() {
        return Boolean.parseBoolean(get("updates.checkOnStart", "true"));
    }

    public void setTheme(String theme) {
        props.setProperty("theme", theme);
        persist();
    }

    public int loopbackPort() {
        try {
            return Integer.parseInt(get("oauth.loopbackPort", "43110"));
        } catch (NumberFormatException e) {
            return 43110;
        }
    }

    public String get(String key, String def) {
        String v = props.getProperty(key);
        return (v == null || v.isBlank()) ? def : v.trim();
    }

    public void set(String key, String value) {
        props.setProperty(key, value);
    }

    public void persist() {
        try (OutputStream out = Files.newOutputStream(CONFIG_FILE)) {
            props.store(out, "quiz-renderer-java configuration");
        } catch (IOException e) {
            // Non-fatal: theme choice etc. simply won't survive a restart.
        }
    }
}
