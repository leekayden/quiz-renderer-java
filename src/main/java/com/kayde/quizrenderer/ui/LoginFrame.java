package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.config.EnvImporter;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;

/**
 * Sign-in / registration window. Also hosts guest mode and handoff-link
 * login. On success hands the session to the MainFrame.
 */
public final class LoginFrame extends JFrame {

    public interface LoginListener {
        void onAuthenticated(boolean guest);
    }

    private final AppConfig config;
    private final AuthService auth = new AuthService();
    private final LoginListener listener;

    private final JTextField emailField = new JTextField(18);
    private final JPasswordField passwordField = new JPasswordField(18);
    private final JTextField nameField = new JTextField(18);
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton primaryButton = new JButton("Sign in");
    private boolean registerMode = false;

    public LoginFrame(AppConfig config, LoginListener listener) {
        this.config = config;
        this.listener = listener;
        setTitle("Quiz Renderer — Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setResizable(false);
        buildUi();
        pack();
        setLocationRelativeTo(null);
    }

    private void buildUi() {
        JPanel root = new JPanel(new MigLayout("fill, insets 24, wrap 1", "[430!]"));

        JLabel title = Tasks.heading("Quiz Renderer", 20f);
        JLabel subtitle = Tasks.muted("Sign in to your account, or continue as a guest.");

        // ── login / register card ────────────────────────────────────────
        JPanel form = new JPanel(new MigLayout("insets 0, wrap 2, hidemode 3", "[][grow]"));
        nameField.setToolTipText("Shown on your attempts");

        form.add(new JLabel("Name:"), "cell 0 0");
        form.add(nameField, "cell 1 0, growx");
        form.add(new JLabel("Email:"), "cell 0 1");
        form.add(emailField, "cell 1 1, growx");
        form.add(new JLabel("Password:"), "cell 0 2");
        form.add(passwordField, "cell 1 2, growx");

        nameField.setVisible(false);

        JPanel buttonRow = new JPanel(new MigLayout("insets 0, wrap 1, alignx center", "[]"));
        primaryButton.addActionListener(e -> submit());
        JButton toggle = Tasks.linkLike("Create an account", this::toggleMode);
        buttonRow.add(primaryButton, "alignx center");
        buttonRow.add(toggle, "alignx center");
        form.add(buttonRow, "span 2, growx, gaptop 10");

        // Handoff link: paste a /handoff/<token> URL from a source app.
        JPanel handoff = new JPanel(new MigLayout("insets 12 0 0 0, wrap 1", "[grow]"));
        JTextField handoffUrl = new JTextField();
        JButton handoffGo = new JButton("Use handoff link");
        handoff.add(Tasks.muted("Sign in with a handoff link from a source app (paste the URL):"));
        JPanel hRow = new JPanel(new MigLayout("insets 0, wrap 2", "[grow][]"));
        hRow.add(handoffUrl, "growx");
        hRow.add(handoffGo);
        handoff.add(hRow);
        handoffGo.addActionListener(e -> {
            String url = handoffUrl.getText().trim();
            if (url.isEmpty()) return;
            int i = url.indexOf("/handoff/");
            if (i < 0) {
                setStatus("Not a handoff link — expected a URL containing /handoff/", true);
                return;
            }
            useHandoff(url.substring(i + "/handoff/".length()));
        });

        // ── guest / footer ───────────────────────────────────────────────
        JButton guest = new JButton("Continue as Guest");
        guest.setToolTipText("Browse and take quizzes; attempts are not saved");
        guest.addActionListener(e -> {
            config.set("guest", "true");
            config.persist();
            listener.onAuthenticated(true);
            dispose();
        });
        JButton google = new JButton("Sign in with Google");
        google.setToolTipText("Opens your browser; needs the desktop-oauth-bridge route on the web app");
        google.addActionListener(e -> {
            setStatus("Waiting for browser sign-in…", false);
            google.setEnabled(false);
            Tasks.run("Google sign-in",
                    () -> com.kayde.quizrenderer.core.auth.DesktopOAuth.run(config, auth),
                    result -> {
                        google.setEnabled(true);
                        if (result.success()) {
                            listener.onAuthenticated(false);
                            dispose();
                        } else {
                            if (result.error() != null && result.error().contains("\n")) {
                                JOptionPane.showMessageDialog(LoginFrame.this, result.error(),
                                        "Google sign-in", JOptionPane.WARNING_MESSAGE);
                                setStatus("Google sign-in unavailable — see dialog.", true);
                            } else {
                                setStatus(result.error(), true);
                            }
                        }
                    },
                    err -> {
                        google.setEnabled(true);
                        setStatus(err.getMessage(), true);
                    });
        });

        root.add(title, "alignx center");
        root.add(subtitle, "alignx center, wrap 8");
        root.add(form, "growx");
        root.add(handoff, "growx");
        root.add(statusLabel, "growx, gaptop 6");
        root.add(new JSeparator(), "growx, gaptop 10");
        root.add(google, "growx, gaptop 10");
        root.add(guest, "growx, gaptop 6");

        setContentPane(root);
        getRootPane().setDefaultButton(primaryButton);
    }

    private void toggleMode() {
        registerMode = !registerMode;
        nameField.setVisible(registerMode);
        primaryButton.setText(registerMode ? "Create account" : "Sign in");
        setStatus(registerMode ? "Passwords must be at least 8 characters." : " ", false);
        pack();
    }

    private void submit() {
        setStatus("Working…", false);
        primaryButton.setEnabled(false);
        String email = emailField.getText().trim();
        String password = new String(passwordField.getPassword());
        String name = nameField.getText().trim();

        Tasks.run(registerMode ? "Registration" : "Sign-in",
                () -> registerMode ? auth.register(name, email, password) : auth.login(email, password),
                result -> {
                    primaryButton.setEnabled(true);
                    if (result.success()) {
                        listener.onAuthenticated(false);
                        dispose();
                    } else {
                        setStatus(result.error(), true);
                    }
                },
                err -> {
                    primaryButton.setEnabled(true);
                    setStatus(err.getMessage(), true);
                });
    }

    private void useHandoff(String token) {
        setStatus("Claiming handoff token…", false);
        Tasks.run("Handoff login", () -> auth.loginWithHandoffToken(token),
                result -> {
                    if (result.success()) {
                        listener.onAuthenticated(false);
                        dispose();
                    } else {
                        setStatus(result.error(), true);
                    }
                },
                err -> setStatus(err.getMessage(), true));
    }

    private void setStatus(String message, boolean error) {
        statusLabel.setText(message == null || message.isEmpty() ? " " : message);
        statusLabel.setForeground(error ? ThemeManager.danger() : ThemeManager.mutedFg());
    }

    /** First-run helper: import DB credentials from the sibling web repo's .env. */
    public static boolean offerEnvImport(AppConfig config, Component parent) {
        var envPath = EnvImporter.defaultWebEnvPath();
        if (config.isConfigured() || !java.nio.file.Files.exists(envPath)) {
            return config.isConfigured();
        }
        int choice = JOptionPane.showConfirmDialog(parent,
                "No database credentials found.\nImport them from the sibling web app's .env?\n"
                        + envPath,
                "First run", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            try {
                var imported = EnvImporter.fromDatabaseUrl(
                        EnvImporter.parseEnvFile(envPath).get("DATABASE_URL"));
                EnvImporter.apply(config, imported);
                config.persist();
                Database.init(config);
                return true;
            } catch (Exception e) {
                JOptionPane.showMessageDialog(parent,
                        "Import failed: " + e.getMessage(), "First run", JOptionPane.ERROR_MESSAGE);
            }
        }
        return false;
    }
}
