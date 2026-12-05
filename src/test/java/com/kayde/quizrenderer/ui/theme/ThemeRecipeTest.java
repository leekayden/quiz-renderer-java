package com.kayde.quizrenderer.ui.theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.UIManager;
import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The theme lives in two {@code .properties} files beside the look-and-feel
 * classes. FlatLaf only reads a file whose name matches the installed class, so
 * a rename or a move would silently fall back to stock values. These tests
 * state the few values the design depends on.
 */
class ThemeRecipeTest {

    @AfterEach
    void backToLight() {
        ThemeManager.applyTheme(false);
    }

    @Test
    void darkThemeLoadsItsOwnStyleFile() {
        ThemeManager.applyTheme(true);

        assertTrue(UIManager.getLookAndFeel() instanceof QuizDarkLaf,
                "dark theme should install its own look-and-feel subclass");
        assertEquals("#6f9aff", hex(UIManager.getColor("Component.accentColor")));
        assertEquals("8", String.valueOf(UIManager.get("Button.arc")));
        assertEquals("8", String.valueOf(UIManager.get("Table.selectionArc")));
        assertEquals("chevron", UIManager.get("Component.arrowType"));
    }

    @Test
    void lightThemeLoadsItsOwnStyleFile() {
        ThemeManager.applyTheme(false);

        assertTrue(UIManager.getLookAndFeel() instanceof QuizLightLaf,
                "light theme should install its own look-and-feel subclass");
        assertEquals("#3b6cec", hex(UIManager.getColor("Component.accentColor")));
        assertEquals("8", String.valueOf(UIManager.get("Button.arc")));
    }

    @Test
    void lightAndDarkUseTheSameGeometry() {
        ThemeManager.applyTheme(true);
        Object darkArc = UIManager.get("TextComponent.arc");
        Object darkHeader = UIManager.get("TableHeader.height");

        ThemeManager.applyTheme(false);
        assertEquals(darkArc, UIManager.get("TextComponent.arc"),
                "corner radius should not change with the theme");
        assertEquals(darkHeader, UIManager.get("TableHeader.height"),
                "table header height should not change with the theme");
    }

    private static String hex(Color colour) {
        return String.format("#%06x", colour.getRGB() & 0xFFFFFF);
    }
}
