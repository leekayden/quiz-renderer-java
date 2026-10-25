package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.offline.LocalStore;
import com.kayde.quizrenderer.core.offline.UplinkService;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * Offline Uplink manager (web /uplink parity): register quizzes for offline
 * taking (server + local H2), remove uplinks, see local storage usage, and
 * sync pending offline attempts.
 */
public class UplinkView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final AppContext ctx;
    private final UplinkService uplink = new UplinkService();
    private final LocalStore store = new LocalStore();
    private final JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
    private final JProgressBar storage = new JProgressBar(0, 100);
    private final JLabel storageLabel = Tasks.muted(" ");
    private final JLabel pendingLabel = Tasks.muted(" ");

    public UplinkView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("Offline Uplink Manager", 18f));
        add(Tasks.muted("Uplink quizzes to this computer to take them without a connection. "
                + "Scores are stored locally and sync automatically when you reconnect."), "wrap 10");

        JPanel storageCard = new JPanel(new MigLayout("fillx, wrap 1, insets 10", "[grow]"));
        storageCard.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        storage.setPreferredSize(new Dimension(0, 6));
        storageCard.add(storageLabel, "growx, wrap 2");
        storageCard.add(storage, "growx");
        add(storageCard, "growx, wrap 8");

        JPanel pendingCard = new JPanel(new MigLayout("fillx, insets 10", "[grow][]"));
        pendingCard.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        pendingCard.add(pendingLabel, "growx");
        JButton sync = new JButton("Sync now");
        sync.addActionListener(e -> syncNow());
        pendingCard.add(sync);
        add(pendingCard, "growx, wrap 8");

        JLabel available = Tasks.heading("Available Quizzes", 13f);
        add(available, "wrap 4");
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 0));
        add(scroll, "grow, pushy");
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            list.removeAll();
            list.add(Tasks.muted("Log in to manage offline uplinks."));
            list.revalidate();
            return;
        }
        Tasks.run("Uplink state", () -> {
            var quizzes = new QuizDao().page(new QuizDao.Filters(
                    null, null, null, QuizDao.Status.ACTIVE, 1, 100, false));
            var uplinked = store.uplinkedQuizzes();
            var pending = store.unsyncedAttempts();
            long bytes = store.uplinkStorageBytes();
            return new Object[]{quizzes, uplinked, pending, bytes};
        }, this::render,
                err -> {
                    list.removeAll();
                    list.add(Tasks.muted("Could not load uplink state: " + err.getMessage()));
                    list.revalidate();
                });
    }

    private void render(Object[] data) {
        QuizDao.Page quizzes = (QuizDao.Page) data[0];
        @SuppressWarnings("unchecked")
        List<LocalStore.UplinkedQuiz> uplinked = (List<LocalStore.UplinkedQuiz>) data[1];
        @SuppressWarnings("unchecked")
        List<LocalStore.PendingAttempt> pending = (List<LocalStore.PendingAttempt>) data[2];
        long bytes = (Long) data[3];

        // Storage bar: cap the visual at 50 MB.
        long quota = 50L * 1024 * 1024;
        storage.setValue((int) Math.min(100, bytes * 100 / quota));
        storageLabel.setText("Local Storage Used — " + human(bytes) + " / " + human(quota));

        int unsynced = pending.size();
        pendingLabel.setText(unsynced == 0
                ? "All offline attempts are synced."
                : unsynced + " offline attempt(s) waiting to sync"
                        + (Database.healthy() ? "" : " — will upload when the connection returns"));
        pendingLabel.setForeground(unsynced == 0 ? ThemeManager.mutedFg() : ThemeManager.warning());

        var uplinkedIds = uplinked.stream().map(LocalStore.UplinkedQuiz::quizId).toList();
        list.removeAll();
        if (quizzes.rows().isEmpty()) {
            list.add(Tasks.muted("No quizzes available to uplink."));
        }
        for (QuizDao.QuizRow q : quizzes.rows()) {
            boolean isUplinked = uplinkedIds.contains(q.id());
            JPanel row = new JPanel(new MigLayout("fillx, insets 8 12", "[grow]"));
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                    UIManager.getColor("Component.borderColor")));
            if (isUplinked) {
                Color accent = ThemeManager.accent();
                row.setBackground(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 22));
                row.setOpaque(true);
            }
            JPanel info = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
            info.setOpaque(false);
            info.add(new JLabel(q.title()));
            info.add(Tasks.muted(q.questionCount() + " questions"
                    + (q.description() == null ? "" : " · " + q.description())));
            row.add(info, "growx");
            if (isUplinked) {
                row.add(new JLabel("Uplinked"));
                JButton remove = new JButton("Remove");
                String quizId = q.id();
                remove.addActionListener(e -> Tasks.run("Remove uplink", () -> {
                    uplink.removeUplink(ctx.user().id(), quizId);
                    return true;
                }, ok -> refresh(),
                        err -> JOptionPane.showMessageDialog(this, err.getMessage())));
                row.add(remove);
            } else {
                JButton exec = new JButton("EXEC");
                String quizId = q.id();
                exec.addActionListener(e -> Tasks.run("Uplink quiz", () -> {
                    uplink.uplink(ctx.user().id(), quizId);
                    return true;
                }, ok -> refresh(),
                        err -> JOptionPane.showMessageDialog(this, err.getMessage())));
                row.add(exec);
            }
            list.add(row, "growx");
        }
        list.revalidate();
        list.repaint();
    }

    private void syncNow() {
        Tasks.run("Sync offline attempts", () -> uplink.syncPending(ctx.user().id()),
                stats -> {
                    if (stats.synced() == 0 && stats.failed() == 0) {
                        JOptionPane.showMessageDialog(this, "Nothing to sync.");
                    } else {
                        JOptionPane.showMessageDialog(this,
                                "Synced " + stats.synced() + " attempt(s)"
                                        + (stats.failed() > 0 ? "; " + stats.failed() + " failed" : "") + ".",
                                "Sync", JOptionPane.INFORMATION_MESSAGE);
                    }
                    refresh();
                },
                err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Sync", JOptionPane.ERROR_MESSAGE));
    }

    private static String human(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / (1024.0 * 1024));
    }
}
