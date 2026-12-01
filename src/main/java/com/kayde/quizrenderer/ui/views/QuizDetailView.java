package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.db.QuizMutations;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.util.List;

/**
 * Quiz detail screen: badges, stats, group chips, question preview and the
 * start/resume/retake/uplink/edit/delete/restore actions (web parity).
 */
public class QuizDetailView extends JPanel {

    private final MainFrame frame;
    private final AppContext ctx;
    private final QuizDao quizDao = new QuizDao();
    private final JPanel body = new JPanel(new MigLayout("fillx, insets 0, wrap 1", "[grow]"));

    private String quizId;

    public QuizDetailView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET, "[grow]"));
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll, "grow");
    }

    public void load(String quizId) {
        this.quizId = quizId;
        body.removeAll();
        body.add(Tasks.muted("Loading…"));
        body.revalidate();

        boolean guest = !ctx.isLoggedIn();
        Tasks.run("Quiz detail", () -> {
            QuizDao.QuizDetail detail = quizDao.findDetail(quizId);
            QuizDao.UserState state = (detail != null && !guest)
                    ? quizDao.userState(ctx.user().id(), quizId) : null;
            return new Object[]{detail, state};
        }, data -> {
            QuizDao.QuizDetail detail = (QuizDao.QuizDetail) data[0];
            QuizDao.UserState state = (QuizDao.UserState) data[1];
            render(detail, state);
        }, err -> {
            body.removeAll();
            body.add(Tasks.muted("Could not load quiz: " + err.getMessage()));
            body.revalidate();
        });
    }

    private void render(QuizDao.QuizDetail detail, QuizDao.UserState state) {
        body.removeAll();
        if (detail == null) {
            body.add(Tasks.muted("Quiz not found."));
            body.revalidate();
            return;
        }

        QuizDao.QuizRow quiz = detail.row();
        QuizJson quizJson = detail.quizJson();
        boolean expired = Expiry.isExpired(quiz.expiresAt());
        int questionCount = quizJson.questions() == null ? quiz.questionCount() : quizJson.questions().size();
        int estimatedMinutes = (int) Math.ceil(questionCount * 1.5);

        // ── top bar: back link left, edit actions right (web parity) ────
        JPanel topBar = new JPanel(new BorderLayout(8, 0));
        topBar.setOpaque(false);
        JButton back = new JButton("← Back to " + (expired ? "archive" : "quizzes"));
        back.putClientProperty("JButton.buttonType", "flat");
        back.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        back.addActionListener(e -> frame.showView(MainFrame.View.QUIZZES));
        topBar.add(back, BorderLayout.WEST);
        JPanel editActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        editActions.setOpaque(false);
        if (ctx.isLoggedIn() && !expired) {
            JButton edit = new JButton("Edit quiz");
            edit.addActionListener(e ->
                    QuizEditorDialog.openEdit(frame, ctx, detail, id -> load(id)));
            editActions.add(edit);
        }
        if (ctx.isLoggedIn() && !expired) {
            boolean uplinked = state != null && state.uplinked();
            JButton uplinkBtn = new JButton(uplinked ? "Uplinked" : "Uplink (offline)");
            uplinkBtn.addActionListener(e -> Tasks.run("Uplink", () -> {
                if (uplinked) {
                    new com.kayde.quizrenderer.core.offline.UplinkService()
                            .removeUplink(ctx.user().id(), quiz.id());
                } else {
                    new com.kayde.quizrenderer.core.offline.UplinkService()
                            .uplink(ctx.user().id(), quiz.id());
                }
                return true;
            }, ok -> load(quiz.id()),
                    err -> JOptionPane.showMessageDialog(this, err.getMessage())));
            editActions.add(uplinkBtn);
        }
        if (ctx.isLoggedIn()) {
            JButton delete = new JButton("Delete");
            delete.setToolTipText("Delete this quiz and all its attempts");
            delete.addActionListener(e -> deleteDialog(quiz));
            editActions.add(delete);
        }
        topBar.add(editActions, BorderLayout.EAST);
        body.add(topBar, "growx, gapbottom 10");

        // ── header card ────────────────────────────────────────────────
        JPanel card = new JPanel(new MigLayout("fillx, insets 16, wrap 1", "[grow]"));

        JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        badges.setOpaque(false);
        if (quiz.subjectName() != null) badges.add(Badges.muted(quiz.subjectName()));
        badges.add(Badges.muted(quiz.feedbackMode().toLowerCase() + " feedback"));
        if (quiz.sourceApp() != null) badges.add(Badges.pill(quiz.sourceApp(), ThemeManager.accent()));
        badges.add(Badges.muted(expired
                ? "Archived — expired " + Expiry.formatDate(quiz.expiresAt())
                : "Expires " + Expiry.formatDate(quiz.expiresAt())));
        badges.add(Badges.muted(quiz.isPublic() ? "Public" : "Private"));
        if (quiz.accessCode() != null) {
            badges.add(Badges.pill("Access code required", ThemeManager.warning()));
            if (ctx.isLoggedIn() && ctx.user().isAdmin()) {
                badges.add(Badges.pill(quiz.accessCode(), ThemeManager.warning()));
            }
        }
        card.add(badges, "growx");

        JLabel title = Tasks.heading(quiz.title(), 20f);
        card.add(title, "growx, gaptop 4");
        if (quiz.description() != null && !quiz.description().isBlank()) {
            MarkdownPane desc = new MarkdownPane();
            desc.setFont(desc.getFont().deriveFont(12f));
            desc.setMarkdown(quiz.description());
            card.add(desc, "growx");
        }

        // stats — section divided by a top border like the web card
        JPanel stats = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 0));
        stats.setOpaque(false);
        stats.add(Badges.muted(questionCount + " questions"));
        stats.add(Badges.muted("~" + estimatedMinutes + " min"));
        if (quizJson.timeLimit() != null && quizJson.timeLimit() > 0) {
            stats.add(Badges.muted((quizJson.timeLimit().intValue() / 60) + " min time limit"));
        }
        if (quizJson.coverNotes() != null && !quizJson.coverNotes().isEmpty()) {
            stats.add(Badges.muted(quizJson.coverNotes().size() + " cover notes"));
        }
        stats.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                UIManager.getColor("Component.borderColor")));
        card.add(stats, "growx, gaptop 12");

        // groups
        if (!detail.groups().isEmpty()) {
            JPanel groups = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
            groups.setOpaque(false);
            for (QuizDao.GroupRef g : detail.groups()) {
                String label = g.parentName() != null ? g.parentName() + " / " + g.name() : g.name();
                groups.add(Badges.muted(label));
            }
            groups.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                    UIManager.getColor("Component.borderColor")));
            card.add(groups, "growx, gaptop 12");
        }

        // actions — primary start/resume row (edit/delete live in the top bar)
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        if (expired) {
            actions.add(Tasks.muted("New attempts are disabled while this quiz is archived."));
            if (ctx.isLoggedIn()) {
                actions.add(new JButton("View past attempts") {{
                    addActionListener(e -> frame.showView(MainFrame.View.ATTEMPTS));
                }});
                JButton restore = new JButton("Restore…");
                restore.setToolTipText("Reopen this quiz by setting a new expiry date");
                restore.addActionListener(e -> restoreDialog(quiz.id()));
                actions.add(restore);
            }
        } else {
            String startLabel = state != null && state.inProgressAttemptId() != null ? "Resume attempt"
                    : (state != null && state.submittedCount() > 0 ? "Retake quiz" : "Start quiz");
            JButton start = new JButton(startLabel);
            start.addActionListener(e ->
                    AttemptFlow.open(frame, ctx, quiz.id(), state == null ? null : state.inProgressAttemptId()));
            actions.add(start);
            if (state != null && state.inProgressAttemptId() != null) {
                JButton newAttempt = new JButton("Start new attempt");
                newAttempt.addActionListener(e -> AttemptFlow.open(frame, ctx, quiz.id(), null));
                actions.add(newAttempt);
            }
            if (!ctx.isLoggedIn()) {
                actions.add(Tasks.muted("Guest attempts are scored immediately and not saved."));
            }
        }
        actions.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                UIManager.getColor("Component.borderColor")));
        card.add(actions, "growx, gaptop 12");
        card.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
        body.add(card, "growx");

        // ── archived banner is folded into badges/actions above (web shows a
        //    banner; the actions area carries the same information here) ────

        // ── question preview ───────────────────────────────────────────
        if (quizJson.questions() != null && !quizJson.questions().isEmpty()) {
            JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            list.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
            List<Question> qs = quizJson.questions();
            for (int i = 0; i < qs.size(); i++) {
                Question q = qs.get(i);
                JPanel row = new JPanel(new MigLayout("fillx, insets 8 12 8 12", "[][grow][]"));
                row.add(Tasks.muted(String.valueOf(i + 1)), "");
                JLabel text = new JLabel(previewText(q.text()));
                row.add(text, "growx");
                row.add(Badges.muted(q.displayType()), "");
                if (i > 0) {
                    row.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                            UIManager.getColor("Component.borderColor")));
                }
                list.add(row, "growx");
            }
            JLabel heading = Tasks.heading("Questions (" + qs.size() + ")", 13f);
            heading.setForeground(ThemeManager.mutedFg());
            body.add(heading, "growx, gaptop 16, gapbottom 6");
            body.add(list, "growx");
        }

        body.revalidate();
        body.repaint();
    }

    private static String previewText(String text) {
        String plain = com.kayde.quizrenderer.ui.components.MarkdownPane.plainText(text);
        return plain.length() > 100 ? plain.substring(0, 100) + "…" : plain;
    }

    private void restoreDialog(String quizId) {
        java.time.LocalDate min = Expiry.minRestoreDate(Instant.now());
        java.time.LocalDate def = Expiry.defaultRestoreDate(Instant.now());
        JPanel panel = new JPanel(new MigLayout("wrap 2", "[][120!]"));
        JTextField field = new JTextField(def.toString());
        panel.add(new JLabel("Restore until (YYYY-MM-DD):"));
        panel.add(field);
        int ok = JOptionPane.showConfirmDialog(this, panel, "Restore quiz",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        String value = field.getText().trim();
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            JOptionPane.showMessageDialog(this, "Pick a valid date (YYYY-MM-DD).", "Restore", JOptionPane.ERROR_MESSAGE);
            return;
        }
        java.time.LocalDate date;
        try {
            date = java.time.LocalDate.parse(value);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Pick a valid date (YYYY-MM-DD).", "Restore", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (date.isBefore(min)) {
            JOptionPane.showMessageDialog(this, "New expiry must be tomorrow or later.", "Restore", JOptionPane.ERROR_MESSAGE);
            return;
        }
        Instant newExpiry = Expiry.restoreEndOfDay(date);
        Tasks.run("Restore quiz", () -> {
            new QuizMutations().restore(quizId, newExpiry);
            return true;
        }, success -> {
            JOptionPane.showMessageDialog(this, "Quiz restored until " + value + ".", "Restore", JOptionPane.INFORMATION_MESSAGE);
            load(quizId);
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Restore", JOptionPane.ERROR_MESSAGE));
    }

    private void deleteDialog(QuizDao.QuizRow quiz) {
        int ok = JOptionPane.showConfirmDialog(this,
                "Delete \"" + quiz.title() + "\"?\nAll attempts and memberships are deleted too.",
                "Delete quiz", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        Tasks.run("Delete quiz", () -> {
            new QuizMutations().delete(quiz.id());
            return true;
        }, success -> frame.showView(MainFrame.View.QUIZZES),
                err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Delete", JOptionPane.ERROR_MESSAGE));
    }
}
