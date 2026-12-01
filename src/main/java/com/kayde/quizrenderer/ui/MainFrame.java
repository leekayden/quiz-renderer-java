package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.update.GitHubUpdater;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.AttemptReviewView;
import com.kayde.quizrenderer.ui.views.QuizDetailView;
import net.miginfocom.swing.MigLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/** Native desktop shell with persistent navigation, menus, and connection status. */
public final class MainFrame extends JFrame {

    private static final Logger LOG = LoggerFactory.getLogger(MainFrame.class);

    public enum View {
        DASHBOARD("Dashboard"),
        QUIZZES("Quizzes"),
        ATTEMPTS("Attempts"),
        SUBJECTS("Subjects"),
        GROUPS("Groups"),
        UPLINK("Uplink"),
        GENERATOR("AI Generator"),
        DOCS("Docs"),
        ADMIN("Users"),
        ADMIN_SUBJECTS("Subjects"),
        ADMIN_GROUPS("Groups"),
        ADMIN_ASSIGNMENTS("Assignments");

        final String label;

        View(String label) {
            this.label = label;
        }

        boolean isAdmin() {
            return this == ADMIN || this == ADMIN_SUBJECTS
                    || this == ADMIN_GROUPS || this == ADMIN_ASSIGNMENTS;
        }
    }

    private final AppContext ctx;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final Map<View, JPanel> built = new LinkedHashMap<>();
    private final Map<View, Supplier<JPanel>> factories = new LinkedHashMap<>();
    private final Map<View, JToggleButton> navButtons = new LinkedHashMap<>();
    private final ButtonGroup navigationGroup = new ButtonGroup();
    private JPanel sidebar;
    private JPanel navigationPanel;
    private JToggleButton themeButton;
    private JCheckBoxMenuItem themeMenuItem;
    private final GitHubUpdater updater = new GitHubUpdater();
    private final JLabel statusBar = new JLabel(" ");
    private JLabel updateStatus;
    private JButton updateButton;
    private JMenuItem updateMenuItem;
    private GitHubUpdater.Release availableRelease;
    private boolean updateCheckRunning;
    private boolean updateDownloadRunning;
    private View current;

    public MainFrame(AppContext ctx) {
        this.ctx = ctx;
        setTitle("Quiz Renderer");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1280, 820);
        setMinimumSize(new Dimension(960, 620));
        setLocationRelativeTo(null);

        registerFactories();
        buildUi();
    }

    /** Views plug themselves in here as phases land. */
    private void registerFactories() {
        factories.put(View.DASHBOARD, () -> new com.kayde.quizrenderer.ui.views.DashboardView(this, ctx));
        factories.put(View.QUIZZES, () -> new com.kayde.quizrenderer.ui.views.QuizzesView(this, ctx));
        factories.put(View.ATTEMPTS, () -> new com.kayde.quizrenderer.ui.views.AttemptsView(this, ctx));
        factories.put(View.SUBJECTS, () -> new com.kayde.quizrenderer.ui.views.SubjectsView(this, ctx));
        factories.put(View.GROUPS, () -> new com.kayde.quizrenderer.ui.views.GroupsView(this, ctx));
        factories.put(View.UPLINK, () -> new com.kayde.quizrenderer.ui.views.UplinkView(this, ctx));
        factories.put(View.GENERATOR, () -> new com.kayde.quizrenderer.ui.views.GeneratorView(this, ctx));
        factories.put(View.DOCS, () -> new com.kayde.quizrenderer.ui.views.DocsView(this, ctx));
        factories.put(View.ADMIN, () -> new com.kayde.quizrenderer.ui.views.admin.UsersView(this, ctx));
        factories.put(View.ADMIN_SUBJECTS, () -> new com.kayde.quizrenderer.ui.views.admin.SubjectsAdminView(this, ctx));
        factories.put(View.ADMIN_GROUPS, () -> new com.kayde.quizrenderer.ui.views.admin.GroupsAdminView(this, ctx));
        factories.put(View.ADMIN_ASSIGNMENTS, () -> new com.kayde.quizrenderer.ui.views.admin.AssignmentsAdminView(this, ctx));
    }

    private QuizDetailView detailView;
    private AttemptReviewView reviewView;

    /** Opens a quiz detail screen in the content area. */
    public void openQuizDetail(String quizId) {
        if (detailView == null) {
            detailView = new QuizDetailView(this, ctx);
        }
        JPanel panel = detailView;
        if (panel.getParent() != content) {
            content.add(panel, "DETAIL");
        }
        detailView.load(quizId);
        cards.show(content, "DETAIL");
        current = null;
        setActiveNav(View.QUIZZES);
    }

    /** Opens an attempt review screen in the content area. */
    public void openAttemptReview(String attemptId) {
        if (reviewView == null) {
            reviewView = new AttemptReviewView(this, ctx);
        }
        if (reviewView.getParent() != content) {
            content.add(reviewView, "REVIEW");
        }
        reviewView.load(attemptId);
        cards.show(content, "REVIEW");
        current = null;
        setActiveNav(View.ATTEMPTS);
    }

    /** Opens the quizzes view pre-filtered (subject/group navigation). */
    public void showQuizzesFiltered(String subjectId, String groupId) {
        showView(View.QUIZZES);
        var quizzes = (com.kayde.quizrenderer.ui.views.QuizzesView) built.get(View.QUIZZES);
        if (quizzes != null) {
            quizzes.presetFilter(subjectId, groupId);
            quizzes.refresh();
        }
    }

    private JPanel placeholder(String text) {
        JPanel p = new JPanel(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET));
        p.add(Tasks.muted(text), "alignx center, aligny center, wrap");
        return p;
    }

    public void replaceFactory(View view, Supplier<JPanel> factory) {
        factories.put(view, factory);
        built.remove(view);
        if (current == view) {
            showView(view);
        }
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(content, BorderLayout.CENTER);
        root.add(statusBar, BorderLayout.SOUTH);

        statusBar.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));

        setContentPane(root);
        setJMenuBar(buildMenuBar());
        installNavigationShortcuts();
        checkConnection();
        showView(ctx.isLoggedIn() ? View.DASHBOARD : View.QUIZZES);
        if (ctx.config.checkUpdatesOnStart()) checkForUpdates(false);
    }

    private JPanel buildSidebar() {
        sidebar = new JPanel(new BorderLayout());
        sidebar.setPreferredSize(new Dimension(224, 0));

        JLabel brand = Tasks.heading("Quiz Renderer", 17f);
        brand.setBorder(BorderFactory.createEmptyBorder(18, 18, 16, 12));
        sidebar.add(brand, BorderLayout.NORTH);

        navigationPanel = new JPanel();
        navigationPanel.setLayout(new BoxLayout(navigationPanel, BoxLayout.Y_AXIS));
        navigationPanel.setBorder(BorderFactory.createEmptyBorder(4, 8, 12, 8));
        addNavigationSection("LEARN", View.DASHBOARD, View.QUIZZES, View.ATTEMPTS);
        addNavigationSection("ORGANIZE", View.SUBJECTS, View.GROUPS);
        addNavigationSection("TOOLS", View.UPLINK, View.GENERATOR, View.DOCS);
        if (ctx.isLoggedIn() && ctx.user().isAdmin()) {
            addNavigationSection("ADMINISTRATION", View.ADMIN, View.ADMIN_SUBJECTS,
                    View.ADMIN_GROUPS, View.ADMIN_ASSIGNMENTS);
        }

        JScrollPane navigationScroll = new JScrollPane(navigationPanel);
        navigationScroll.setBorder(BorderFactory.createEmptyBorder());
        navigationScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        navigationScroll.getVerticalScrollBar().setUnitIncrement(18);
        sidebar.add(navigationScroll, BorderLayout.CENTER);

        JPanel sidebarFooter = new JPanel(new MigLayout(
                "fillx, wrap 1, insets 10 12 12 12", "[grow]"));
        if (ctx.isLoggedIn()) {
            JLabel user = new JLabel(ctx.user().displayName());
            user.setFont(user.getFont().deriveFont(Font.BOLD));
            user.setToolTipText(ctx.user().email());
            sidebarFooter.add(user, "growx, wrap");
        } else {
            JLabel guest = Tasks.muted("Guest mode · attempts are not saved");
            guest.setToolTipText("Sign in to save attempts and access your dashboard");
            sidebarFooter.add(guest, "growx, wrap");
        }

        themeButton = new JToggleButton("Dark theme", ThemeManager.isDark());
        themeButton.setHorizontalAlignment(SwingConstants.LEFT);
        themeButton.getAccessibleContext().setAccessibleDescription("Toggle the application color theme");
        themeButton.addActionListener(e -> setTheme(themeButton.isSelected()));
        sidebarFooter.add(themeButton, "growx, wrap");

        updateStatus = Tasks.muted("Version " + App.VERSION);
        updateStatus.setToolTipText("Installed application version and update status");
        sidebarFooter.add(updateStatus, "growx, wrap");
        updateButton = new JButton("Check for updates");
        updateButton.setToolTipText("Check GitHub for a newer Quiz Renderer release");
        updateButton.addActionListener(e -> {
            if (availableRelease == null) checkForUpdates(true);
            else promptToInstallUpdate();
        });
        sidebarFooter.add(updateButton, "growx, wrap");

        if (ctx.isLoggedIn()) {
            JButton logout = new JButton("Sign out");
            logout.putClientProperty("JButton.buttonType", "flat");
            logout.setHorizontalAlignment(SwingConstants.LEFT);
            logout.addActionListener(e -> signOut());
            sidebarFooter.add(logout, "growx");
        }
        sidebar.add(sidebarFooter, BorderLayout.SOUTH);
        return sidebar;
    }

    private void addNavigationSection(String title, View... views) {
        JLabel heading = Tasks.muted(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 10f));
        heading.setBorder(BorderFactory.createEmptyBorder(12, 10, 5, 0));
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        navigationPanel.add(heading);

        for (View view : views) {
            if (requiresLogin(view) && !ctx.isLoggedIn()) continue;
            JToggleButton button = new JToggleButton(view.label);
            button.setHorizontalAlignment(SwingConstants.LEFT);
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            button.setFocusable(true);
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
            button.getAccessibleContext().setAccessibleName(view.label);
            button.addActionListener(e -> showView(view));
            navigationGroup.add(button);
            navButtons.put(view, button);
            navigationPanel.add(button);
        }
    }

    private JMenuBar buildMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        JMenu file = new JMenu("File");
        if (ctx.isLoggedIn()) {
            JMenuItem signOut = new JMenuItem("Sign out");
            signOut.addActionListener(e -> signOut());
            file.add(signOut);
            file.addSeparator();
        }
        JMenuItem exit = new JMenuItem("Exit");
        exit.addActionListener(e -> dispatchEvent(
                new WindowEvent(this, WindowEvent.WINDOW_CLOSING)));
        file.add(exit);

        JMenu view = new JMenu("View");
        themeMenuItem = new JCheckBoxMenuItem("Dark theme", ThemeManager.isDark());
        themeMenuItem.addActionListener(e -> setTheme(themeMenuItem.isSelected()));
        view.add(themeMenuItem);

        JMenu help = new JMenu("Help");
        JMenuItem docs = new JMenuItem("Documentation");
        docs.addActionListener(e -> showView(View.DOCS));
        help.add(docs);
        help.addSeparator();
        updateMenuItem = new JMenuItem("Check for updates");
        updateMenuItem.addActionListener(e -> {
            if (availableRelease == null) checkForUpdates(true);
            else promptToInstallUpdate();
        });
        help.add(updateMenuItem);

        menuBar.add(file);
        menuBar.add(view);
        menuBar.add(help);
        return menuBar;
    }

    private void checkForUpdates(boolean announceWhenCurrent) {
        if (updateCheckRunning || updateDownloadRunning) return;
        if (GitHubUpdater.installationRoot().isEmpty()) {
            if (announceWhenCurrent) {
                JOptionPane.showMessageDialog(this,
                        "In-place updates are available from the installed Windows app.",
                        "Check for updates", JOptionPane.INFORMATION_MESSAGE);
            }
            return;
        }

        updateCheckRunning = true;
        setUpdateControlsEnabled(false);
        if (announceWhenCurrent) updateStatus.setText("Checking for updates…");
        new SwingWorker<Optional<GitHubUpdater.Release>, Void>() {
            @Override
            protected Optional<GitHubUpdater.Release> doInBackground() throws Exception {
                return updater.latestAvailable(App.VERSION);
            }

            @Override
            protected void done() {
                updateCheckRunning = false;
                setUpdateControlsEnabled(true);
                try {
                    availableRelease = get().orElse(null);
                    if (availableRelease == null) {
                        updateStatus.setText("Version " + App.VERSION);
                        updateButton.setText("Check for updates");
                        updateMenuItem.setText("Check for updates");
                        if (announceWhenCurrent) {
                            JOptionPane.showMessageDialog(MainFrame.this,
                                    "You are using the latest available version.",
                                    "No updates available", JOptionPane.INFORMATION_MESSAGE);
                        }
                    } else {
                        updateStatus.setText("Update available: " + availableRelease.tag());
                        updateButton.setText("Restart & update");
                        updateMenuItem.setText("Update available: " + availableRelease.tag());
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    updateCheckFailed(e, announceWhenCurrent);
                } catch (ExecutionException e) {
                    updateCheckFailed(e.getCause(), announceWhenCurrent);
                }
            }
        }.execute();
    }

    private void updateCheckFailed(Throwable error, boolean announce) {
        LOG.warn("GitHub update check failed", error);
        if (availableRelease == null) updateStatus.setText("Version " + App.VERSION);
        if (announce) {
            JOptionPane.showMessageDialog(this,
                    "Could not check for updates:\n" + errorMessage(error),
                    "Update check failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void promptToInstallUpdate() {
        GitHubUpdater.Release release = availableRelease;
        if (release == null || updateDownloadRunning) return;

        JPanel message = new JPanel(new BorderLayout(0, 8));
        message.add(new JLabel("Version " + release.tag()
                + " is available. The app will close, update, and restart."), BorderLayout.NORTH);
        if (!release.notes().isBlank()) {
            JTextArea notes = new JTextArea(release.notes(), 9, 54);
            notes.setEditable(false);
            notes.setLineWrap(true);
            notes.setWrapStyleWord(true);
            notes.setCaretPosition(0);
            message.add(new JScrollPane(notes), BorderLayout.CENTER);
        }
        int answer = JOptionPane.showConfirmDialog(this, message, "Update Quiz Renderer",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.INFORMATION_MESSAGE);
        if (answer == JOptionPane.OK_OPTION) downloadAndApplyUpdate(release);
    }

    private void downloadAndApplyUpdate(GitHubUpdater.Release release) {
        if (updateDownloadRunning) return;
        updateDownloadRunning = true;
        setUpdateControlsEnabled(false);
        updateStatus.setText("Downloading " + release.tag());
        updateButton.setText("Downloading 0%");
        statusBar.setText("Downloading Quiz Renderer update…");

        new SwingWorker<GitHubUpdater.PreparedUpdate, Integer>() {
            @Override
            protected GitHubUpdater.PreparedUpdate doInBackground() throws Exception {
                return updater.downloadAndStage(release, this::publish);
            }

            @Override
            protected void process(List<Integer> progressValues) {
                int percent = progressValues.get(progressValues.size() - 1);
                updateButton.setText("Downloading " + percent + "%");
                statusBar.setText("Downloading Quiz Renderer update: " + percent + "%");
            }

            @Override
            protected void done() {
                try {
                    GitHubUpdater.PreparedUpdate prepared = get();
                    updater.startApplier(prepared);
                    updateStatus.setText("Update ready; restarting…");
                    statusBar.setText("Update ready; restarting Quiz Renderer…");
                    Timer restart = new Timer(1200, event -> {
                        dispose();
                        System.exit(0);
                    });
                    restart.setRepeats(false);
                    restart.start();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    updateFailed(e);
                } catch (ExecutionException e) {
                    updateFailed(e.getCause());
                } catch (IOException e) {
                    updateFailed(e);
                }
            }
        }.execute();
    }

    private void updateFailed(Throwable error) {
        updateDownloadRunning = false;
        setUpdateControlsEnabled(true);
        updateStatus.setText("Update failed; you can retry");
        updateButton.setText(availableRelease == null ? "Check for updates" : "Restart & update");
        statusBar.setText("Update failed");
        LOG.error("Quiz Renderer update failed", error);
        JOptionPane.showMessageDialog(this,
                "The update could not be prepared:\n" + errorMessage(error)
                        + "\n\nAny staged files are retained in " + AppConfig.CONFIG_DIR.resolve("update")
                        + ". If applying started, see apply.log there.",
                "Update failed", JOptionPane.ERROR_MESSAGE);
    }

    private void setUpdateControlsEnabled(boolean enabled) {
        if (updateButton != null) updateButton.setEnabled(enabled);
        if (updateMenuItem != null) updateMenuItem.setEnabled(enabled);
    }

    private static String errorMessage(Throwable error) {
        return error == null || error.getMessage() == null ? "Unknown error." : error.getMessage();
    }

    private void setTheme(boolean dark) {
        ThemeManager.setDark(dark, ctx.config);
        if (themeButton != null) themeButton.setSelected(dark);
        if (themeMenuItem != null) themeMenuItem.setSelected(dark);
    }

    private void installNavigationShortcuts() {
        InputMap input = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actions = getRootPane().getActionMap();
        bindNavigationShortcut(input, actions, KeyEvent.VK_1, View.DASHBOARD);
        bindNavigationShortcut(input, actions, KeyEvent.VK_2, View.QUIZZES);
        bindNavigationShortcut(input, actions, KeyEvent.VK_3, View.ATTEMPTS);
    }

    private void bindNavigationShortcut(InputMap input, ActionMap actions, int key, View view) {
        if (requiresLogin(view) && !ctx.isLoggedIn()) return;
        String actionKey = "navigate." + view.name();
        input.put(KeyStroke.getKeyStroke(key, InputEvent.CTRL_DOWN_MASK), actionKey);
        actions.put(actionKey, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                showView(view);
            }
        });
    }

    private void setActiveNav(View active) {
        navButtons.forEach((view, button) -> button.setSelected(view == active));
    }

    private void signOut() {
        ctx.auth.logout();
        ctx.setUser(null);
        dispose();
        new LoginFrame(ctx.config, guest -> launchAfterAuth(ctx, guest)).setVisible(true);
    }

    private boolean requiresLogin(View v) {
        return v == View.DASHBOARD || v == View.ATTEMPTS || v == View.UPLINK;
    }

    public void showView(View view) {
        JPanel panel = built.computeIfAbsent(view, v -> factories.get(v).get());
        if (panel.getParent() != content) {
            content.add(panel, view.name());
        }
        cards.show(content, view.name());
        current = view;
        setActiveNav(view);
        if (panel instanceof Refreshable r) {
            r.refresh();
        }
    }

    public void checkConnection() {
        Tasks.run("Connection check", Database::healthy,
                ok -> statusBar.setText(Boolean.TRUE.equals(ok)
                        ? "Connected to " + ctx.config.get("db.host", "database")
                        : "Offline — check your connection"),
                err -> statusBar.setText("Offline"));
    }

    /** Views implement this to reload when navigated to. */
    public interface Refreshable {
        void refresh();
    }

    public static void launchAfterAuth(AppContext ctx, boolean guest) {
        ctx.setGuest(guest);
        SwingUtilities.invokeLater(() -> new MainFrame(ctx).setVisible(true));
    }
}
