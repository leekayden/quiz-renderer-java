package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;

import javax.swing.JLabel;
import javax.swing.SwingConstants;
import java.awt.Font;

/**
 * Label factory for the typographic roles used across the app.
 *
 * <p>Replaces scattered {@code deriveFont(...)} calls so a size or weight
 * decision lives in {@link Typography}, not in thirty views.
 */
public final class Labels {

    private Labels() {
    }

    /** Page title. */
    public static JLabel title(String text) {
        return of(text, Typography.title(), null);
    }

    /** Dialog or card title. */
    public static JLabel subtitle(String text) {
        return of(text, Typography.subtitle(), null);
    }

    /** Section heading. */
    public static JLabel heading(String text) {
        return of(text, Typography.heading(), null);
    }

    /** Section heading rendered in the muted colour. */
    public static JLabel section(String text) {
        return of(text, Typography.heading(), Palette.mutedText());
    }

    /** Explanatory line under a title. */
    public static JLabel description(String text) {
        return of(text, Typography.small(), Palette.mutedText());
    }

    public static JLabel body(String text) {
        return of(text, Typography.body(), null);
    }

    public static JLabel bold(String text) {
        return of(text, Typography.bold(), null);
    }

    public static JLabel small(String text) {
        return of(text, Typography.small(), Palette.mutedText());
    }

    public static JLabel muted(String text) {
        return of(text, Typography.body(), Palette.mutedText());
    }

    /** Right-aligned variant of {@link #muted(String)}. */
    public static JLabel mutedRight(String text) {
        JLabel label = muted(text);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        return label;
    }

    public static JLabel of(String text, Font font, java.awt.Color color) {
        JLabel label = new JLabel(text == null ? "" : text);
        label.setFont(font);
        if (color != null) {
            label.setForeground(color);
        }
        return label;
    }

    /** "3 quizzes", "1 quiz". */
    public static String plural(long count, String singular, String plural) {
        return count + " " + (count == 1 ? singular : plural);
    }
}
