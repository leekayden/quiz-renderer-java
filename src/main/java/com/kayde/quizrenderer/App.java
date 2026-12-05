package com.kayde.quizrenderer;

import com.kayde.quizrenderer.cli.CommandLine;
import com.kayde.quizrenderer.core.api.Api;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.LoginFrame;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.views.SettingsDialog;

import javax.swing.SwingUtilities;

/**
 * Application entry point.
 *
 * <p>Command-line work ({@code --check}, the screenshot harness) lives in
 * {@link CommandLine}; this class only knows the version and how to start the
 * desktop UI. The app holds no credentials: it talks only to the web app.
 */
public final class App {

    public static final String VERSION = App.class.getPackage()
            .getImplementationVersion() == null
            ? "development"
            : App.class.getPackage().getImplementationVersion();

    private App() {
    }

    public static void main(String[] args) throws Exception {
        Api.setBaseUrl(AppConfig.load().serverUrl());
        CommandLine.run(args);
    }

    /**
     * Starts the desktop UI: restore the saved session when there is one,
     * otherwise show the sign-in window. Guest browsing needs no account.
     */
    public static void startUi(AppConfig config) {
        I18n.init(config);
        ThemeManager.install(config);
        SettingsDialog.applyTooltipSetting(config);
        SwingUtilities.invokeLater(() -> {
            AppContext ctx = AppContext.init(config);
            var restored = ctx.auth.tryRestoreSession();
            if (restored.success()) {
                ctx.setUser(restored.user());
                MainFrame.launchAfterAuth(ctx, false);
                return;
            }
            LoginFrame.open(config, guest -> MainFrame.launchAfterAuth(ctx, guest));
        });
    }
}
