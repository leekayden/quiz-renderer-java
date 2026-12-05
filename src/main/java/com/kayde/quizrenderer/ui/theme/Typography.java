package com.kayde.quizrenderer.ui.theme;

import javax.swing.UIManager;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.InputStream;

/**
 * Named fonts derived from the look-and-feel's label font.
 *
 * <p>Sizes are relative to that font, so the hierarchy survives HiDPI screens
 * and the user's system font-size setting. Views ask for a role, never for a
 * point size.
 *
 * <p>Fixed-width text uses JetBrains Mono — the font an editor such as
 * IntelliJ IDEA ships with — because this app shows prompts, JSON and
 * documentation where character shapes have to be unambiguous. The font is
 * bundled (SIL Open Font License, see {@code fonts/OFL.txt}), so the app keeps
 * the same look on a machine where nothing is installed.
 */
public final class Typography {

    private static final int FALLBACK_SIZE = 13;

    /** Family name of the bundled font, used by CSS rules and tests. */
    public static final String BUNDLED_MONO_FAMILY = "JetBrains Mono";

    private static final String[] BUNDLED_MONO_RESOURCES = {
            "/fonts/JetBrainsMono-Regular.ttf",
            "/fonts/JetBrainsMono-Bold.ttf"
    };

    private static final String monoFamily = resolveMonoFamily();

    private Typography() {
    }

    public static Font base() {
        Font font = UIManager.getFont("Label.font");
        return font != null ? font : new Font(Font.SANS_SERIF, Font.PLAIN, FALLBACK_SIZE);
    }

    /** Page title, e.g. "Quiz library". */
    public static Font title() {
        return derive(base(), Font.BOLD, baseSize() + 7f);
    }

    /** Dialog and card title. */
    public static Font subtitle() {
        return derive(base(), Font.BOLD, baseSize() + 3f);
    }

    /** Section heading inside a page. */
    public static Font heading() {
        return derive(base(), Font.BOLD, baseSize());
    }

    /** Small caps-style group label in the sidebar. */
    public static Font groupLabel() {
        return derive(base(), Font.BOLD, Math.max(9f, baseSize() - 2.5f));
    }

    public static Font body() {
        return base();
    }

    public static Font small() {
        return derive(base(), Font.PLAIN, Math.max(9f, baseSize() - 1.5f));
    }

    public static Font smallBold() {
        return derive(base(), Font.BOLD, Math.max(9f, baseSize() - 1.5f));
    }

    public static Font bold() {
        return derive(base(), Font.BOLD, baseSize());
    }

    /** Fixed-width font for prompts, JSON, timers and scores. */
    public static Font mono(float size) {
        return new Font(monoFamily(), Font.PLAIN, Math.round(size));
    }

    public static Font mono() {
        return mono(baseSize());
    }

    /**
     * Family name a CSS rule can use for fixed-width text ({@code code},
     * {@code pre}). Swing's HTML engine looks the family up by name, so a
     * bundled font has to be registered with the graphics environment first —
     * which {@link #resolveMonoFamily()} does at class load.
     */
    public static String monoFamily() {
        return monoFamily;
    }

    public static Font derive(Font font, int style, float size) {
        return font.deriveFont(style, size);
    }

    private static float baseSize() {
        return base().getSize2D();
    }

    /**
     * JetBrains Mono if it can be had, otherwise the platform's monospaced
     * family. Registration is best-effort: a locked-down JRE, a missing
     * resource or a headless test runner must not stop the window from
     * opening, so every failure falls through to the next choice.
     */
    private static String resolveMonoFamily() {
        String bundled = registerBundledMono();
        if (bundled != null) {
            return bundled;
        }
        String installed = installedFamily(BUNDLED_MONO_FAMILY);
        return installed != null ? installed : Font.MONOSPACED;
    }

    private static String registerBundledMono() {
        String family = null;
        try {
            GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
            for (String resource : BUNDLED_MONO_RESOURCES) {
                try (InputStream in = Typography.class.getResourceAsStream(resource)) {
                    if (in == null) {
                        continue;
                    }
                    Font font = Font.createFont(Font.TRUETYPE_FONT, in);
                    if (environment.registerFont(font)) {
                        family = font.getFamily();
                    }
                }
            }
        } catch (Exception | LinkageError ignored) {
            // Fall through to an installed font or the logical family.
            return null;
        }
        return family;
    }

    private static String installedFamily(String wanted) {
        try {
            for (String family : GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames()) {
                if (family.equalsIgnoreCase(wanted)) {
                    return family;
                }
            }
        } catch (Exception | LinkageError ignored) {
            // Headless or restricted environment: use the logical family.
        }
        return null;
    }
}
