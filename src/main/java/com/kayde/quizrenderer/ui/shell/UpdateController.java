package com.kayde.quizrenderer.ui.shell;

import com.kayde.quizrenderer.App;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.update.GitHubUpdater;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;

import javax.swing.Action;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.io.IOException;
import java.util.Optional;

/**
 * Checks GitHub Releases, downloads a newer build and hands it to the updater
 * helper, reporting progress through one action and the status bar.
 *
 * <p>Split out of {@code MainFrame}: the window should not know how an update
 * is staged, and this class is easier to reason about (and test) on its own.
 */
public final class UpdateController {

    /** Where the controller reports progress. */
    public interface Feedback {
        void status(String text);

        void problem(String text);
    }

    private final Window owner;
    private final AppConfig config;
    private final Feedback feedback;
    private final GitHubUpdater updater = new GitHubUpdater();
    private final Action action;

    private GitHubUpdater.Release available;
    private boolean checking;
    private boolean downloading;

    public UpdateController(Window owner, AppConfig config, Feedback feedback) {
        this.owner = owner;
        this.config = config;
        this.feedback = feedback;
        this.action = Actions.of(I18n.tr("menu.help.updates"), this::checkOrInstall);
        this.action.putValue(Action.SHORT_DESCRIPTION,
                "Check GitHub for a newer Quiz Renderer release");
    }

    /** The single action behind the sidebar button and the Help menu item. */
    public Action action() {
        return action;
    }

    /** Silent check at start-up; failures stay in the log and status bar. */
    public void checkOnStartup() {
        if (config.checkUpdatesOnStart()) {
            check(false);
        }
    }

    private void checkOrInstall() {
        if (available == null) {
            check(true);
        } else {
            promptToInstall();
        }
    }

    private void check(boolean announce) {
        if (checking || downloading) {
            return;
        }
        if (GitHubUpdater.installationRoot().isEmpty()) {
            if (announce) {
                Dialogs.info(owner, "Check for updates",
                        "In-place updates are available from the installed Windows app.");
            }
            return;
        }
        checking = true;
        setBusy(true, "Checking for updates…");
        Tasks.run("Update check", () -> updater.latestAvailable(App.VERSION), release -> {
            checking = false;
            setBusy(false, "Version " + App.VERSION);
            available = release.orElse(null);
            if (available == null) {
                if (announce) {
                    Dialogs.info(owner, "No updates available",
                            "You are using the latest available version.");
                }
            } else {
                action.putValue(Action.NAME, "Update to " + available.tag());
                action.putValue(Action.SHORT_DESCRIPTION,
                        "Download and install " + available.tag());
                // A start-up check that stays silent is only a relabelled button;
                // offer the update instead, as the manual check does.
                if (!announce) {
                    promptToInstall();
                }
            }
        }, error -> {
            checking = false;
            setBusy(false, "Version " + App.VERSION);
            feedback.problem("Could not check for updates");
            if (announce) {
                Dialogs.error(owner, "Update check failed", error);
            }
        });
    }

    private void promptToInstall() {
        GitHubUpdater.Release release = available;
        if (release == null || downloading) {
            return;
        }

        JPanel message = new JPanel(new BorderLayout(0, 8));
        message.add(new JLabel("Version " + release.tag()
                + " is available. The app will close, update and restart."),
                BorderLayout.NORTH);
        if (!release.notes().isBlank()) {
            JTextArea notes = new JTextArea(release.notes(), 9, 56);
            notes.setEditable(false);
            notes.setLineWrap(true);
            notes.setWrapStyleWord(true);
            notes.setCaretPosition(0);
            JScrollPane scroll = Panels.scroll(notes);
            scroll.setPreferredSize(new Dimension(520, 200));
            message.add(scroll, BorderLayout.CENTER);
        }
        int choice = JOptionPane.showConfirmDialog(owner, message, "Update Quiz Renderer",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.INFORMATION_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            download(release);
        }
    }

    private void download(GitHubUpdater.Release release) {
        downloading = true;
        setBusy(true, "Downloading " + release.tag() + "…");
        Tasks.run("Update download",
                () -> updater.downloadAndStage(release, this::progress),
                prepared -> {
                    try {
                        updater.startApplier(prepared);
                        feedback.status("Update ready; restarting…");
                        Timer restart = new Timer(1200, e -> System.exit(0));
                        restart.setRepeats(false);
                        restart.start();
                    } catch (IOException error) {
                        downloadFailed(error);
                    }
                },
                this::downloadFailed);
    }

    private void progress(int percent) {
        feedback.status("Downloading update: " + percent + "%");
    }

    private void downloadFailed(Throwable error) {
        downloading = false;
        setBusy(false, "Version " + App.VERSION);
        action.putValue(Action.NAME, available == null ? "Check for updates" : "Retry update");
        feedback.problem("Update failed");
        Dialogs.error(owner, "Update failed",
                Dialogs.describe(error) + "\n\nStaged files are kept in "
                        + AppConfig.CONFIG_DIR.resolve("update")
                        + ". If applying started, see apply.log there.");
    }

    private void setBusy(boolean busy, String label) {
        action.setEnabled(!busy);
        feedback.status(label);
    }

    /** Exposed for the About dialog. */
    public Optional<GitHubUpdater.Release> availableRelease() {
        return Optional.ofNullable(available);
    }
}
