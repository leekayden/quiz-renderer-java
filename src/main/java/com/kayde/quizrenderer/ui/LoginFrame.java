package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.config.EnvImporter;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Sign-in window: password sign-in, account creation, Google, a handoff link and
 * guest mode.
 *
 * <p>Sign-in and registration are two cards of one panel, so switching modes
 * keeps the window in place. Each card owns its own fields: a Swing component can
 * live in only one container, and sharing them moves them into the hidden card.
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

    private final JPanel formSlot = new JPanel(new BorderLayout());
    private final JPanel signInCard;
    private final JPanel registerCard;
    private final JLabel statusLabel = Labels.small(" ");
    private final JButton google = Buttons.secondary(I18n.tr("login.google"), this::signInWithGoogle);
    private final JButton guest = Buttons.secondary(I18n.tr("login.guest"), this::continueAsGuest);

    private final JTextField signInEmail = new JTextField(20);
    private final JPasswordField signInPassword = new JPasswordField(20);
    private final JButton signInButton = Buttons.primary(I18n.tr("login.signIn"), () -> submit(false));

    private final JTextField registerName = new JTextField(20);
    private final JTextField registerEmail = new JTextField(20);
    private final JPasswordField registerPassword = new JPasswordField(20);
    private final JButton registerButton = Buttons.primary(I18n.tr("login.createAccount"), () -> submit(true));

    public LoginFrame(AppConfig config, LoginListener listener) {
        this.config = config;
        this.listener = listener;
        this.signInCard = buildSignInCard();
        this.registerCard = buildRegisterCard();

        setTitle(I18n.tr("login.title"));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setResizable(false);
        setContentPane(buildContent());
        showMode(false);
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                signInEmail.requestFocusInWindow();
            }
        });
    }

    /** Opens the sign-in window on the event dispatch thread. */
    public static void open(AppConfig config, LoginListener listener) {
        SwingUtilities.invokeLater(() -> new LoginFrame(config, listener).setVisible(true));
    }

    private JPanel buildContent() {
        JPanel form = new JPanel(new MigLayout(
                "fillx, insets 28 28 22 28, wrap 1", "[" + FORM_WIDTH + "!]"));

        form.add(Labels.title(I18n.tr("app.title")), "alignx center");
        JLabel tagline = Labels.description(I18n.tr("login.tagline"));
        tagline.setHorizontalAlignment(SwingConstants.CENTER);
        form.add(tagline, "growx, gapbottom 18");

        form.add(formSlot, "growx");

        form.add(statusLabel, "growx, gaptop 4");
        form.add(Panels.separator(), "growx, gaptop 14, gapbottom 12");
        form.add(google, "growx");
        form.add(guest, "growx, gaptop 6");
        form.add(handoffSection(), "growx, gaptop 12");

        JPanel root = new JPanel(new BorderLayout());
        root.add(form, BorderLayout.NORTH);
        return root;
    }

    private JPanel buildSignInCard() {
        JPanel card = Panels.card();
        card.add(Labels.heading(I18n.tr("login.signIn")), "growx");
        card.add(field(I18n.tr("login.email"), signInEmail), "growx, gaptop 10");
        card.add(field(I18n.tr("login.password"), signInPassword), "growx, gaptop 8");
        card.add(signInButton, "growx, gaptop 14");
        card.add(Buttons.compactLink(I18n.tr("login.createInstead"), () -> showMode(true)),
                "alignx center, gaptop 6");
        return card;
    }

    private JPanel buildRegisterCard() {
        JPanel card = Panels.card();
        card.add(Labels.heading(I18n.tr("login.createAccount")), "growx");
        card.add(field(I18n.tr("login.name"), registerName), "growx, gaptop 10");
        card.add(field(I18n.tr("login.email"), registerEmail), "growx, gaptop 8");
        card.add(field(I18n.tr("login.password"), registerPassword), "growx, gaptop 8");
        card.add(Labels.small(I18n.tr("login.passwordHint")), "growx");
        card.add(registerButton, "growx, gaptop 14");
        card.add(Buttons.compactLink(I18n.tr("login.haveAccount"), () -> showMode(false)),
                "alignx center, gaptop 6");
        return card;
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

    private JComponent handoffSection() {
        JPanel container = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        container.setOpaque(false);

        JTextField url = new JTextField();
        url.setToolTipText(I18n.tr("login.handoff.tooltip"));
        url.getAccessibleContext().setAccessibleName(I18n.tr("login.handoff.accessible"));
        JButton use = Buttons.secondary(I18n.tr("login.signIn"), () -> useHandoff(url.getText()));

        JPanel row = new JPanel(new MigLayout("insets 0", "[grow]8[]"));
        row.setOpaque(false);
        row.add(url, "growx");
        row.add(use);
        row.setVisible(false);

        JToggleButton disclosure = new JToggleButton(I18n.tr("login.handoff.toggle"));
        disclosure.putClientProperty("JButton.buttonType", "borderless");
        disclosure.setFont(Typography.small());
        disclosure.setForeground(Palette.mutedText());
        disclosure.addActionListener(e -> {
            row.setVisible(disclosure.isSelected());
            revalidate();
            repaint();
            if (disclosure.isSelected()) {
                url.requestFocusInWindow();
            }
        });

        container.add(disclosure, "alignx center, growx");
        container.add(row, "growx, gaptop 4");
        return container;
    }

    private void showMode(boolean register) {
        formSlot.removeAll();
        formSlot.add(register ? registerCard : signInCard, BorderLayout.CENTER);
        formSlot.revalidate();
        formSlot.repaint();
        getRootPane().setDefaultButton(register ? registerButton : signInButton);
        setStatus(register ? I18n.tr("login.passwordLength") : " ", false);
        (register ? registerName : signInEmail).requestFocusInWindow();
        pack();
    }

    private void submit(boolean register) {
        String email = (register ? registerEmail : signInEmail).getText().trim();
        String password = new String((register ? registerPassword : signInPassword).getPassword());
        String name = registerName.getText().trim();
        if (email.isEmpty() || password.isEmpty() || (register && name.isEmpty())) {
            setStatus(I18n.tr("login.fillAll"), true);
            return;
        }

        setBusy(true, I18n.tr("login.working"));
        Tasks.run(register ? "Registration" : "Sign-in",
                () -> register ? auth.register(name, email, password) : auth.login(email, password),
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
        Tasks.run("Google sign-in", () -> com.kayde.quizrenderer.core.auth.DesktopOAuth.run(config, auth),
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

    private void useHandoff(String url) {
        String token = handoffToken(url == null ? "" : url.trim());
        if (token == null) {
            setStatus(I18n.tr("login.handoffInvalid"), true);
            return;
        }
        setBusy(true, I18n.tr("login.claiming"));
        Tasks.run("Handoff sign-in", () -> auth.loginWithHandoffToken(token),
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

    /** Extracts the token from {@code .../handoff/<token>}, or null when absent. */
    static String handoffToken(String url) {
        String marker = "/handoff/";
        int start = url.indexOf(marker);
        if (start < 0) {
            return null;
        }
        String token = url.substring(start + marker.length()).trim();
        int end = indexOfAny(token, '/', '?', '#');
        if (end >= 0) {
            token = token.substring(0, end);
        }
        return token.isBlank() ? null : token;
    }

    private static int indexOfAny(String text, char... chars) {
        int found = -1;
        for (char c : chars) {
            int index = text.indexOf(c);
            if (index >= 0 && (found < 0 || index < found)) {
                found = index;
            }
        }
        return found;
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
        registerButton.setEnabled(!busy);
        google.setEnabled(!busy);
        guest.setEnabled(!busy);
        setStatus(message, false);
    }

    private void setStatus(String message, boolean error) {
        statusLabel.setText(message == null || message.isBlank() ? " " : message);
        statusLabel.setForeground(error ? Palette.danger() : Palette.mutedText());
    }

    /** First-run helper: import database credentials from the sibling web repo. */
    public static boolean offerEnvImport(AppConfig config, Component parent) {
        Path envPath = EnvImporter.defaultWebEnvPath();
        if (config.isConfigured() || !Files.exists(envPath)) {
            return config.isConfigured();
        }
        boolean importNow = Dialogs.confirm(parent, I18n.tr("login.firstRun.title"),
                I18n.tr("login.firstRun.message", envPath), I18n.tr("login.firstRun.import"));
        if (!importNow) {
            return false;
        }
        try {
            var imported = EnvImporter.fromDatabaseUrl(
                    EnvImporter.parseEnvFile(envPath).get("DATABASE_URL"));
            EnvImporter.apply(config, imported);
            config.persist();
        } catch (Exception e) {
            Dialogs.error(parent, I18n.tr("login.firstRun.title"),
                    I18n.tr("login.firstRun.readFailed", Dialogs.describe(e)));
            return false;
        }

        // The credentials are saved. Opening the pool is a separate
        // outcome: an unreachable server leaves the app offline, not
        // unconfigured.
        try {
            Database.init(config);
        } catch (RuntimeException error) {
            System.err.println("Database unavailable: " + Dialogs.describe(error));
        }
        return true;
    }
}
