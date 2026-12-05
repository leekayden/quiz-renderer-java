package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.offline.LocalStore;
import com.kayde.quizrenderer.core.offline.UplinkService;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import java.awt.Dimension;
import java.util.List;

/**
 * Offline uplink manager: quizzes stored on this computer, local storage use,
 * and the queue of attempts waiting to sync.
 */
public final class UplinkView extends JPanel implements Refreshable {

    private static final long QUOTA_BYTES = 50L * 1024 * 1024;

    private final Navigator navigator;
    private final AppContext ctx;
    private final UplinkService uplink = new UplinkService();
    private final LocalStore store = new LocalStore();

    private final JPanel list = Panels.column();
    private final JProgressBar storage = new JProgressBar(0, 100);
    private final JLabel storageLabel = Labels.small(" ");
    private final JLabel pendingLabel = Labels.small(" ");
    private final JLabel summary = Labels.description(" ");

    public UplinkView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;

        add(Panels.header(I18n.tr("uplink.title"),
                I18n.tr("uplink.description"), null), "growx");

        JPanel cards = new JPanel(new MigLayout("fillx, insets 0, wrap 2", "[grow][grow]"));
        cards.setOpaque(false);

        JPanel storageCard = new JPanel(new MigLayout("fillx, wrap 1, insets 12", "[grow]"));
        storageCard.setBorder(BorderFactory.createLineBorder(Palette.border()));
        storageCard.add(Labels.small("Local storage"), "growx");
        storageCard.add(storageLabel, "growx, gaptop 2");
        storage.setBorderPainted(false);
        storage.setPreferredSize(new Dimension(0, 6));
        storageCard.add(storage, "growx, gaptop 4");
        cards.add(storageCard, "growx");

        JPanel syncCard = new JPanel(new MigLayout("fillx, insets 12", "[grow][]"));
        syncCard.setBorder(BorderFactory.createLineBorder(Palette.border()));
        JPanel syncText = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        syncText.setOpaque(false);
        syncText.add(Labels.small("Pending results"), "growx");
        syncText.add(pendingLabel, "growx");
        syncCard.add(syncText, "growx");
        syncCard.add(Buttons.secondary(I18n.tr("uplink.syncNow"), this::syncNow), "aligny bottom");
        cards.add(syncCard, "growx");

        add(cards, "growx, gaptop " + UiMetrics.SECTION_GAP);
        add(Labels.heading("Available quizzes"), "gaptop " + UiMetrics.SECTION_GAP);
        add(summary, "growx");
        JScrollPane scroll = Panels.pageScroll(list);
        add(scroll, "grow, pushy, gaptop " + UiMetrics.CONTROL_GAP);
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            Panels.clear(list);
            list.add(Labels.muted("Sign in to manage offline uplinks."));
            return;
        }
        summary.setText("Loading uplink state…");
        Tasks.run("Uplink state", () -> new State(
                        new QuizDao().page(new QuizDao.Filters(null, null, null,
                                QuizDao.Status.ACTIVE, 1, 100, false)),
                        store.uplinkedQuizzes(),
                        store.unsyncedAttempts(),
                        store.uplinkStorageBytes()),
                this::render,
                error -> {
                    Panels.clear(list);
                    list.add(Dialogs.inlineError("Could not load uplink state: "
                            + Dialogs.describe(error)));
                    summary.setText(" ");
                });
    }

    private void render(State state) {
        storage.setValue((int) Math.min(100, state.bytes() * 100 / QUOTA_BYTES));
        storageLabel.setText(human(state.bytes()) + " of " + human(QUOTA_BYTES) + " used");

        int unsynced = state.pending().size();
        pendingLabel.setForeground(unsynced == 0 ? Palette.mutedText() : Palette.warning());
        pendingLabel.setText(unsynced == 0
                ? "Everything is synced."
                : unsynced + " attempt(s) waiting"
                + (Database.healthy() ? "" : " — they upload when the connection returns"));

        Panels.clear(list);
        summary.setText(Labels.plural(state.quizzes().rows().size(), "quiz", "quizzes")
                + " available");
        if (state.quizzes().rows().isEmpty()) {
            list.add(Labels.muted("No quizzes available to uplink."));
            return;
        }
        List<String> uplinkedIds = state.uplinked().stream()
                .map(LocalStore.UplinkedQuiz::quizId).toList();
        for (QuizDao.QuizRow quiz : state.quizzes().rows()) {
            list.add(row(quiz, uplinkedIds.contains(quiz.id())), "growx");
        }
    }

    private JPanel row(QuizDao.QuizRow quiz, boolean uplinked) {
        JPanel row = new JPanel(new MigLayout("fillx, insets 10 12", "[grow][]"));
        row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Palette.border()));

        JPanel text = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        text.setOpaque(false);
        text.add(Labels.bold(quiz.title()), "growx");
        String description = MarkdownPane.plainText(quiz.description());
        if (description.length() > 90) {
            description = description.substring(0, 90) + "…";
        }
        text.add(Labels.small(quiz.questionCount() + " questions"
                + (description.isBlank() ? "" : " · " + description)), "growx");
        row.add(text, "growx");

        if (uplinked) {
            row.add(Labels.small("Uplinked"), "split 2");
            row.add(Buttons.flat("Remove", () -> changeUplink(quiz, false)));
        } else {
            row.add(Buttons.secondary("Uplink", () -> changeUplink(quiz, true)));
        }
        return row;
    }

    private void changeUplink(QuizDao.QuizRow quiz, boolean add) {
        Tasks.run(add ? "Uplink quiz" : "Remove uplink", () -> {
            if (add) {
                uplink.uplink(ctx.user().id(), quiz.id());
            } else {
                uplink.removeUplink(ctx.user().id(), quiz.id());
            }
            return true;
        }, done -> refresh(), error -> Dialogs.error(navigator.window(),
                add ? "Uplink quiz" : "Remove uplink", error));
    }

    private void syncNow() {
        Tasks.run("Sync offline attempts", () -> uplink.syncPending(ctx.user().id()),
                stats -> {
                    if (stats.synced() == 0 && stats.failed() == 0) {
                        Dialogs.info(navigator.window(), "Sync", "Nothing to sync.");
                    } else {
                        Dialogs.info(navigator.window(), "Sync",
                                "Synced " + stats.synced() + " attempt(s)"
                                        + (stats.failed() > 0
                                        ? "; " + stats.failed() + " failed" : "") + ".");
                    }
                    refresh();
                },
                error -> Dialogs.error(navigator.window(), "Sync", error));
    }

    private static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    private record State(QuizDao.Page quizzes, List<LocalStore.UplinkedQuiz> uplinked,
                         List<LocalStore.PendingAttempt> pending, long bytes) {
    }
}
