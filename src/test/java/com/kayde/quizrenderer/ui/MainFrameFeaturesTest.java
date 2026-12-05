package com.kayde.quizrenderer.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.shell.Sidebar;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.SettingsDialog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class MainFrameFeaturesTest {

    @AfterEach
    void cleanup() {
        I18n.setLanguage(I18n.Language.ENGLISH);
        ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
    }

    @Test
    void documentationViewIsRemovedAndPrimaryButtonsUseDefaultBorders() {
        List<String> viewNames = Arrays.stream(View.values()).map(Enum::name).toList();
        assertThat(viewNames).doesNotContain("DOCS");

        JButton primary = Buttons.primary("Save", () -> { });
        assertThat(primary.getClientProperty("JButton.buttonType")).isNull();
    }

    @Test
    void sidebarOmitsDesktopClientSubtextAndMenusMatchSpecification() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());

        AtomicReference<MainFrame> frameRef = new AtomicReference<>();
        AtomicReference<AppContext> ctxRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
                AppConfig config = AppConfig.load();
                AppContext ctx = AppContext.init(config);
                ctx.setUser(new SessionUser("u1", "Test User", "test@example.com", "USER"));
                MainFrame frame = new MainFrame(ctx);
                ctxRef.set(ctx);
                frameRef.set(frame);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        MainFrame frame = frameRef.get();
        try {
            List<String> labelTexts = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> {
                collectLabelTexts(frame.getContentPane(), labelTexts);
            });
            assertThat(labelTexts).contains("Quiz Renderer", "Test User");
            assertThat(labelTexts).doesNotContain("Desktop client");

            Sidebar sidebar = findFirst(frame.getContentPane(), Sidebar.class);
            assertThat(sidebar).isNotNull();
            JToolBar footerToolbar = findFirst(sidebar, JToolBar.class);
            assertThat(footerToolbar).isNotNull();
            JToggleButton accountToggle = sidebar.buttonFor(View.ACCOUNT);
            assertThat(accountToggle).isNotNull();
            assertThat(accountToggle.getClass()).isEqualTo(JToggleButton.class);
            assertThat(accountToggle.getClientProperty(FlatClientProperties.BUTTON_TYPE))
                    .isEqualTo(FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);

            JMenuBar menuBar = frame.getJMenuBar();
            assertThat(menuBar.getMenuCount()).isEqualTo(3);
            JMenu fileMenu = menuBar.getMenu(0);
            assertThat(fileMenu.getText()).isEqualTo("File");
            assertThat(menuItemTexts(fileMenu)).contains("Settings…");

            JMenu helpMenu = menuBar.getMenu(2);
            assertThat(helpMenu.getText()).isEqualTo("Help");
            assertThat(menuItemTexts(helpMenu)).doesNotContain("Documentation");

            // Settings opens as a modal dialog without navigating away from the current view.
            View viewBeforeSettings = frame.currentView();
            SwingUtilities.invokeAndWait(() -> {
                SettingsDialog dialog = SettingsDialog.create(frame, ctxRef.get(), frame);
                try {
                    assertThat(dialog.getModalityType()).isEqualTo(Dialog.ModalityType.APPLICATION_MODAL);
                    assertThat(dialog.selectedCategory()).isEqualTo(SettingsDialog.Category.GENERAL);
                } finally {
                    dialog.dispose();
                }
            });
            assertThat(frame.currentView()).isEqualTo(viewBeforeSettings);
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    @Test
    void onlyQuizzesHasAShortcutAndItIsCtrl0() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());

        AtomicReference<MainFrame> frameRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
                AppContext ctx = AppContext.init(AppConfig.load());
                ctx.setUser(new SessionUser("u1", "Test User", "test@example.com", "USER"));
                frameRef.set(new MainFrame(ctx));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        MainFrame frame = frameRef.get();
        try {
            JMenu viewMenu = frame.getJMenuBar().getMenu(1);
            assertThat(viewMenu.getText()).isEqualTo("View");
            Set<String> destinations = Arrays.stream(View.values())
                    .map(View::label)
                    .collect(Collectors.toSet());
            for (Component item : viewMenu.getMenuComponents()) {
                if (!(item instanceof JMenuItem menuItem) || !destinations.contains(menuItem.getText())) {
                    continue;
                }
                KeyStroke accelerator = menuItem.getAccelerator();
                if (View.QUIZZES.label().equals(menuItem.getText())) {
                    assertThat(accelerator).isEqualTo(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK));
                } else {
                    assertThat(accelerator)
                            .as("shortcut on %s", menuItem.getText())
                            .isNull();
                }
            }

            Sidebar sidebar = findFirst(frame.getContentPane(), Sidebar.class);
            assertThat(sidebar.buttonFor(View.QUIZZES).getToolTipText())
                    .isEqualTo("Quizzes (Ctrl+0)");
            assertThat(sidebar.buttonFor(View.DASHBOARD).getToolTipText()).isEqualTo("Dashboard");
        } finally {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    @Test
    void startupViewConfigurationRespectsPermissionsAndFallsBackGracefully() throws Exception {
        AppConfig config = AppConfig.load();
        String previousStartup = config.startupView();
        try {
            AppContext userCtx = AppContext.init(config);
            userCtx.setUser(new SessionUser("u1", "User", "u@example.com", "USER"));
            config.setStartupView(View.QUIZZES.name());

            assumeFalse(GraphicsEnvironment.isHeadless());
            AtomicReference<MainFrame> frameRef = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> frameRef.set(new MainFrame(userCtx)));
            try {
                assertThat(frameRef.get().currentView()).isEqualTo(View.QUIZZES);
                // Admin-only view falls back to Dashboard for non-admin user.
                config.setStartupView(View.ADMIN_USERS.name());
                assertThat(frameRef.get().resolveStartupView()).isEqualTo(View.DASHBOARD);
            } finally {
                SwingUtilities.invokeAndWait(() -> frameRef.get().dispose());
            }
        } finally {
            config.setStartupView(previousStartup);
        }
    }

    private static List<String> menuItemTexts(JMenu menu) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item != null) {
                items.add(item.getText());
            }
        }
        return items;
    }

    private static void collectLabelTexts(Container container, List<String> out) {
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel label) {
                out.add(label.getText());
            }
            if (child instanceof Container nested) {
                collectLabelTexts(nested, out);
            }
        }
    }

    private static <T extends Component> T findFirst(Container container, Class<T> type) {
        for (Component child : container.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container nested) {
                T found = findFirst(nested, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
