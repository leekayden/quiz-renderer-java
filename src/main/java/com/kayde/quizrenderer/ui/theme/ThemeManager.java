package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatLaf;
import com.kayde.quizrenderer.core.config.AppConfig;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.UIManager;
import java.awt.Color;

/**
 * Installs and switches the application look-and-feel.
 *
 * <p>Supports FlatLaf Light, FlatLaf Dark, and the native OS (Windows)
 * look-and-feel. Semantic colours and a few global defaults are registered
 * here once; everything else asks {@link Palette} and {@link Typography}.
 */
public final class ThemeManager {

    public enum Theme {
        LIGHT(AppConfig.THEME_LIGHT, "Light"),
        DARK(AppConfig.THEME_DARK, "Dark"),
        WINDOWS(AppConfig.THEME_WINDOWS, "Native Windows");

        private final String configKey;
        private final String label;

        Theme(String configKey, String label) {
            this.configKey = configKey;
            this.label = label;
        }

        public String configKey() {
            return configKey;
        }

        public String label() {
            return label;
        }

        public static Theme fromConfig(String value) {
            if (AppConfig.THEME_DARK.equalsIgnoreCase(value)) {
                return DARK;
            }
            if (AppConfig.THEME_WINDOWS.equalsIgnoreCase(value)) {
                return WINDOWS;
            }
            return LIGHT;
        }
    }

    private static Theme currentTheme = Theme.LIGHT;

    private ThemeManager() {
    }

    /** Applies the theme saved in the configuration. */
    public static void install(AppConfig config) {
        currentTheme = Theme.fromConfig(config.theme());
        apply();
    }

    public static Theme currentTheme() {
        return currentTheme;
    }

    public static boolean isDark() {
        return currentTheme == Theme.DARK;
    }

    public static boolean usesCustomWindowDecorations() {
        return currentTheme != Theme.WINDOWS;
    }

    public static String name() {
        return currentTheme.label();
    }

    /**
     * Switches between light and dark FlatLaf themes, persists the choice, and
     * repaints open windows.
     */
    public static void setDark(boolean value, AppConfig config) {
        setTheme(value ? Theme.DARK : Theme.LIGHT, config);
    }

    public static void setTheme(Theme theme, AppConfig config) {
        if (theme == null || currentTheme == theme) {
            return;
        }
        applyTheme(theme);
        if (config != null) {
            config.setTheme(theme.configKey());
        }
    }

    /**
     * Applies a theme without reading or writing configuration, and leaves the
     * previous theme in place when the new one cannot be installed.
     */
    public static void applyTheme(boolean darkTheme) {
        applyTheme(darkTheme ? Theme.DARK : Theme.LIGHT);
    }

    public static void applyTheme(Theme theme) {
        if (theme == null) {
            theme = Theme.LIGHT;
        }
        if (currentTheme == theme) {
            apply();
            return;
        }
        Theme previous = currentTheme;
        currentTheme = theme;
        try {
            apply();
        } catch (RuntimeException failure) {
            currentTheme = previous;
            apply();
            throw failure;
        }
    }

    private static void apply() {
        boolean customDecorations = currentTheme != Theme.WINDOWS;
        JFrame.setDefaultLookAndFeelDecorated(customDecorations);
        JDialog.setDefaultLookAndFeelDecorated(customDecorations);

        switch (currentTheme) {
            case DARK -> {
                if (!QuizDarkLaf.setup()) {
                    throw new IllegalStateException("Could not install the FlatLaf Dark look-and-feel");
                }
            }
            case LIGHT -> {
                if (!QuizLightLaf.setup()) {
                    throw new IllegalStateException("Could not install the FlatLaf Light look-and-feel");
                }
            }
            case WINDOWS -> {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                } catch (Exception e) {
                    throw new IllegalStateException("Could not install the native look-and-feel", e);
                }
            }
        }
        installDefaults();
        FlatLaf.updateUI();
    }

    private static void installDefaults() {
        boolean dark = currentTheme == Theme.DARK;
        UIManager.put(Palette.SUCCESS_KEY, dark ? new Color(0x4ADE80) : new Color(0x16803C));
        UIManager.put(Palette.DANGER_KEY, dark ? new Color(0xF87171) : new Color(0xB42318));
        UIManager.put(Palette.WARNING_KEY, dark ? new Color(0xFBBF24) : new Color(0xB54708));

        UIManager.put("Table.rowHeight", rowHeight());
        UIManager.put("Table.showHorizontalLines", false);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("Table.intercellSpacing", new java.awt.Dimension(0, 1));
        UIManager.put("Table.selectionInactiveBackground",
                UIManager.getColor("Table.selectionBackground"));

        UIManager.put("ScrollPane.smoothScrolling", true);
    }

    private static int rowHeight() {
        return Math.round(Typography.base().getSize2D() + 16f);
    }
}
