package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatLightLaf;

/**
 * Light theme: FlatLaf Light plus the overrides in
 * {@code QuizLightLaf.properties}. Same recipe as the dark theme, with an
 * accent that carries contrast on white.
 */
public final class QuizLightLaf extends FlatLightLaf {

    public static boolean setup() {
        return FlatLafSetup.install(new QuizLightLaf());
    }
}
