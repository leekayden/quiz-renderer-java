package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.AttemptReviewView;
import com.kayde.quizrenderer.ui.views.QuizDetailView;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Native desktop shell with persistent navigation, menus, and connection status. */
public final class MainFrame extends JFrame {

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
    private final JLabel statusBar = new JLabel(" ");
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

        menuBar.add(file);
        menuBar.add(view);
        menuBar.add(help);
        return menuBar;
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
