package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.util.ColorFunctions;
import javax.swing.UIManager;
import java.awt.Color;

/**
 * Semantic colours resolved from the current look-and-feel.
 *
 * <p>Views never pick raw hex values or {@code UIManager} keys: they ask for a
 * role (border, muted text, success…) and get a colour that is correct for the
 * active theme. Nothing is cached, so switching between light and dark at
 * runtime keeps repaints honest.
 */
public final class Palette {

    /** Key used for semantic values installed by {@link ThemeManager}. */
    public static final String SUCCESS_KEY = "QuizRenderer.success";
    public static final String DANGER_KEY = "QuizRenderer.danger";
    public static final String WARNING_KEY = "QuizRenderer.warning";

    private Palette() {
    }

    /** Window background behind pages and cards. */
    public static Color background() {
        return first("Panel.background", "control", Color.WHITE);
    }

    /** Raised surface (cards, table headers). */
    public static Color surface() {
        return first("Control.background", "Panel.background", Color.WHITE);
    }

    /** Hairline used for cards, table borders and separators. */
    public static Color border() {
        return first("Component.borderColor", "Separator.foreground",
                "controlShadow", Color.GRAY);
    }

    /** Stronger divider for section rules. */
    public static Color divider() {
        return first("Separator.foreground", "Component.borderColor", Color.GRAY);
    }

    public static Color text() {
        return first("Label.foreground", "text", Color.BLACK);
    }

    /** Secondary text: hints, summaries, metadata. */
    public static Color mutedText() {
        return first("Label.disabledForeground", "Label.disabledText", Color.GRAY);
    }

    public static Color accent() {
        return first("Component.accentColor", "textHighlight", new Color(0x3B6CEC));
    }

    public static Color selection() {
        return first("Table.selectionBackground", "textHighlight", new Color(0xCCE8FF));
    }

    public static Color success() {
        return first(SUCCESS_KEY, new Color(0x16803C));
    }

    public static Color danger() {
        return first(DANGER_KEY, new Color(0xB42318));
    }

    public static Color warning() {
        return first(WARNING_KEY, new Color(0xB54708));
    }

    /**
     * Row hover wash. FlatLaf's tint blends towards white in a dark theme and
     * towards black in a light one, so the same call reads right in both.
     */
    public static Color hover() {
        return ThemeManager.isDark()
                ? ColorFunctions.tint(surface(), 0.06f)
                : ColorFunctions.shade(surface(), 0.06f);
    }
    /** Blend {@code color} towards the background (0 = unchanged). */
    public static Color tint(Color color, float amount) {
        Color base = background();
        float ratio = Math.max(0f, Math.min(1f, amount));
        return new Color(
                Math.round(color.getRed() + (base.getRed() - color.getRed()) * ratio),
                Math.round(color.getGreen() + (base.getGreen() - color.getGreen()) * ratio),
                Math.round(color.getBlue() + (base.getBlue() - color.getBlue()) * ratio));
    }

    private static Color first(String key, Color fallback) {
        Color color = UIManager.getColor(key);
        return color != null ? color : fallback;
    }

    private static Color first(String key, String fallbackKey, Color fallback) {
        Color color = UIManager.getColor(key);
        if (color == null && fallbackKey != null) color = UIManager.getColor(fallbackKey);
        return color != null ? color : fallback;
    }

    private static Color first(String key, String fallbackKey, String secondFallbackKey,
                               Color fallback) {
        Color color = UIManager.getColor(key);
        if (color == null) color = UIManager.getColor(fallbackKey);
        if (color == null) color = UIManager.getColor(secondFallbackKey);
        return color != null ? color : fallback;
    }
}
