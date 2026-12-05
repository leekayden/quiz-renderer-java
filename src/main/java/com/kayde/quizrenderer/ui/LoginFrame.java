package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.api.Api;
import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.auth.DesktopOAuth;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Sign-in window: email and password, Google, or guest mode.
 *
 * <p>The password goes to the web app, which alone checks it, and is never
 * written anywhere on this machine. Accounts are created on the website.
 *
 * <p>The page sits in the north of a border layout, so a taller window leaves
 * empty space at the bottom instead of stretching the form.
 */
public final class LoginFrame extends JFrame {

    /** Called once authentication succeeds; {@code guest} marks the anonymous path. */
    public interface LoginListener {
        void onAuthenticated(boolean guest);
    }

    private static final int FORM_WIDTH = 420;

    private final AppConfig config;
    private final AuthService auth = new AuthService();
    private final LoginListener listener;

    private final JLabel statusLabel = Labels.small(" ");
    private final JButton google = Buttons.secondary(I18n.tr("login.google"), this::signInWithGoogle);
    private final JButton guest = Buttons.secondary(I18n.tr("login.guest"), this::continueAsGuest);

    private final JTextField signInEmail = new JTextField(20);
    private final JPasswordField signInPassword = new JPasswordField(20);
    private final JButton signInButton = Buttons.primary(I18n.tr("login.signIn"), this::submit);

    public LoginFrame(AppConfig config, LoginListener listener) {
        this.config = config;
        this.listener = listener;

        setTitle(I18n.tr("login.title"));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setResizable(false);
        setContentPane(buildContent());
        getRootPane().setDefaultButton(signInButton);
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                signInEmail.requestFocusInWindow();
            }
        });
        pack();
    }

    /** Opens the sign-in window on the event dispatch thread. */
    public static void open(AppConfig config, LoginListener listener) {
        SwingUtilities.invokeLater(() -> new LoginFrame(config, listener).setVisible(true));
    }

    private JComponent buildContent() {
        JPanel form = new JPanel(new MigLayout(
                "fillx, insets 28 28 22 28, wrap 1", "[" + FORM_WIDTH + "!]"));

        form.add(Labels.title(I18n.tr("app.title")), "alignx center");
        JLabel tagline = Labels.description(I18n.tr("login.tagline"));
        tagline.setHorizontalAlignment(SwingConstants.CENTER);
        form.add(tagline, "growx, gapbottom 18");

        JPanel card = Panels.card();
        card.add(Labels.heading(I18n.tr("login.signIn")), "growx");
        card.add(field(I18n.tr("login.email"), signInEmail), "growx, gaptop 10");
        card.add(field(I18n.tr("login.password"), signInPassword), "growx, gaptop 8");
        card.add(signInButton, "growx, gaptop 14");
        card.add(Buttons.compactLink(I18n.tr("login.createInstead"), LoginFrame::openSignUp),
                "alignx center, gaptop 6");
        form.add(card, "growx");

        form.add(statusLabel, "growx, gaptop 4");
        form.add(Panels.separator(), "growx, gaptop 14, gapbottom 12");
        form.add(google, "growx");
        form.add(guest, "growx, gaptop 6");

        JPanel root = new JPanel(new BorderLayout());
        root.add(form, BorderLayout.NORTH);
        return root;
    }

    /** Caption above the input: reads as one block and does not need a second column. */
    private JComponent field(String label, JComponent input) {
        JPanel block = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        block.setOpaque(false);
        JLabel caption = Labels.small(label);
        caption.setLabelFor(input);
        block.add(caption, "growx");
        block.add(input, "growx");
        return block;
    }

    private void submit() {
        String email = signInEmail.getText().trim();
        String password = new String(signInPassword.getPassword());
        if (email.isEmpty() || password.isEmpty()) {
            setStatus(I18n.tr("login.fillAll"), true);
            return;
        }
        // The password leaves with the request and is not kept.
        signInPassword.setText("");

        setBusy(true, I18n.tr("login.working"));
        Tasks.run("Sign-in", () -> auth.login(email, password),
                result -> {
                    setBusy(false, " ");
                    if (result.success()) {
                        authenticated();
                    } else {
                        setStatus(result.error(), true);
                    }
                },
                error -> {
                    setBusy(false, " ");
                    setStatus(Dialogs.describe(error), true);
                });
    }

    private void signInWithGoogle() {
        setBusy(true, I18n.tr("login.waitingBrowser"));
        Tasks.run("Google sign-in", () -> DesktopOAuth.run(config),
                result -> {
                    setBusy(false, " ");
                    if (result.success()) {
                        var login = auth.adoptSession(result.token(), result.user(),
                                AuthService.METHOD_GOOGLE);
                        if (login.success()) {
                            authenticated();
                            return;
                        }
                        setStatus(login.error(), true);
                    } else {
                        setStatus(result.error(), true);
                    }
                },
                error -> {
                    setBusy(false, " ");
                    setStatus(Dialogs.describe(error), true);
                });
    }

    /** Account creation lives on the website, so it opens there. */
    private static void openSignUp() {
        try {
            java.awt.Desktop.getDesktop().browse(
                    java.net.URI.create(Api.baseUrl() + "/register"));
        } catch (Exception e) {
            Dialogs.error(null, I18n.tr("login.createInstead"), e);
        }
    }

    private void continueAsGuest() {
        listener.onAuthenticated(true);
        dispose();
    }

    private void authenticated() {
        listener.onAuthenticated(false);
        dispose();
    }

    private void setBusy(boolean busy, String message) {
        signInButton.setEnabled(!busy);
        google.setEnabled(!busy);
        guest.setEnabled(!busy);
        setStatus(message, false);
    }

    private void setStatus(String message, boolean error) {
        statusLabel.setText(message == null || message.isBlank() ? " " : message);
        statusLabel.setForeground(error ? Palette.danger() : Palette.mutedText());
    }
}
