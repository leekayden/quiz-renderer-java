package com.kayde.quizrenderer.core.i18n;

import com.kayde.quizrenderer.core.config.AppConfig;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Lightweight UI localization backed by UTF-8 {@link ResourceBundle} files.
 *
 * <p>Defaults to English so headless tests and first-run launches always start
 * with deterministic strings. Changing the language updates the active bundle
 * and {@link Locale#setDefault(Locale)} immediately.
 */
public final class I18n {

    private static final String BUNDLE_BASE = "com.kayde.quizrenderer.i18n.messages";
    private static final ResourceBundle.Control NO_FALLBACK =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    public enum Language {
        ENGLISH(AppConfig.LANG_ENGLISH, "English", Locale.ENGLISH),
        CHINESE_SIMPLIFIED(AppConfig.LANG_CHINESE_SIMPLIFIED, "简体中文", Locale.SIMPLIFIED_CHINESE),
        RUSSIAN(AppConfig.LANG_RUSSIAN, "Русский", Locale.forLanguageTag("ru")),
        JAPANESE(AppConfig.LANG_JAPANESE, "日本語", Locale.JAPANESE);

        private final String code;
        private final String displayName;
        private final Locale locale;

        Language(String code, String displayName, Locale locale) {
            this.code = code;
            this.displayName = displayName;
            this.locale = locale;
        }

        public String code() {
            return code;
        }

        public String displayName() {
            return displayName;
        }

        public Locale locale() {
            return locale;
        }

        @Override
        public String toString() {
            return displayName;
        }

        public static Language fromCode(String code) {
            if (code == null || code.isBlank()) {
                return ENGLISH;
            }
            for (Language lang : values()) {
                if (lang.code.equalsIgnoreCase(code.trim())) {
                    return lang;
                }
            }
            if ("zh".equalsIgnoreCase(code.trim()) || "zh_CN".equalsIgnoreCase(code.trim())) {
                return CHINESE_SIMPLIFIED;
            }
            return ENGLISH;
        }
    }

    private static volatile Language currentLanguage = Language.ENGLISH;
    private static volatile ResourceBundle currentBundle = loadBundle(Language.ENGLISH);

    private I18n() {
    }

    public static void init(AppConfig config) {
        setLanguage(config == null ? Language.ENGLISH : Language.fromCode(config.language()));
    }

    public static Language language() {
        return currentLanguage;
    }

    public static void setLanguage(Language language) {
        Language resolved = language == null ? Language.ENGLISH : language;
        currentLanguage = resolved;
        currentBundle = loadBundle(resolved);
        Locale.setDefault(resolved.locale());
    }

    public static String tr(String key) {
        if (key == null) {
            return "";
        }
        try {
            return currentBundle.getString(key);
        } catch (MissingResourceException ignored) {
            try {
                return ResourceBundle.getBundle(BUNDLE_BASE, Locale.ROOT, NO_FALLBACK).getString(key);
            } catch (MissingResourceException ignoredAgain) {
                return key;
            }
        }
    }

    /** Locale of the active language, for date and number formats. */
    public static Locale locale() {
        return currentLanguage.locale();
    }

    /**
     * Localised count such as "3 quizzes". The bundle supplies the forms
     * {@code <base>.one}, {@code .few}, {@code .many} and {@code .other}; each
     * pattern takes the count as {@code %d}. A missing form falls back to the
     * next one, so English needs only {@code one} and {@code other}.
     */
    public static String plural(String base, long count) {
        String form = pluralForm(currentLanguage, count);
        for (String candidate : new String[] {base + "." + form, base + ".other", base + ".many", base}) {
            try {
                return String.format(currentLanguage.locale(), currentBundle.getString(candidate), count);
            } catch (MissingResourceException ignored) {
                // try the next form
            }
        }
        return count + " " + base;
    }

    private static String pluralForm(Language language, long n) {
        if (language == Language.RUSSIAN) {
            long ten = n % 10;
            long hundred = n % 100;
            if (ten == 1 && hundred != 11) return "one";
            if (ten >= 2 && ten <= 4 && (hundred < 12 || hundred > 14)) return "few";
            return "many";
        }
        return n == 1 ? "one" : "other";
    }

    public static String tr(String key, Object... args) {
        String pattern = tr(key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        return String.format(currentLanguage.locale(), pattern, args);
    }

    private static ResourceBundle loadBundle(Language language) {
        Locale target = language == Language.ENGLISH ? Locale.ROOT : language.locale();
        return ResourceBundle.getBundle(BUNDLE_BASE, target, NO_FALLBACK);
    }
}
