package com.kayde.quizrenderer.ui.theme;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The app asks for {@link Typography#mono(float)} for prompts, JSON and the
 * documentation. That has to be a real fixed-width face: if the bundled font
 * fails to register, a proportional fallback would quietly ruin column
 * alignment.
 */
class TypographyTest {

    @Test
    void theMonoRoleIsFixedWidth() {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setFont(Typography.mono(12f));
            int narrow = graphics.getFontMetrics().charWidth('i');
            int wide = graphics.getFontMetrics().charWidth('W');
            assertThat(narrow).isEqualTo(wide);
            assertThat(narrow).isGreaterThan(0);
        } finally {
            graphics.dispose();
        }
    }

    @Test
    void theMonoFamilyCanBeUsedInCssRules() {
        String family = Typography.monoFamily();
        assertThat(family).isNotBlank();
        Font font = new Font(family, Font.PLAIN, 12);
        assertThat(font.getFamily()).isEqualToIgnoringCase(family);
    }
}
