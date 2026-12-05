package com.kayde.quizrenderer.ui.components;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.Icon;
import java.awt.Color;

/**
 * The app's icon set: one hand-drawn SVG per symbol, stroked with
 * {@code currentColor} so FlatLaf recolours it for the active theme.
 *
 * <p>Sizes come from the role, never from the call site: navigation rows use
 * {@link #nav(String)}, inline hints {@link #small(String)}. Icons that carry
 * meaning in a coloured context take an explicit colour instead, because the
 * look-and-feel's own icon grey is too faint next to full-strength text.
 */
public final class Icons {

    private static final String PACKAGE = "com/kayde/quizrenderer/ui/icons/";
    private static final int NAV_SIZE = 18;
    private static final int SMALL_SIZE = 16;

    private Icons() {
    }

    /** Sidebar destination icon in the look-and-feel's icon colour. */
    public static Icon nav(String name) {
        return of(name, NAV_SIZE);
    }

    /** Sidebar destination icon painted in one colour. */
    public static Icon nav(String name, Color colour) {
        return tinted(name, NAV_SIZE, colour);
    }

    /** Inline icon next to a label or in a small button. */
    public static Icon small(String name) {
        return of(name, SMALL_SIZE);
    }

    public static Icon small(String name, Color colour) {
        return tinted(name, SMALL_SIZE, colour);
    }

    public static Icon of(String name, int size) {
        return new FlatSVGIcon(PACKAGE + name + ".svg", size, size);
    }

    /**
     * The SVG strokes say {@code currentColor}; the look-and-feel resolves that
     * to its own icon grey, so the colour is supplied here instead. A filter
     * that answers every input with the same colour flattens the drawing to one
     * solid tint, which is what a stroked icon wants.
     */
    private static Icon tinted(String name, int size, Color colour) {
        FlatSVGIcon svg = new FlatSVGIcon(PACKAGE + name + ".svg", size, size);
        svg.setColorFilter(new FlatSVGIcon.ColorFilter(ignored -> colour));
        return svg;
    }
}
