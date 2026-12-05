package com.kayde.quizrenderer;

import com.kayde.quizrenderer.cli.CommandLine;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.LoginFrame;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.SettingsDialog;

import javax.swing.SwingUtilities;

/**
 * Application entry point.
 *
 * <p>Command-line work ({@code --check}, self-tests, the screenshot harness)
 * lives in {@link CommandLine}; this class only knows the version and how to
 * start the desktop UI.
 */
public final class App {

    public static final String VERSION = App.class.getPackage()
            .getImplementationVersion() == null
            ? "development"
            : App.class.getPackage().getImplementationVersion();

    private App() {
    }

    public static void main(String[] args) throws Exception {
        CommandLine.run(args);
    }

    /**
     * Starts the desktop UI: restore a session when possible, otherwise show
     * the sign-in window. Guest browsing stays available without a database.
     */
    public static void startUi(AppConfig config) {
        I18n.init(config);
        ThemeManager.install(config);
        SettingsDialog.applyTooltipSetting(config);
        SwingUtilities.invokeLater(() -> {
            AppContext ctx = AppContext.init(config);

            if (config.isConfigured()) {
                // An unreachable database must not stop the window from
                // opening: the app starts offline and says so in the status
                // bar, which is what the offline screens are for.
                try {
                    Database.init(config);
                } catch (RuntimeException error) {
                    System.err.println("Database unavailable: "
                            + Dialogs.describe(error));
                }
            }
            boolean ready = config.isConfigured()
                    || LoginFrame.offerEnvImport(config, null);
            if (ready) {
                var restored = ctx.auth.tryRestoreSession();
                if (restored.success()) {
                    ctx.setUser(restored.user());
                    MainFrame.launchAfterAuth(ctx, false);
                    return;
                }
            }
            LoginFrame.open(config, guest -> MainFrame.launchAfterAuth(ctx, guest));
        });
    }
}
