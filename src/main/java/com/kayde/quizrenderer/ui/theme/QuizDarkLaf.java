package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatDarkLaf;

/**
 * Dark theme: FlatLaf Dark plus the overrides in {@code QuizDarkLaf.properties}
 * (accent, corner arcs, table chrome).
 *
 * <p>A named subclass rather than a bare {@link FlatDarkLaf} because FlatLaf
 * looks for a properties file named after the look-and-feel class; the file
 * only loads when the class it is named after is the one installed.
 */
public final class QuizDarkLaf extends FlatDarkLaf {

    public static boolean setup() {
        return FlatLafSetup.install(new QuizDarkLaf());
    }
}
