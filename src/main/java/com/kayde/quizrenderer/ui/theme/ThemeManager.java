package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.kayde.quizrenderer.core.config.AppConfig;

import javax.swing.*;
import java.awt.*;

/**
 * Plain FlatLaf light/dark theming with a Swing-native feel. The choice
 * persists through AppConfig (theme=light|dark).
 */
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
        FlatLaf laf = dark ? new FlatDarkLaf() : new FlatLightLaf();
        FlatLaf.setup(laf);
        // Re-paint open windows (FlatLaf handles updating UI delegates).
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
        return c != null ? c : new Color(0x3B6CEC);
    }

    public static Color success() {
        Color c = UIManager.getColor("Actions.Green");
        return c != null ? c : new Color(0x16A34A);
    }

    public static Color danger() {
        Color c = UIManager.getColor("Actions.Red");
        return c != null ? c : new Color(0xDC2626);
    }

    public static Color warning() {
        return new Color(0xD97706);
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
