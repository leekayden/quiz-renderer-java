package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.kayde.quizrenderer.core.config.AppConfig;

import javax.swing.*;
import java.awt.*;

/**
 * Skin management mirroring the web app's two skins. "default" maps to
 * FlatLaf Light/Dark (with a dark toggle); "radar" is the VATSIM skin.
 * The choice persists through AppConfig (web parity: localStorage key).
 */
public final class ThemeManager {

    public enum Skin { DEFAULT, RADAR }

    private static boolean defaultDark = false;
    private static Skin skin = Skin.DEFAULT;

    private ThemeManager() {}

    public static void applyFromConfig(AppConfig config) {
        skin = AppConfig.THEME_RADAR.equals(config.theme()) ? Skin.RADAR : Skin.DEFAULT;
        defaultDark = "true".equals(config.get("theme.dark", "false"));
        apply();
    }

    public static Skin currentSkin() {
        return skin;
    }

    public static boolean isDark() {
        return skin == Skin.RADAR || (skin == Skin.DEFAULT && defaultDark);
    }

    public static void setSkin(Skin newSkin, AppConfig config) {
        skin = newSkin;
        config.setTheme(newSkin == Skin.RADAR ? AppConfig.THEME_RADAR : AppConfig.THEME_DEFAULT);
        config.persist();
        apply();
    }

    public static void toggleDefaultDark(AppConfig config) {
        defaultDark = !defaultDark;
        config.set("theme.dark", String.valueOf(defaultDark));
        config.persist();
        apply();
    }

    private static void apply() {
        FlatLaf laf = switch (skin) {
            case RADAR -> new RadarTheme();
            case DEFAULT -> defaultDark ? new FlatDarkLaf() : new FlatLightLaf();
        };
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

    /** Semantic colors derived from the current skin, for custom painting. */
    public static Color accent() {
        return UIManager.getColor("Component.accentColor") != null
                ? UIManager.getColor("Component.accentColor")
                : new Color(0x3B6CEC);
    }

    public static Color success() {
        return UIManager.getColor("Actions.Green") != null
                ? UIManager.getColor("Actions.Green")
                : new Color(0x16A34A);
    }

    public static Color danger() {
        return UIManager.getColor("Actions.Red") != null
                ? UIManager.getColor("Actions.Red")
                : new Color(0xDC2626);
    }

    public static Color warning() {
        return new Color(0xD97706);
    }

    public static Color mutedFg() {
        Color c = UIManager.getColor("Label.disabledForeground");
        if (c == null) c = UIManager.getColor("Label.disabledText");
        return c != null ? c : Color.GRAY;
    }

    /** Monospaced font for timers/scores — part of the Radar HUD feel. */
    public static Font mono(Font base, float size) {
        return new Font(Font.MONOSPACED, base.getStyle(), Math.round(size));
    }
}
