package com.kayde.quizrenderer.cli;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.LoginFrame;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.attempt.AttemptFrame;
import com.kayde.quizrenderer.ui.attempt.AttemptSamples;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.ThemeManager;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;

/**
 * Development harness: opens a window against the real display, paints it into
 * an image and exits.
 *
 * <p>Used to check layout without clicking through the app. Painting the
 * window's root pane directly (instead of a screen grab) makes the capture
 * immune to overlapping windows and lost focus, and keeps the menu bar and
 * the title bar in the picture. The {@code attempt:SCREEN} targets build
 * their window from a quiz held in memory, so they need no database.
 */
final class ScreenshotHarness {

    private ScreenshotHarness() {
    }

    static void run(AppConfig config, String target, String fakeUser) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                I18n.init(config);
                ThemeManager.install(config);
                AppContext ctx = AppContext.init(config);
                if (config.isConfigured()) {
                    Database.init(config);
                }
                build(ctx, config, target, fakeUser).setVisible(true);
            } catch (Exception error) {
                error.printStackTrace();
                System.exit(1);
            }
        });

        // Give the asynchronous loads time to arrive (and the view to settle).
        Thread.sleep(2800);
        SwingUtilities.invokeAndWait(() -> capture(target, fakeUser));
        System.exit(0);
    }

    private static JFrame build(AppContext ctx, AppConfig config, String target,
                                String fakeUser) throws Exception {
        if ("login".equals(target)) {
            return new LoginFrame(config, guest -> { });
        }
        if (target.startsWith("attempt:")) {
            return sampleWindow(target);
        }
        if (!target.startsWith("main")) {
            throw new IllegalArgumentException("Unknown target: " + target);
        }

        if (fakeUser != null) {
            ctx.setUser(new com.kayde.quizrenderer.core.auth.SessionUser(
                    "selftest-fake-user", fakeUser, fakeUser, "ADMIN"));
        }
        MainFrame main = new MainFrame(ctx);

        if (target.startsWith("main:detail")) {
            QuizDao.Page page = new QuizDao().page(new QuizDao.Filters(
                    null, null, null, QuizDao.Status.ACTIVE, 1, 1, false));
            if (!page.rows().isEmpty()) {
                main.openQuizDetail(page.rows().get(0).id());
            }
        } else if (target.startsWith("main:attempt")) {
            ctx.setGuest(true);
            QuizDao.Page page = new QuizDao().page(new QuizDao.Filters(
                    null, null, null, QuizDao.Status.ACTIVE, 1, 1, false));
            if (!page.rows().isEmpty()) {
                AttemptFrame.open(main, main, ctx, page.rows().get(0).id(), null,
                        startIndex(target));
            }
        } else {
            String viewName = target.contains(":")
                    ? target.substring(target.indexOf(':') + 1).toUpperCase()
                    : "QUIZZES";
            View wanted = View.valueOf(viewName);
            main.show(wanted);
            if (main.currentView() != wanted) {
                System.out.println("note: " + wanted + " needs a signed-in"
                        + (wanted.adminOnly() ? " administrator" : " user")
                        + "; showing " + main.currentView()
                        + ". Pass a user name as the third argument.");
            }
        }
        return main;
    }

    /**
     * {@code attempt:SCREEN} or {@code attempt:SCREEN:THEME}: one attempt
     * screen from a quiz held in memory. The theme is applied for this run
     * only; the configuration file is not touched.
     */
    private static JFrame sampleWindow(String target) {
        String[] parts = target.split(":");
        if (parts.length > 3) {
            throw new IllegalArgumentException("Unknown target: " + target);
        }
        if (parts.length == 3) {
            ThemeManager.applyTheme(ThemeManager.Theme.valueOf(parts[2].toUpperCase(Locale.ROOT)));
        }
        return AttemptSamples.window(parts[1]);
    }

    /** "main:attempt:3" opens at the third question. */
    private static int startIndex(String target) {
        String marker = ":attempt:";
        if (!target.contains(marker)) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(
                    target.substring(target.indexOf(marker) + marker.length())) - 1);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static void capture(String target, String fakeUser) {
        int index = 0;
        for (Window window : Window.getWindows()) {
            if (!(window instanceof JFrame frame) || !frame.isShowing()) {
                continue;
            }
            JRootPane root = frame.getRootPane();
            BufferedImage image = new BufferedImage(
                    Math.max(root.getWidth(), 60),
                    Math.max(root.getHeight(), 60),
                    BufferedImage.TYPE_INT_RGB);
            Graphics2D canvas = image.createGraphics();
            // Match the screen metrics, or text laid out with fractional metrics
            // is painted wider than its box and every label looks truncated.
            canvas.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            canvas.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            root.printAll(canvas);
            canvas.dispose();

            String name = "shot-" + target.replace(':', '-')
                    + (index > 0 ? "-w" + index : "")
                    + (fakeUser != null ? "-user" : "") + ".png";
            File out = new File("build", name);
            try {
                out.getAbsoluteFile().getParentFile().mkdirs();
                ImageIO.write(image, "png", out);
                System.out.println("saved " + out.getAbsolutePath()
                        + " window=" + frame.getWidth() + "x" + frame.getHeight());
            } catch (Exception error) {
                System.err.println("Could not save " + out + ": " + error.getMessage());
            }
            index++;
        }
    }
}
