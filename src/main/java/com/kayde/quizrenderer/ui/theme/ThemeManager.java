package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatDarkLaf;
import com.kayde.quizrenderer.core.config.AppConfig;

import javax.swing.*;
import java.awt.*;

/** Uses the operating-system look-and-feel by default; FlatLaf remains optional for dark mode. */
public final class ThemeManager {

    private static boolean dark = false;

    private ThemeManager() {}

    public static void applyFromConfig(AppConfig config) {
        dark = AppConfig.THEME_DARK.equals(config.theme());
        apply();
    }

    public static boolean isDark() {
        return dark;
    }

    public static void setDark(boolean value, AppConfig config) {
        dark = value;
        config.setTheme(value ? AppConfig.THEME_DARK : AppConfig.THEME_LIGHT);
        config.persist();
        apply();
    }

    private static void apply() {
        try {
            if (dark) {
                FlatDarkLaf.setup();
            } else {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            }
        } catch (ClassNotFoundException | InstantiationException | IllegalAccessException
                 | UnsupportedLookAndFeelException e) {
            throw new IllegalStateException("Could not initialize the application look and feel", e);
        }

        Color border = UIManager.getColor("Separator.foreground");
        if (border == null) border = UIManager.getColor("controlShadow");
        if (border == null) border = UIManager.getColor("Panel.background");
        if (border != null) UIManager.put("Component.borderColor", border);
        UIManager.put("QuizRenderer.success",
                dark ? new Color(0x4ADE80) : new Color(0x16803C));
        UIManager.put("QuizRenderer.danger",
                dark ? new Color(0xF87171) : new Color(0xB42318));
        UIManager.put("QuizRenderer.warning",
                dark ? new Color(0xFBBF24) : new Color(0xB54708));

        for (Window w : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(w);
            if (w instanceof JDialog || w instanceof JFrame) {
                w.revalidate();
                w.repaint();
            }
        }
    }

    /** Semantic colors for custom painting, derived from the current theme. */
    public static Color accent() {
        Color c = UIManager.getColor("Component.accentColor");
        if (c == null) c = UIManager.getColor("textHighlight");
        return c != null ? c : new Color(0x3B6CEC);
    }

    public static Color success() {
        Color c = UIManager.getColor("QuizRenderer.success");
        return c != null ? c : new Color(0x16A34A);
    }

    public static Color danger() {
        Color c = UIManager.getColor("QuizRenderer.danger");
        return c != null ? c : new Color(0xDC2626);
    }

    public static Color warning() {
        Color c = UIManager.getColor("QuizRenderer.warning");
        return c != null ? c : new Color(0xD97706);
    }

    public static Color mutedFg() {
        Color c = UIManager.getColor("Label.disabledForeground");
        if (c == null) c = UIManager.getColor("Label.disabledText");
        return c != null ? c : Color.GRAY;
    }

    /** Monospaced font for timers/scores. */
    public static Font mono(Font base, float size) {
        return new Font(Font.MONOSPACED, base.getStyle(), Math.round(size));
    }
}
