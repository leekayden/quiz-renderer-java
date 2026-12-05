package com.kayde.quizrenderer.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * User-local preferences, kept in ~/.quiz-renderer-java/config.properties.
 * A committed config.example.properties in the project root documents every
 * key; the app bootstraps the user copy from the bundled resource on first
 * run. Nothing here is a secret: the app holds no credentials at all, and
 * the only saved sign-in state is the session kept by SessionStore.
 */
public final class AppConfig {

    /**
     * Where this app keeps its few local files. Tests point this at a build
     * folder, so a test that signs an account out can never clear the session
     * of the person using the app on the same machine.
     */
    public static final Path CONFIG_DIR = Path.of(System.getProperty(
            "qr.configDir", Path.of(System.getProperty("user.home"), ".quiz-renderer-java").toString()));
    public static final Path CONFIG_FILE = CONFIG_DIR.resolve("config.properties");

    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public static final String THEME_WINDOWS = "windows";

    public static final String LANG_ENGLISH = "en";
    public static final String LANG_CHINESE_SIMPLIFIED = "zh-CN";
    public static final String LANG_RUSSIAN = "ru";
    public static final String LANG_JAPANESE = "ja";

    public static final String STARTUP_DEFAULT = "DEFAULT";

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
        AppConfig config = new AppConfig(props, fresh);
        if (!fresh && config.forgetLegacySecrets()) {
            try (OutputStream out = Files.newOutputStream(CONFIG_FILE)) {
                props.store(out, "quiz-renderer-java configuration");
            } catch (IOException ignored) {
                // The keys are ignored either way; they just stay in the file.
            }
        }
        return config;
    }

    /** True when the config file was just created. */
    public boolean isFreshInstall() {
        return freshInstall;
    }

    /**
     * Keys that held secrets in versions before 0.2.0: the database account
     * and the outside apps' webhook secrets. Nothing reads them any more, so
     * the first run of a newer version wipes them from the file.
     */
    private static final List<String> LEGACY_SECRET_KEYS = List.of(
            "db.host", "db.port", "db.name", "db.user", "db.password", "externalApps", "web.baseUrl");

    /** Removes keys this app no longer uses; true when anything was removed. */
    private boolean forgetLegacySecrets() {
        boolean removed = false;
        for (String key : LEGACY_SECRET_KEYS) {
            if (props.remove(key) != null) removed = true;
        }
        return removed;
    }

    /**
     * The web app every request goes to. {@code server.url} in the config
     * overrides it (for development); installs normally use the live site.
     */
    public String serverUrl() {
        return get("server.url", com.kayde.quizrenderer.core.api.Api.DEFAULT_SERVER);
    }

    /** "light", "dark", or "windows"; anything else is treated as light. */
    public String theme() {
        String value = get("theme", THEME_LIGHT);
        if (THEME_DARK.equalsIgnoreCase(value)) {
            return THEME_DARK;
        }
        if (THEME_WINDOWS.equalsIgnoreCase(value)) {
            return THEME_WINDOWS;
        }
        return THEME_LIGHT;
    }

    public String language() {
        String value = get("language", LANG_ENGLISH);
        if (LANG_CHINESE_SIMPLIFIED.equalsIgnoreCase(value) || "zh".equalsIgnoreCase(value)) {
            return LANG_CHINESE_SIMPLIFIED;
        }
        if (LANG_RUSSIAN.equalsIgnoreCase(value)) {
            return LANG_RUSSIAN;
        }
        if (LANG_JAPANESE.equalsIgnoreCase(value)) {
            return LANG_JAPANESE;
        }
        return LANG_ENGLISH;
    }

    public void setLanguage(String language) {
        props.setProperty("language", language == null ? LANG_ENGLISH : language);
        persist();
    }

    public String startupView() {
        return get("startup.view", STARTUP_DEFAULT);
    }

    public void setStartupView(String viewName) {
        props.setProperty("startup.view", viewName == null || viewName.isBlank()
                ? STARTUP_DEFAULT : viewName.trim());
        persist();
    }

    public boolean checkUpdatesOnStart() {
        return Boolean.parseBoolean(get("updates.checkOnStart", "true"));
    }

    public void setCheckUpdatesOnStart(boolean check) {
        props.setProperty("updates.checkOnStart", Boolean.toString(check));
        persist();
    }

    /** Off unless the user turns it on; a missing key means off. */
    public boolean tooltipsEnabled() {
        return Boolean.parseBoolean(get("ui.tooltips", "false"));
    }

    public void setTooltipsEnabled(boolean enabled) {
        props.setProperty("ui.tooltips", Boolean.toString(enabled));
        persist();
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
