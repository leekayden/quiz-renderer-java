package com.kayde.quizrenderer.cli;

import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;

import java.util.prefs.Preferences;

/**
 * Integration smoke tests against the live database.
 *
 * <p>Both are read-mostly and clean up after themselves. The auth test creates
 * a throwaway account, checks registration, re-login, wrong-password rejection
 * and session validation, then deletes every row it created.
 */
final class SelfTests {

    private static final String TEST_PASSWORD = "SelfTest#2026";

    private SelfTests() {
    }

    static void auth(AppConfig config) throws Exception {
        if (!config.isConfigured()) {
            System.err.println("No database configured — edit " + AppConfig.CONFIG_FILE);
            System.exit(2);
        }
        Database.init(config);
        AuthService auth = new AuthService();
        String email = "java-selftest-" + System.currentTimeMillis() + "@example.com";

        var registration = auth.register("Java SelfTest", email, TEST_PASSWORD);
        System.out.println("register: " + (registration.success()
                ? "OK " + registration.user().id() : "FAIL " + registration.error()));
        if (!registration.success()) {
            System.exit(1);
        }

        // The stored hash is printed at the end so the web app's verifier can
        // be checked against it byte for byte.
        String hash;
        try (var connection = Database.connection();
             var statement = connection.prepareStatement("""
                     SELECT a.password FROM Account a JOIN User u ON u.id = a.userId
                     WHERE u.email = ?""")) {
            statement.setString(1, email);
            var rows = statement.executeQuery();
            rows.next();
            hash = rows.getString(1);
        }

        var relogin = new AuthService().login(email, TEST_PASSWORD);
        System.out.println("relogin: " + (relogin.success()
                ? "OK " + relogin.user().email() + " role=" + relogin.user().role()
                : "FAIL " + relogin.error()));

        var wrong = new AuthService().login(email, "wrong-password");
        System.out.println("wrong-password-rejected: " + (!wrong.success() ? "OK" : "FAIL"));

        String token = Preferences.userNodeForPackage(AuthService.class)
                .get("sessionToken", null);
        var sessionUser = new AuthService().validateSession(token);
        System.out.println("session-validate: "
                + (sessionUser != null && sessionUser.email().equals(email) ? "OK" : "FAIL"));

        cleanup(email);
        Preferences.userNodeForPackage(AuthService.class).remove("sessionToken");
        System.out.println("HASH_FOR_NODE=" + hash);
        Database.shutdown();
    }

    private static void cleanup(String email) throws Exception {
        try (var connection = Database.connection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement(
                    "DELETE FROM Session WHERE userId = (SELECT id FROM User WHERE email = ?)")) {
                statement.setString(1, email);
                statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement(
                    "DELETE FROM User WHERE email = ?")) {
                statement.setString(1, email);
                statement.executeUpdate();
            }
            connection.commit();
            System.out.println("cleanup: OK");
        }
    }

    static void dao(AppConfig config) throws Exception {
        Database.init(config);
        QuizDao quizzes = new QuizDao();
        LookupDao lookups = new LookupDao();

        var counts = quizzes.counts(null, null, null, false);
        System.out.println("counts: active=" + counts.active()
                + " archived=" + counts.archived() + " external=" + counts.external());

        for (QuizDao.Status status : QuizDao.Status.values()) {
            QuizDao.Page page = quizzes.page(new QuizDao.Filters(
                    null, null, null, status, 1, 3, true));
            System.out.println(status + " page (guests only, first 3 of " + page.total() + "):");
            for (QuizDao.QuizRow quiz : page.rows()) {
                String title = quiz.title().length() > 38
                        ? quiz.title().substring(0, 38) : quiz.title();
                System.out.printf("   %-38s q=%d subject=%s expires=%s%n",
                        title, quiz.questionCount(), quiz.subjectName(), quiz.expiresAt());
            }
            if (!page.rows().isEmpty()) {
                QuizDao.QuizDetail detail = quizzes.findDetail(page.rows().get(0).id());
                System.out.println("   detail groups=" + detail.groups().size()
                        + " questionsParsed=" + detail.quizJson().questions().size());
            }
        }

        System.out.println("subjects: " + lookups.subjects().size()
                + ", groups(tree nodes): " + lookups.groupTree().size());
        System.out.println("OK");
        Database.shutdown();
    }
}
