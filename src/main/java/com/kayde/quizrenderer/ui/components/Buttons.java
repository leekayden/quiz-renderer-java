package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import java.awt.Cursor;
import java.awt.event.ActionListener;
import java.util.function.Consumer;

/**
 * Button factory.
 *
 * <p>Three visual roles, matching what a desktop app needs: a primary action
 * (the plain, high-emphasis button that Enter triggers), secondary actions
 * (toolbar and dialog buttons) and flat/link actions for inline navigation.
 * FlatLaf paints the focus ring and default-button emphasis, so no custom
 * painting is needed here.
 */
public final class Buttons {

    private Buttons() {
    }

    /** The action the user is most likely to take. Also make it the default. */
    public static JButton primary(String text, Runnable action) {
        return secondary(text, action);
    }

    public static JButton secondary(String text, Runnable action) {
        JButton button = new JButton(text);
        if (action != null) {
            button.addActionListener(e -> action.run());
        }
        return button;
    }

    /** Borderless button for toolbars and card headers. */
    public static JButton flat(String text, Runnable action) {
        JButton button = secondary(text, action);
        // FlatLaf's "borderless" style: no border or fill until hover.
        button.putClientProperty("JButton.buttonType", "borderless");
        return button;
    }

    /** Borderless, accent-coloured button that reads as a link. */
    public static JButton link(String text, Runnable action) {
        JButton button = flat(text, action);
        button.setForeground(Palette.accent());
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(true);
        return button;
    }

    /** Smaller link for section headers ("View all"). */
    public static JButton compactLink(String text, Runnable action) {
        JButton button = link(text, action);
        button.setFont(Typography.small());
        return button;
    }

    /** Back navigation: left-aligned link with a leading arrow drawn by the font. */
    public static JButton back(String text, Runnable action) {
        JButton button = link(text, action);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        return button;
    }

    public static JToggleButton toggle(String text, boolean selected, Consumer<Boolean> onChange) {
        JToggleButton toggle = new JToggleButton(text, selected);
        toggle.putClientProperty("JButton.buttonType", "borderless");
        toggle.setHorizontalAlignment(SwingConstants.LEFT);
        if (onChange != null) {
            toggle.addActionListener(e -> onChange.accept(toggle.isSelected()));
        }
        return toggle;
    }

    /** Sets the default button without failing on headless test roots. */
    public static void makeDefault(JRootPane root, JButton button) {
        if (root != null) {
            root.setDefaultButton(button);
        }
    }

    /** Adds an action listener only when the action exists. */
    public static void onClick(AbstractButton button, Runnable action) {
        if (button != null && action != null) {
            button.addActionListener(e -> action.run());
        }
    }

    /** Accessible name/description in one line, for keyboard and screen readers. */
    public static <T extends JComponent> T describe(T component, String name, String description) {
        component.getAccessibleContext().setAccessibleName(name);
        component.getAccessibleContext().setAccessibleDescription(description);
        return component;
    }

    /** Convenience for tests and small cases where only a listener is needed. */
    public static ActionListener listener(Runnable action) {
        return e -> action.run();
    }
}
