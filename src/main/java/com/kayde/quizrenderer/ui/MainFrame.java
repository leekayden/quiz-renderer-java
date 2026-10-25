package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.AttemptReviewView;
import com.kayde.quizrenderer.ui.views.QuizDetailView;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Main application shell: IntelliJ-style sidebar on the left, card-switched
 * content in the center, a menu bar (skin switching) and a status bar that
 * shows connection health. Views register lazily by name.
 */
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
        ADMIN("Admin: Users"),
        ADMIN_SUBJECTS("Admin: Subjects"),
        ADMIN_GROUPS("Admin: Groups"),
        ADMIN_ASSIGNMENTS("Admin: Assignments");

        final String label;

        View(String label) {
            this.label = label;
        }
    }

    private final AppContext ctx;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final Map<View, JPanel> built = new LinkedHashMap<>();
    private final Map<View, Supplier<JPanel>> factories = new LinkedHashMap<>();
    private final Map<View, JButton> navButtons = new LinkedHashMap<>();
    private final JLabel statusBar = new JLabel(" ");
    private View current;

    public MainFrame(AppContext ctx) {
        this.ctx = ctx;
        setTitle("Quiz Renderer");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 780);
        setLocationRelativeTo(null);

        registerFactories();
        buildMenuBar();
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
        navButtons.forEach((v, b) -> b.setFont(b.getFont().deriveFont(Font.PLAIN)));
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
        navButtons.forEach((v, b) -> b.setFont(b.getFont().deriveFont(Font.PLAIN)));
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
        JPanel p = new JPanel(new MigLayout("fill, insets 24"));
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

    private void buildMenuBar() {
        JMenuBar mb = new JMenuBar();

        JMenu fileMenu = new JMenu("File");
        JMenuItem newQuiz = new JMenuItem("New Quiz…");
        newQuiz.setAccelerator(KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_N, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        newQuiz.addActionListener(e -> {
            if (ctx.isLoggedIn()) {
                com.kayde.quizrenderer.ui.views.QuizEditorDialog.openNew(this, ctx, this::openQuizDetail);
            }
        });
        JMenuItem quit = new JMenuItem("Quit");
        quit.addActionListener(e -> dispose());
        fileMenu.add(newQuiz);
        fileMenu.addSeparator();
        fileMenu.add(quit);

        JMenu viewMenu = new JMenu("View");
        JMenuItem refresh = new JMenuItem("Refresh");
        refresh.setAccelerator(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F5, 0));
        refresh.addActionListener(e -> {
            checkConnection();
            if (current != null) {
                showView(current);
            }
        });
        viewMenu.add(refresh);

        JMenu skinMenu = new JMenu("Skin");
        JMenuItem defaultSkin = new JRadioButtonMenuItem("Default",
                ThemeManager.currentSkin() == ThemeManager.Skin.DEFAULT);
        JMenuItem radarSkin = new JRadioButtonMenuItem("VATSIM Radar",
                ThemeManager.currentSkin() == ThemeManager.Skin.RADAR);
        defaultSkin.addActionListener(e -> ThemeManager.setSkin(ThemeManager.Skin.DEFAULT, ctx.config));
        radarSkin.addActionListener(e -> ThemeManager.setSkin(ThemeManager.Skin.RADAR, ctx.config));
        ButtonGroup group = new ButtonGroup();
        group.add(defaultSkin);
        group.add(radarSkin);
        skinMenu.add(defaultSkin);
        skinMenu.add(radarSkin);

        JMenuItem darkToggle = new JCheckBoxMenuItem("Dark mode (Default skin)");
        darkToggle.addActionListener(e -> ThemeManager.toggleDefaultDark(ctx.config));
        skinMenu.addSeparator();
        skinMenu.add(darkToggle);

        JMenu account = new JMenu("Account");
        JMenuItem who = new JMenuItem();
        account.add(who);
        JMenuItem logout = new JMenuItem("Log out");
        logout.addActionListener(e -> {
            ctx.auth.logout();
            ctx.setUser(null);
            dispose();
            new LoginFrame(ctx.config, guest -> launchAfterAuth(ctx, guest)).setVisible(true);
        });
        account.add(logout);

        mb.add(fileMenu);
        mb.add(viewMenu);
        mb.add(skinMenu);
        mb.add(account);
        setJMenuBar(mb);
    }

    private void buildUi() {
        JPanel root = new JPanel(new MigLayout("fill, insets 0", "[][grow]", "[grow][]"));

        // ── sidebar ──────────────────────────────────────────────────────
        JPanel sidebar = new JPanel(new MigLayout("insets 10 6 10 6, wrap 1, gapy 2", "[grow]"));
        sidebar.setPreferredSize(new Dimension(190, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1,
                UIManager.getColor("Component.borderColor")));

        JLabel brand = Tasks.heading("Quiz Renderer", 14f);
        brand.setBorder(BorderFactory.createEmptyBorder(0, 8, 10, 0));
        sidebar.add(brand, "growx");

        boolean isAdmin = ctx.isLoggedIn() && ctx.user().isAdmin();
        for (View v : View.values()) {
            boolean adminView = v.name().startsWith("ADMIN");
            if (adminView && !isAdmin) continue;
            if (adminView && v == View.ADMIN) {
                sidebar.add(new JSeparator(), "growx, gaptop 8, gapbottom 4");
            }
            if (requiresLogin(v) && !ctx.isLoggedIn()) continue;
            JButton b = new JButton(v.label);
            b.setHorizontalAlignment(SwingConstants.LEFT);
            b.putClientProperty("JButton.buttonType", "flat");
            b.setBorderPainted(false);
            b.setOpaque(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.addActionListener(e -> showView(v));
            navButtons.put(v, b);
            sidebar.add(b, "growx, h 30!");
        }
        sidebar.add(new JLabel(), "growy, pushy"); // spacer pushes account down
        JLabel whoAmI = Tasks.muted(ctx.isLoggedIn()
                ? ctx.user().displayName()
                : "Guest mode — attempts not saved");
        whoAmI.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
        sidebar.add(whoAmI, "growx");

        // ── content + status ─────────────────────────────────────────────
        content.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        root.add(sidebar, "growy");
        root.add(content, "grow, wrap");
        root.add(statusBar, "span 2, growx");
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));

        setContentPane(root);
        checkConnection();
        showView(ctx.isLoggedIn() ? View.DASHBOARD : View.QUIZZES);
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
        navButtons.forEach((v, b) -> b.setFont(b.getFont().deriveFont(
                v == view ? Font.BOLD : Font.PLAIN)));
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
