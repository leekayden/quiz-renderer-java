package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.LoginFrame;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.theme.ThemeManager;

import javax.swing.JFrame;
import java.awt.Container;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Entry point. `--check` runs a headless connectivity sanity check (counts
 * per table) and exits; no arguments starts the Swing UI.
 */
public final class App {

    public static final String VERSION = App.class.getPackage().getImplementationVersion() == null
            ? "development"
            : App.class.getPackage().getImplementationVersion();

    private static final String[] TABLES = {
            "User", "Session", "Account", "Verification", "Subject", "QuizGroup",
            "Quiz", "QuizGroupMembership", "QuizAssignment", "QuizAttempt",
            "UplinkEntry", "ExternalIdentity", "HandoffToken", "ResultDelivery"
    };

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();

        if (args.length > 0 && "--check".equals(args[0])) {
            runCheck(config);
            return;
        }
        if (args.length > 0 && "--selftest-auth".equals(args[0])) {
            runAuthSelfTest(config);
            return;
        }
        if (args.length > 0 && "--selftest-dao".equals(args[0])) {
            runDaoSelfTest(config);
            return;
        }
        if (args.length > 1 && "--shot".equals(args[0])) {
            // Dev harness: --shot login | --shot main [fakeuser@example.com]
            runScreenshot(config, args[1], args.length > 2 ? args[2] : null);
            return;
        }

        javax.swing.SwingUtilities.invokeLater(() -> {
            ThemeManager.applyFromConfig(config);
            AppContext ctx = AppContext.init(config);

            if (config.isConfigured()) {
                Database.init(config);
            }
            // First run with a sibling web repo: offer to import credentials.
            if (config.isConfigured() || LoginFrame.offerEnvImport(config, null)) {
                var restored = ctx.auth.tryRestoreSession();
                if (restored.success()) {
                    ctx.setUser(restored.user());
                    MainFrame.launchAfterAuth(ctx, false);
                    return;
                }
            }
            // Not signed in (or DB unavailable): guest browsing still works.
            new LoginFrame(config, guest -> MainFrame.launchAfterAuth(ctx, guest)).setVisible(true);
        });
    }

    /**
     * Headless auth integration test: registers a throwaway account, logs in
     * with it, validates the session row, prints the stored hash for Node-side
     * verification, then deletes every row it created.
     */
    /** Read-only smoke test of the browsing queries against the live DB. */
    /**
     * Dev harness: renders a window on the real display, captures it to
     * build/shot-<target>.png with java.awt.Robot, exits. Used to visually
     * verify layout without manual clicking.
     */
    private static void runScreenshot(AppConfig config, String target, String fakeUser)
            throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeManager.applyFromConfig(config);
                AppContext ctx = AppContext.init(config);
                if (config.isConfigured()) {
                    Database.init(config);
                }
                JFrame frame;
                if ("login".equals(target)) {
                    frame = new LoginFrame(config, guest -> { });
                } else if (target.startsWith("main")) {
                    if (fakeUser != null) {
                        ctx.setUser(new com.kayde.quizrenderer.core.auth.SessionUser(
                                "selftest-fake-user", fakeUser, fakeUser, "ADMIN"));
                    }
                    var main = new com.kayde.quizrenderer.ui.MainFrame(ctx);
                    if (target.startsWith("main:detail")) {
                        // detail view of the first active quiz (exercises the crash path)
                        var page = new com.kayde.quizrenderer.core.db.QuizDao().page(
                                new com.kayde.quizrenderer.core.db.QuizDao.Filters(
                                        null, null, null, com.kayde.quizrenderer.core.db.QuizDao.Status.ACTIVE,
                                        1, 1, false));
                        if (!page.rows().isEmpty()) {
                            main.openQuizDetail(page.rows().get(0).id());
                        }
                    } else if (target.startsWith("main:attempt")) {
                        // attempt window as guest (no DB writes); "attempt2" opens
                        // at Q2, "main:attempt:N" opens at 1-based question N
                        ctx.setGuest(true);
                        var page = new com.kayde.quizrenderer.core.db.QuizDao().page(
                                new com.kayde.quizrenderer.core.db.QuizDao.Filters(
                                        null, null, null, com.kayde.quizrenderer.core.db.QuizDao.Status.ACTIVE,
                                        1, 1, false));
                        if (!page.rows().isEmpty()) {
                            int startIdx = 0;
                            if (target.contains(":attempt:")) {
                                startIdx = Integer.parseInt(target.substring(
                                        target.indexOf(":attempt:") + ":attempt:".length())) - 1;
                            } else if (target.endsWith("2")) {
                                startIdx = 1;
                            }
                            com.kayde.quizrenderer.ui.views.AttemptFrame.open(
                                    main, ctx, page.rows().get(0).id(), null, startIdx);
                        }
                    } else if (target.contains(":")) {
                        String view = target.substring(target.indexOf(':') + 1);
                        main.showView(com.kayde.quizrenderer.ui.MainFrame.View.valueOf(view.toUpperCase()));
                    }
                    frame = main;
                } else {
                    throw new IllegalArgumentException("unknown target " + target);
                }
                frame.setVisible(true);
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        });
        Thread.sleep(3000); // let async views load
        // Paint the content pane directly into a BufferedImage — immune to
        // other windows overlapping or stealing focus during capture.
        int windowIdx = 0;
        java.awt.Window[] windows = java.awt.Window.getWindows();
        for (java.awt.Window w : windows) {
            if (w instanceof JFrame f && f.isShowing()) {
                Container content = f.getContentPane();
                var img = new java.awt.image.BufferedImage(
                        Math.max(content.getWidth(), 60),
                        Math.max(content.getHeight(), 60),
                        java.awt.image.BufferedImage.TYPE_INT_RGB);
                content.printAll(img.createGraphics());
                java.io.File out = new java.io.File("build/shot-"
                        + target.replace(':', '-')
                        + (windowIdx > 0 ? "-w" + windowIdx : "")
                        + (fakeUser != null ? "-user" : "") + ".png");
                windowIdx++;
                out.getAbsoluteFile().getParentFile().mkdirs();
                javax.imageio.ImageIO.write(img, "png", out);
                System.out.println("saved " + out.getAbsolutePath()
                        + " window=" + f.getWidth() + "x" + f.getHeight());
            }
        }
        System.exit(0);
    }

    private static void runDaoSelfTest(AppConfig config) throws Exception {
        Database.init(config);
        var quizDao = new com.kayde.quizrenderer.core.db.QuizDao();
        var lookup = new com.kayde.quizrenderer.core.db.LookupDao();

        var counts = quizDao.counts(null, null, null, false);
        System.out.println("counts: active=" + counts.active() + " archived=" + counts.archived()
                + " external=" + counts.external());

        for (var status : com.kayde.quizrenderer.core.db.QuizDao.Status.values()) {
            var page = quizDao.page(new com.kayde.quizrenderer.core.db.QuizDao.Filters(
                    null, null, null, status, 1, 3, true));
            System.out.println(status + " page (guestsOnly, first 3 of " + page.total() + "):");
            for (var q : page.rows()) {
                System.out.printf("   %-38s q=%d subject=%s expires=%s%n",
                        q.title().length() > 38 ? q.title().substring(0, 38) : q.title(),
                        q.questionCount(), q.subjectName(), q.expiresAt());
            }
            if (!page.rows().isEmpty()) {
                var detail = quizDao.findDetail(page.rows().get(0).id());
                System.out.println("   detail groups=" + detail.groups().size()
                        + " questionsParsed=" + detail.quizJson().questions().size());
            }
        }

        System.out.println("subjects: " + lookup.subjects().size()
                + ", groups(tree nodes): " + lookup.groupTree().size());
        System.out.println("OK");
        Database.shutdown();
    }

    private static void runAuthSelfTest(AppConfig config) throws Exception {
        if (!config.isConfigured()) {
            System.err.println("Config not configured");
            System.exit(2);
        }
        Database.init(config);
        var auth = new com.kayde.quizrenderer.core.auth.AuthService();
        String email = "java-selftest-" + System.currentTimeMillis() + "@example.com";
        String password = "SelfTest#2026";

        var reg = auth.register("Java SelfTest", email, password);
        System.out.println("register: " + (reg.success() ? "OK " + reg.user().id() : "FAIL " + reg.error()));
        if (!reg.success()) System.exit(1);

        // Grab the stored hash for Node-side verification (printed last).
        String hash;
        try (var c = Database.connection();
             var st = c.prepareStatement("""
                     SELECT a.password FROM Account a JOIN User u ON u.id = a.userId
                     WHERE u.email = ?""")) {
            st.setString(1, email);
            var rs = st.executeQuery();
            rs.next();
            hash = rs.getString(1);
        }

        // New service instance = no shared state; proves stored credentials re-login.
        var auth2 = new com.kayde.quizrenderer.core.auth.AuthService();
        var login = auth2.login(email, password);
        System.out.println("relogin: " + (login.success() ? "OK " + login.user().email() + " role=" + login.user().role() : "FAIL " + login.error()));

        var badLogin = new com.kayde.quizrenderer.core.auth.AuthService().login(email, "wrong-password");
        System.out.println("wrong-password-rejected: " + (!badLogin.success() ? "OK" : "FAIL"));

        String token = java.util.prefs.Preferences.userNodeForPackage(
                com.kayde.quizrenderer.core.auth.AuthService.class).get("sessionToken", null);
        var sessionUser = new com.kayde.quizrenderer.core.auth.AuthService().validateSession(token);
        System.out.println("session-validate: " + (sessionUser != null && sessionUser.email().equals(email) ? "OK" : "FAIL"));

        // Cleanup: delete session rows, account, user (FK cascade handles the rest).
        try (var c = Database.connection()) {
            c.setAutoCommit(false);
            try (var st = c.prepareStatement("DELETE FROM Session WHERE userId = (SELECT id FROM User WHERE email = ?)")) {
                st.setString(1, email);
                st.executeUpdate();
            }
            try (var st = c.prepareStatement("DELETE FROM User WHERE email = ?")) {
                st.setString(1, email);
                st.executeUpdate();
            }
            c.commit();
            System.out.println("cleanup: OK");
        }
        java.util.prefs.Preferences.userNodeForPackage(
                com.kayde.quizrenderer.core.auth.AuthService.class).remove("sessionToken");

        // For Node-side verifyPassword() comparison against the real web code.
        System.out.println("HASH_FOR_NODE=" + hash);
        Database.shutdown();
    }

    private static void runCheck(AppConfig config) {
        if (!config.isConfigured()) {
            System.err.println("Config not configured — edit " + AppConfig.CONFIG_FILE);
            System.exit(2);
        }
        Database.init(config);
        Map<String, Long> counts = new LinkedHashMap<>();
        try (Connection c = Database.connection()) {
            for (String table : TABLES) {
                try (var st = c.createStatement();
                     ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM `" + table + "`")) {
                    rs.next();
                    counts.put(table, rs.getLong(1));
                }
            }
        } catch (Exception e) {
            System.err.println("DB check FAILED: " + e.getMessage());
            System.exit(1);
        }
        System.out.println("Connected to " + config.get("db.host", "?") + "/" + config.get("db.name", "?"));
        counts.forEach((t, n) -> System.out.printf("  %-22s %5d%n", t, n));
        System.out.println("OK");
        Database.shutdown();
    }
}
