package com.kayde.quizrenderer.ui.shell;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.theme.ThemeManager;

import javax.swing.Action;
import javax.swing.ButtonGroup;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The window menu bar: File, View and Help.
 *
 * <p>Every entry is a bound {@link Action}, so the label, shortcut and enabled
 * state come from the action rather than being duplicated here.
 */
public final class AppMenuBar {

    private AppMenuBar() {
    }

    public static JMenuBar build(Map<View, Action> navigation,
                                 Action newQuiz,
                                 Action settings,
                                 Action signOut,
                                 Action exit,
                                 Consumer<ThemeManager.Theme> onThemeSelect,
                                 Action refreshAction,
                                 Action update,
                                 Action about) {
        JMenuBar bar = new JMenuBar();
        bar.add(fileMenu(newQuiz, settings, signOut, exit));
        bar.add(viewMenu(navigation, onThemeSelect, refreshAction));
        bar.add(helpMenu(update, about));
        return bar;
    }

    private static JMenu fileMenu(Action newQuiz, Action settings, Action signOut, Action exit) {
        JMenu file = new JMenu(I18n.tr("menu.file"));
        file.setMnemonic(KeyEvent.VK_F);

        if (newQuiz != null) {
            file.add(menuItem(newQuiz, KeyEvent.VK_N));
            file.addSeparator();
        }
        if (settings != null) {
            file.add(menuItem(settings, KeyEvent.VK_E));
            file.addSeparator();
        }
        if (signOut != null) {
            file.add(menuItem(signOut, KeyEvent.VK_S));
            file.addSeparator();
        }
        file.add(menuItem(exit, KeyEvent.VK_X));
        return file;
    }

    private static JMenu viewMenu(Map<View, Action> navigation,
                                  Consumer<ThemeManager.Theme> onThemeSelect,
                                  Action refreshAction) {
        JMenu view = new JMenu(I18n.tr("menu.view"));
        view.setMnemonic(KeyEvent.VK_V);

        View.Section section = null;
        for (View destination : View.values()) {
            Action action = navigation.get(destination);
            if (action == null) {
                continue;
            }
            if (section != null && destination.section() != section) {
                view.addSeparator();
            }
            section = destination.section();
            view.add(menuItem(action, 0));
        }

        view.addSeparator();
        if (refreshAction != null) {
            view.add(menuItem(refreshAction, KeyEvent.VK_R));
        }
        if (onThemeSelect != null) {
            JMenu themeMenu = new JMenu(I18n.tr("menu.view.theme"));
            ButtonGroup group = new ButtonGroup();
            ThemeManager.Theme active = ThemeManager.currentTheme();
            addThemeOption(themeMenu, group, I18n.tr("settings.theme.light"),
                    ThemeManager.Theme.LIGHT, active == ThemeManager.Theme.LIGHT, onThemeSelect);
            addThemeOption(themeMenu, group, I18n.tr("settings.theme.dark"),
                    ThemeManager.Theme.DARK, active == ThemeManager.Theme.DARK, onThemeSelect);
            addThemeOption(themeMenu, group, I18n.tr("settings.theme.windows"),
                    ThemeManager.Theme.WINDOWS, active == ThemeManager.Theme.WINDOWS, onThemeSelect);
            view.add(themeMenu);
        }
        return view;
    }

    private static void addThemeOption(JMenu parent, ButtonGroup group, String label,
                                       ThemeManager.Theme theme, boolean selected,
                                       Consumer<ThemeManager.Theme> onThemeSelect) {
        JRadioButtonMenuItem item = new JRadioButtonMenuItem(label, selected);
        item.addActionListener(e -> onThemeSelect.accept(theme));
        group.add(item);
        parent.add(item);
    }

    private static JMenu helpMenu(Action update, Action about) {
        JMenu help = new JMenu(I18n.tr("menu.help"));
        help.setMnemonic(KeyEvent.VK_H);
        if (update != null) {
            help.add(menuItem(update, KeyEvent.VK_U));
        }
        if (about != null) {
            help.add(menuItem(about, KeyEvent.VK_A));
        }
        return help;
    }

    private static JMenuItem menuItem(Action action, int mnemonic) {
        JMenuItem item = new JMenuItem(action);
        if (mnemonic != 0) {
            item.setMnemonic(mnemonic);
        }
        if (item.getAccelerator() == null
                && action.getValue(Action.ACCELERATOR_KEY) instanceof KeyStroke stroke) {
            item.setAccelerator(stroke);
        }
        return item;
    }
}
