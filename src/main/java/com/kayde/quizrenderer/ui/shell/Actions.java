package com.kayde.quizrenderer.ui.shell;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.KeyStroke;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

/**
 * Swing {@link Action} factories.
 *
 * <p>One action object can drive a menu item, a toolbar button, a toggle in
 * the sidebar and a keyboard shortcut — and Swing keeps their labels and
 * selected states in sync automatically. That replaces the previous habit of
 * wiring the same behaviour three times with anonymous listeners.
 */
public final class Actions {

    public static final int MENU_MODIFIER = InputEvent.CTRL_DOWN_MASK;

    private Actions() {
    }

    public static Action of(String name, Runnable body) {
        return new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent e) {
                body.run();
            }
        };
    }

    public static Action of(String name, String description, Runnable body) {
        Action action = of(name, body);
        action.putValue(Action.SHORT_DESCRIPTION, description);
        return action;
    }

    public static Action of(String name, int keyCode, int modifiers, String description,
                            Runnable body) {
        Action action = of(name, description, body);
        action.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(keyCode, modifiers));
        return action;
    }

    public static Action onCtrl(String name, int keyCode, String description, Runnable body) {
        return of(name, keyCode, MENU_MODIFIER, description, body);
    }

    /**
     * Checkbox-style action backed by {@link Action#SELECTED_KEY}.
     *
     * <p>When the action is bound to a check box (menu item, toggle button or
     * plain check box), Swing flips that control's selection and copies the new
     * state into {@code SELECTED_KEY} <em>before</em> this action runs. The key
     * then already holds the state the user asked for. (The first version
     * inverted it regardless, so a click on "Dark theme" asked for light again
     * and the theme could never be switched on.)
     */
    public static Action toggle(String name, boolean selected, Consumer<Boolean> onChange) {
        Action action = new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent e) {
                boolean next;
                if (e.getSource() instanceof AbstractButton button && button.getAction() == this) {
                    next = button.isSelected();
                } else {
                    next = !Boolean.TRUE.equals(getValue(SELECTED_KEY));
                }
                putValue(SELECTED_KEY, next);
                onChange.accept(next);
            }
        };
        action.putValue(Action.SELECTED_KEY, selected);
        return action;
    }

    public static JCheckBoxMenuItem checkBox(Action action) {
        return new JCheckBoxMenuItem(action);
    }

    public static void setSelected(Action action, boolean selected) {
        action.putValue(Action.SELECTED_KEY, selected);
    }

    /** Key code for Ctrl+1 … Ctrl+9, used for navigation shortcuts. */
    public static int digit(int oneToNine) {
        return KeyEvent.VK_0 + Math.max(1, Math.min(9, oneToNine));
    }
}
