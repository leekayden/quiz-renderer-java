package com.kayde.quizrenderer.ui.theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.UIManager;
import java.awt.Color;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The theme switch installs a real look-and-feel. Both directions must apply,
 * and the palette must follow, because every view asks it for colours.
 */
class ThemeManagerTest {

    @AfterEach
    void backToLight() {
        ThemeManager.applyTheme(false);
    }

    @Test
    void darkThemeInstallsADarkLookAndFeel() {
        ThemeManager.applyTheme(true);

        assertThat(ThemeManager.isDark()).isTrue();
        assertThat(ThemeManager.name()).isEqualTo("Dark");
        assertThat(UIManager.getLookAndFeel().getName()).contains("Dark");
        assertThat(brightness(Palette.background())).isLessThan(0.35);
        assertThat(brightness(Palette.text())).isGreaterThan(0.65);
    }

    @Test
    void lightThemeComesBack() {
        ThemeManager.applyTheme(true);
        ThemeManager.applyTheme(false);

        assertThat(ThemeManager.isDark()).isFalse();
        assertThat(ThemeManager.name()).isEqualTo("Light");
        assertThat(brightness(Palette.background())).isGreaterThan(0.65);
        assertThat(brightness(Palette.text())).isLessThan(0.35);
    }

    @Test
    void applyingTheSameThemeTwiceKeepsItUsable() {
        ThemeManager.applyTheme(true);
        ThemeManager.applyTheme(true);

        assertThat(ThemeManager.isDark()).isTrue();
        assertThat(brightness(Palette.background())).isLessThan(0.35);
    }

    @Test
    void nativeWindowsThemeInstallsSystemLookAndFeel() {
        ThemeManager.applyTheme(ThemeManager.Theme.WINDOWS);

        assertThat(ThemeManager.currentTheme()).isEqualTo(ThemeManager.Theme.WINDOWS);
        assertThat(ThemeManager.isDark()).isFalse();
        assertThat(ThemeManager.name()).isEqualTo("Native Windows");
        assertThat(ThemeManager.usesCustomWindowDecorations()).isFalse();
        assertThat(UIManager.getLookAndFeel().getClass().getName())
                .isEqualTo(UIManager.getSystemLookAndFeelClassName());
    }

    /** Perceived brightness, 0 = black, 1 = white. */
    private static double brightness(Color color) {
        return (0.299 * color.getRed() + 0.587 * color.getGreen() + 0.114 * color.getBlue()) / 255.0;
    }
}
