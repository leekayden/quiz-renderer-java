package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatLaf;

/**
 * Installs one of the app's look-and-feels with its custom defaults source.
 *
 * <p>The source is the package this class lives in: FlatLaf then loads
 * {@code QuizDarkLaf.properties} or {@code QuizLightLaf.properties} from the
 * same package, so every style value stays in one file per theme instead of
 * being scattered through {@code UIManager.put} calls.
 */
final class FlatLafSetup {

    private static boolean registered;

    private FlatLafSetup() {
    }

    static boolean install(FlatLaf laf) {
        if (!registered) {
            FlatLaf.registerCustomDefaultsSource(FlatLafSetup.class.getPackageName());
            registered = true;
        }
        return FlatLaf.setup(laf);
    }
}
