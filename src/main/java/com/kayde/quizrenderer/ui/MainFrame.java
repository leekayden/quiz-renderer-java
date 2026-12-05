package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Actions;
import com.kayde.quizrenderer.ui.shell.AppMenuBar;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.Sidebar;
import com.kayde.quizrenderer.ui.shell.StatusBar;
import com.kayde.quizrenderer.ui.shell.UpdateController;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.shell.WindowState;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.AccountView;
import com.kayde.quizrenderer.ui.views.AttemptReviewView;
import com.kayde.quizrenderer.ui.views.DashboardView;
import com.kayde.quizrenderer.ui.views.GeneratorView;
import com.kayde.quizrenderer.ui.views.GroupsView;
import com.kayde.quizrenderer.ui.views.QuizDetailView;
import com.kayde.quizrenderer.ui.views.QuizEditorDialog;
import com.kayde.quizrenderer.ui.views.QuizzesView;
import com.kayde.quizrenderer.ui.views.SettingsDialog;
import com.kayde.quizrenderer.ui.views.SubjectsView;
import com.kayde.quizrenderer.ui.views.UplinkView;
import com.kayde.quizrenderer.ui.views.admin.AssignmentsAdminView;
import com.kayde.quizrenderer.ui.views.admin.GroupsAdminView;
import com.kayde.quizrenderer.ui.views.admin.SubjectsAdminView;
import com.kayde.quizrenderer.ui.views.admin.UsersView;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The main window: a persistent sidebar, a card area for screens, a menu bar
 * and a status bar.
 *
 * <p>The window owns navigation only. Screens are created lazily, kept, and
 * told to {@link Refreshable#refresh()} when they become visible; updates,
 * menus, status reporting and window geometry live in the {@code shell}
 * package.
 */
public final class MainFrame extends JFrame implements Navigator {

    private static final String DETAIL_CARD = "detail";
    private static final String REVIEW_CARD = "review";

    private final AppContext ctx;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final Map<View, JPanel> screens = new LinkedHashMap<>();
    private final Map<View, Action> navigation = new EnumMap<>(View.class);

    private final Sidebar sidebar;
    private final StatusBar statusBar = new StatusBar();
    private final UpdateController updates;
    private final Action refreshAction;
    private final Action settingsAction;
    private final Action themeAction;
    private final Action exitAction;
    private final Action signOutAction;

    private QuizDetailView detailView;
    private AttemptReviewView reviewView;
    private View currentView;

    public MainFrame(AppContext ctx) {
        this(ctx, null, null, NORMAL, true);
    }

    private MainFrame(AppContext ctx, View initialView,
                      Rectangle restoreBounds, int extendedState, boolean checkUpdates) {
        this.ctx = ctx;
        setTitle(I18n.tr("app.title"));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1280, 820);
        setMinimumSize(new Dimension(960, 620));

        buildNavigationActions();
        this.updates = new UpdateController(this, ctx.config, new UpdateController.Feedback() {
            @Override
            public void status(String text) {
                statusBar.setMessage(text);
            }

            @Override
            public void problem(String text) {
                statusBar.setProblem(text);
            }
        });

        Action newQuiz = newQuizAction();
        this.settingsAction = Actions.onCtrl(I18n.tr("menu.file.settings"), KeyEvent.VK_COMMA,
                I18n.tr("settings.description"), this::openSettings);
        this.themeAction = Actions.toggle(I18n.tr("menu.view.darkTheme"), ThemeManager.isDark(),
                dark -> applyTheme(dark ? ThemeManager.Theme.DARK : ThemeManager.Theme.LIGHT));
        this.signOutAction = ctx.isLoggedIn()
                ? Actions.of(I18n.tr("menu.file.signOut"), this::signOut) : null;
        this.exitAction = Actions.onCtrl(I18n.tr("menu.file.exit"), KeyEvent.VK_Q,
                I18n.tr("main.exit.tooltip"),
                () -> dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING)));
        this.refreshAction = Actions.of(I18n.tr("menu.view.refresh"), KeyEvent.VK_F5, 0,
                I18n.tr("main.refresh.tooltip"), this::refresh);

        this.sidebar = new Sidebar(ctx, navigation, updates.action(), signOutAction);

        setContentPane(buildContent());
        setJMenuBar(AppMenuBar.build(navigation, newQuiz, settingsAction, signOutAction,
                exitAction, this::applyTheme, refreshAction, updates.action(), aboutAction()));
        installFunctionKeys();
        installEscapeClear();
        installStatusBar();
        if (restoreBounds != null) {
            setBounds(restoreBounds);
            if (extendedState != NORMAL) {
                setExtendedState(extendedState);
            }
        } else {
            WindowState.install(this, "main");
        }
        statusBar.setAccount(accountText());
        checkConnection();

        View target = initialView != null && available(initialView)
                ? initialView : resolveStartupView();
        show(target);
        if (checkUpdates) {
            updates.checkOnStartup();
        }
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new java.awt.BorderLayout());
        root.add(sidebar, java.awt.BorderLayout.WEST);
        root.add(content, java.awt.BorderLayout.CENTER);
        root.add(statusBar, java.awt.BorderLayout.SOUTH);
        return root;
    }

    private void buildNavigationActions() {
        int shortcut = 0;
        for (View view : View.values()) {
            if (!available(view)) {
                continue;
            }
            shortcut++;
            Action action = Actions.of(view.label(), I18n.tr("nav.goto", view.label()),
                    () -> show(view));
            if (shortcut <= 9) {
                action.putValue(Action.ACCELERATOR_KEY,
                        KeyStroke.getKeyStroke(Actions.digit(shortcut),
                                Actions.MENU_MODIFIER));
            }
            navigation.put(view, action);
        }
    }

    private boolean available(View view) {
        if (view.adminOnly() && !(ctx.isLoggedIn() && ctx.user().isAdmin())) {
            return false;
        }
        return !view.requiresSignIn() || ctx.isLoggedIn();
    }

    @Override
    public List<View> availableViews() {
        List<View> list = new ArrayList<>();
        for (View view : View.values()) {
            if (available(view)) {
                list.add(view);
            }
        }
        return List.copyOf(list);
    }

    /** Resolves the configured startup view, falling back when unavailable. */
    public View resolveStartupView() {
        View fallback = ctx.isLoggedIn() ? View.DASHBOARD : View.QUIZZES;
        String configured = ctx.config.startupView();
        if (configured == null || configured.isBlank()
                || AppConfig.STARTUP_DEFAULT.equalsIgnoreCase(configured)) {
            return fallback;
        }
        try {
            View parsed = View.valueOf(configured.trim());
            return available(parsed) ? parsed : fallback;
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private Action newQuizAction() {
        Action action = Actions.onCtrl(I18n.tr("menu.file.newQuiz"), KeyEvent.VK_N,
                I18n.tr("main.newQuiz.tooltip"), () -> QuizEditorDialog.openNew(this, ctx, this::openQuizDetail));
        action.setEnabled(ctx.isLoggedIn());
        return action;
    }

    private Action aboutAction() {
        return Actions.of(I18n.tr("menu.help.about"), this::showAbout);
    }

    private void installFunctionKeys() {
        getRootPane().getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refresh");
        getRootPane().getActionMap().put("refresh", refreshAction);
    }

    private void installEscapeClear() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "clearSelections");
        getRootPane().getActionMap().put("clearSelections", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (MenuSelectionManager.defaultManager().getSelectedPath().length > 0) {
                    MenuSelectionManager.defaultManager().clearSelectedPath();
                    return;
                }
                clearVisibleSelections(content);
            }
        });
    }

    private static void clearVisibleSelections(Container container) {
        for (Component child : container.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof TableView<?> tableView) {
                tableView.clearSelection();
            } else if (child instanceof JTable table) {
                table.clearSelection();
            } else if (child instanceof JTree tree) {
                tree.clearSelection();
            } else if (child instanceof JList<?> list) {
                list.clearSelection();
            }
            if (child instanceof Container nested) {
                clearVisibleSelections(nested);
            }
        }
    }

    private void installStatusBar() {
        Tasks.setBusyListener(statusBar::setBusy);
    }

    // ── navigation ──────────────────────────────────────────────────────────

    @Override
    public void show(View view) {
        if (!available(view)) {
            return;
        }
        JPanel screen = screens.computeIfAbsent(view, this::createScreen);
        if (screen.getParent() != content) {
            content.add(screen, view.name());
        }
        cards.show(content, view.name());
        currentView = view;
        sidebar.setActive(view);
        setTitle(I18n.tr("app.title.screen", view.label()));
        if (screen instanceof Refreshable refreshable) {
            refreshable.refresh();
        }
    }

    @Override
    public void openQuizDetail(String quizId) {
        if (detailView == null) {
            detailView = new QuizDetailView(this, ctx);
            content.add(detailView, DETAIL_CARD);
        }
        detailView.load(quizId);
        cards.show(content, DETAIL_CARD);
        currentView = null;
        sidebar.setActive(View.QUIZZES);
        setTitle(I18n.tr("app.title.screen", View.QUIZZES.label()));
    }

    @Override
    public void openAttemptReview(String attemptId) {
        if (reviewView == null) {
            reviewView = new AttemptReviewView(this, ctx);
            content.add(reviewView, REVIEW_CARD);
        }
        reviewView.load(attemptId);
        cards.show(content, REVIEW_CARD);
        currentView = null;
        sidebar.setActive(View.ATTEMPTS);
    }

    @Override
    public void openSettings() {
        SettingsDialog.open(this, ctx, this);
    }

    @Override
    public void showQuizzesFiltered(String subjectId, String groupId) {
        show(View.QUIZZES);
        if (screens.get(View.QUIZZES) instanceof QuizzesView quizzes) {
            quizzes.applyFilter(subjectId, groupId);
        }
    }

    @Override
    public void refresh() {
        if (currentView != null && screens.get(currentView) instanceof Refreshable refreshable) {
            refreshable.refresh();
        } else if (detailView != null && detailView.isShowing()) {
            detailView.reload();
        } else if (currentView == null) {
            show(View.QUIZZES);
        }
        checkConnection();
    }

    @Override
    public void status(String message) {
        statusBar.flash(message);
    }

    @Override
    public void signIn() {
        dispose();
        LoginFrame.open(ctx.config, guest -> launchAfterAuth(ctx, guest));
    }

    private JPanel createScreen(View view) {
        return switch (view) {
            case DASHBOARD -> new DashboardView(this, ctx);
            case QUIZZES -> new QuizzesView(this, ctx);
            case ATTEMPTS -> new com.kayde.quizrenderer.ui.views.AttemptsView(this, ctx);
            case SUBJECTS -> new SubjectsView(this, ctx);
            case GROUPS -> new GroupsView(this, ctx);
            case UPLINK -> new UplinkView(this, ctx);
            case GENERATOR -> new GeneratorView(this, ctx);
            case ACCOUNT -> new AccountView(this, ctx, signOutAction);
            case ADMIN_USERS -> new UsersView(this, ctx);
            case ADMIN_SUBJECTS -> new SubjectsAdminView(this, ctx);
            case ADMIN_GROUPS -> new GroupsAdminView(this, ctx);
            case ADMIN_ASSIGNMENTS -> new AssignmentsAdminView(this, ctx);
        };
    }

    // ── window actions ──────────────────────────────────────────────────────

    @Override
    public void applyTheme(ThemeManager.Theme theme) {
        boolean wasUndecorated = isUndecorated();
        try {
            ThemeManager.setTheme(theme, ctx.config);
            Actions.setSelected(themeAction, ThemeManager.isDark());
            statusBar.setMessage(I18n.tr("status.themeChanged", ThemeManager.name()));
            // Switching between FlatLaf (custom window decorations) and Native Windows
            // changes whether the frame is undecorated; recreate cleanly if needed.
            if (wasUndecorated != ThemeManager.usesCustomWindowDecorations() && isDisplayable()) {
                rebuildWindow();
            } else {
                // Keep View -> Theme radio items synced.
                setJMenuBar(AppMenuBar.build(navigation, newQuizAction(), settingsAction,
                        signOutAction, exitAction, this::applyTheme, refreshAction,
                        updates.action(), aboutAction()));
                SwingUtilities.updateComponentTreeUI(getJMenuBar());
                revalidate();
                repaint();
            }
        } catch (RuntimeException failure) {
            Actions.setSelected(themeAction, ThemeManager.isDark());
            statusBar.setProblem(I18n.tr("status.themeError", Dialogs.describe(failure)));
        }
    }

    @Override
    public void applyLanguage(I18n.Language language) {
        I18n.setLanguage(language);
        ctx.config.setLanguage(language.code());
        if (isDisplayable()) {
            rebuildWindow();
        }
    }

    private void rebuildWindow() {
        Rectangle bounds = getBounds();
        int state = getExtendedState();
        View restoreView = currentView != null ? currentView : resolveStartupView();
        dispose();
        SwingUtilities.invokeLater(() -> {
            MainFrame next = new MainFrame(ctx, restoreView, bounds, state, false);
            next.setVisible(true);
        });
    }

    private void signOut() {
        ctx.auth.logout();
        ctx.setUser(null);
        dispose();
        LoginFrame.open(ctx.config, guest -> launchAfterAuth(ctx, guest));
    }

    private void showAbout() {
        String text = I18n.tr("app.title") + " " + App.VERSION
                + "\n\nJava " + System.getProperty("java.version")
                + "\n" + I18n.tr("about.theme", ThemeManager.name())
                + "\n" + I18n.tr("about.language", I18n.language().displayName())
                + "\n" + I18n.tr("about.database", ctx.config.get("db.host", I18n.tr("about.notConfigured")),
                        ctx.config.get("db.name", ""));
        Dialogs.info(this, I18n.tr("menu.help.about"), text);
    }

    /** Probes the database and reports the result in the status bar. */
    public void checkConnection() {
        statusBar.setConnection(StatusBar.Connection.UNKNOWN, I18n.tr("status.checkingDb"));
        Tasks.run("Connection check", Database::healthy, healthy -> {
            if (Boolean.TRUE.equals(healthy)) {
                statusBar.setConnection(StatusBar.Connection.ONLINE,
                        I18n.tr("status.connectedTo", ctx.config.get("db.host", I18n.tr("status.defaultDatabase"))));
            } else {
                statusBar.setConnection(StatusBar.Connection.OFFLINE,
                        I18n.tr("status.offlineCheck"));
            }
        }, error -> statusBar.setConnection(StatusBar.Connection.OFFLINE,
                I18n.tr("status.offlineError", Dialogs.describe(error))));
    }

    private String accountText() {
        if (!ctx.isLoggedIn()) {
            return I18n.tr("status.guestMode");
        }
        return ctx.user().displayName()
                + (ctx.user().isAdmin() ? " · " + I18n.tr("sidebar.role.admin") : "");
    }

    /** Opens the main window for an authenticated (or guest) session. */
    public static void launchAfterAuth(AppContext ctx, boolean guest) {
        if (guest) {
            ctx.setGuest(true);
        } else if (ctx.user() == null) {
            var restored = ctx.auth.tryRestoreSession();
            if (restored.success()) {
                ctx.setUser(restored.user());
            } else {
                System.err.println("Signed in, but the new session could not be read back"
                        + " — starting as a guest.");
                ctx.setGuest(true);
            }
        } else {
            ctx.setGuest(false);
        }
        SwingUtilities.invokeLater(() -> new MainFrame(ctx).setVisible(true));
    }

    // ── test hooks ──────────────────────────────────────────────────────────

    /** Exposed for UI tests: the action bound to a destination. */
    public Action navigationAction(View view) {
        return navigation.get(view);
    }

    public Action settingsAction() {
        return settingsAction;
    }

    public View currentView() {
        return currentView;
    }

    @Override
    public java.awt.Window window() {
        return this;
    }

    public StatusBar statusBar() {
        return statusBar;
    }

    public Action refreshAction() {
        return refreshAction;
    }
}
