package com.kayde.quizrenderer.ui.views;

import com.formdev.flatlaf.FlatClientProperties;
import com.kayde.quizrenderer.core.api.Parallel;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.api.QuizMutations;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.offline.UplinkService;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Font;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Quiz detail: metadata, actions and a preview of the questions. */
public final class QuizDetailView extends JPanel {

    private final Navigator navigator;
    private final AppContext ctx;
    private final QuizDao quizzes = new QuizDao();
    private final JPanel body = Panels.column();

    private String quizId;

    public QuizDetailView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET, "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;
        add(Panels.pageScroll(body), "grow");
    }

    public void reload() {
        if (quizId != null) {
            load(quizId);
        }
    }

    public void load(String quizId) {
        this.quizId = quizId;
        Panels.clear(body);
        body.add(Labels.muted(I18n.tr("quizDetail.loading")));

        boolean guest = !ctx.isLoggedIn();
        String userId = guest ? null : ctx.user().id();
        Tasks.run("Quiz detail", () -> {
            var detail = Parallel.async(() -> quizzes.findDetail(quizId));
            var state = Parallel.async(() -> userId == null ? null : quizzes.userState(userId, quizId));
            return new Detail(Parallel.await(detail), Parallel.await(state));
        },
                data -> render(data.detail(), data.state()),
                error -> {
                    Panels.clear(body);
                    body.add(Dialogs.inlineError(I18n.tr("quizDetail.loadError",
                            Dialogs.describe(error))));
                });
    }

    private void render(QuizDao.QuizDetail detail, QuizDao.UserState state) {
        Panels.clear(body);
        if (detail == null) {
            body.add(Labels.muted(I18n.tr("quizDetail.notFound")));
            return;
        }

        QuizDao.QuizRow quiz = detail.row();
        QuizJson json = detail.quizJson();
        boolean expired = Expiry.isExpired(quiz.expiresAt());
        int questionCount = json.questions() == null ? quiz.questionCount()
                : json.questions().size();

        body.add(topBar(detail, expired, state), "growx");
        body.add(heroCard(quiz, detail, json, state, expired, questionCount),
                "growx, gaptop " + UiMetrics.CONTROL_GAP);

        if (json.questions() != null && !json.questions().isEmpty()) {
            body.add(Labels.heading(I18n.tr("quizDetail.questions", json.questions().size())),
                    "gaptop 20, gapbottom 6");
            body.add(questionPreview(json.questions()), "growx");
        }
        body.revalidate();
        body.repaint();
    }

    private JPanel topBar(QuizDao.QuizDetail detail, boolean expired, QuizDao.UserState state) {
        JPanel bar = new JPanel(new MigLayout("fillx, insets 0", "[]push[]"));
        bar.setOpaque(false);

        String backLabel = "← " + (expired
                ? I18n.tr("quizzes.detail.backArchived")
                : I18n.tr("quizzes.detail.back"));
        bar.add(Buttons.back(backLabel, () -> navigator.show(View.QUIZZES)));

        JPanel actions = new JPanel(new MigLayout("insets 0", "[]6"));
        actions.setOpaque(false);

        boolean canManage = QuizDao.canManage(ctx.user(), detail.row());
        if (ctx.isLoggedIn() && !expired) {
            if (canManage) {
                actions.add(Buttons.secondary(I18n.tr("quizzes.detail.edit"), () ->
                        QuizEditorDialog.openEdit(navigator.window(), ctx, detail, this::load)));
                actions.add(Buttons.secondary(I18n.tr("quizzes.detail.expire"),
                        () -> expireQuiz(detail.row())));
            }
            boolean uplinked = state != null && state.uplinked();
            JButton uplink = Buttons.secondary(uplinked
                            ? I18n.tr("quizzes.detail.uplinked")
                            : I18n.tr("quizzes.detail.uplink"),
                    () -> toggleUplink(detail.row(), state));
            if (uplinked && ThemeManager.usesCustomWindowDecorations()) {
                uplink.putClientProperty(FlatClientProperties.STYLE,
                        "borderColor: $Component.accentColor; foreground: $Component.accentColor");
            }
            actions.add(uplink);
        }
        if (canManage) {
            JButton delete = Buttons.secondary(I18n.tr("common.delete"),
                    () -> deleteQuiz(detail.row()));
            delete.setToolTipText(I18n.tr("quizDetail.deleteTooltip"));
            if (ThemeManager.usesCustomWindowDecorations()) {
                delete.putClientProperty(FlatClientProperties.STYLE,
                        "foreground: " + hex(Palette.danger()));
            }
            actions.add(delete);
        }
        bar.add(actions);
        return bar;
    }

    private JPanel heroCard(QuizDao.QuizRow quiz, QuizDao.QuizDetail detail, QuizJson json,
                            QuizDao.UserState state, boolean expired, int questionCount) {
        JPanel card = new JPanel(new MigLayout("fillx, insets 20 24 20 24, wrap 1, gapy 12", "[grow]"));
        if (ThemeManager.usesCustomWindowDecorations()) {
            card.putClientProperty(FlatClientProperties.STYLE,
                    "background: darken($Panel.background, 2%); "
                            + "border: 1,1,1,1, $Component.borderColor, 1, 10");
        } else {
            card.setBorder(BorderFactory.createLineBorder(Palette.border()));
        }

        card.add(badges(quiz, expired), "growx");

        JLabel title = Labels.of(quiz.title(),
                Typography.derive(Typography.title(), Font.BOLD,
                        Typography.title().getSize2D() + 2f),
                Palette.text());
        card.add(title, "growx");

        if (quiz.description() != null && !quiz.description().isBlank()) {
            MarkdownPane description = new MarkdownPane();
            description.setMarkdown(quiz.description());
            card.add(description, "growx");
        }

        card.add(Panels.separator(), "growx, gaptop 2");
        card.add(stats(json, questionCount), "growx");

        if (!detail.groups().isEmpty()) {
            card.add(Panels.separator(), "growx");
            card.add(groups(detail.groups()), "growx");
        }

        card.add(Panels.separator(), "growx");
        card.add(primaryActions(quiz, state, expired), "growx");
        return card;
    }

    private JPanel badges(QuizDao.QuizRow quiz, boolean expired) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[]6"));
        row.setOpaque(false);
        if (quiz.subjectName() != null) {
            row.add(Badges.chip(quiz.subjectName()));
        }
        if (quiz.feedbackMode() != null) {
            String mode = quiz.feedbackMode().toLowerCase(Locale.ROOT);
            String key = switch (mode) {
                case "immediate" -> "quizDetail.feedback.immediate";
                case "deferred" -> "quizDetail.feedback.deferred";
                default -> "quizDetail.feedback.none";
            };
            row.add(Badges.chip(I18n.tr("quizDetail.feedbackBadge", I18n.tr(key))));
        }
        if (quiz.sourceApp() != null) {
            row.add(Badges.pill(quiz.sourceApp(), Palette.accent()));
        }
        row.add(expired
                ? Badges.pill(I18n.tr("quizDetail.archivedExpired", Expiry.formatDate(quiz.expiresAt())),
                Palette.mutedText())
                : Badges.chip(quiz.expiresAt() == null ? I18n.tr("quizDetail.noExpiry")
                : I18n.tr("quizDetail.expires", Expiry.formatDate(quiz.expiresAt()))));
        row.add(Badges.chip(quiz.isPublic()
                ? I18n.tr("quizzes.access.public")
                : I18n.tr("quizzes.access.private")));
        if (quiz.accessCode() != null) {
            row.add(Badges.pill(I18n.tr("quizzes.access.code"), Palette.warning()));
            if (ctx.isLoggedIn() && ctx.user().isAdmin()) {
                JLabel code = Badges.pill(quiz.accessCode(), Palette.warning());
                code.setFont(Typography.mono(Typography.small().getSize2D()));
                row.add(code);
            }
        }
        return row;
    }

    private JPanel stats(QuizJson json, int questionCount) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[]20[]20[]20[]"));
        row.setOpaque(false);
        row.add(statItem(I18n.plural("questions.count", questionCount),
                I18n.tr("quizzes.col.questions")));
        int minutes = (int) Math.ceil(questionCount * 1.5);
        row.add(statItem(I18n.tr("quizDetail.estimated", minutes), I18n.tr("quizDetail.stat.estimated")));
        if (json.timeLimit() != null && json.timeLimit() > 0) {
            row.add(statItem(I18n.tr("quizDetail.timeLimit", json.timeLimit().intValue() / 60),
                    I18n.tr("quizDetail.stat.timeLimit")));
        }
        if (json.coverNotes() != null && !json.coverNotes().isEmpty()) {
            row.add(statItem(I18n.plural("quizDetail.coverNotes", json.coverNotes().size()),
                    I18n.tr("quizDetail.notesLabel")));
        }
        return row;
    }

    private static JPanel statItem(String value, String label) {
        JPanel item = new JPanel(new MigLayout("insets 0", "[]5[]"));
        item.setOpaque(false);
        item.add(Labels.bold(value));
        item.add(Labels.small(label));
        return item;
    }

    private JPanel groups(List<QuizDao.GroupRef> groups) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[]6"));
        row.setOpaque(false);
        row.add(Labels.small(I18n.tr("quizDetail.groups")));
        for (QuizDao.GroupRef group : groups) {
            row.add(Badges.chip(group.parentName() != null
                    ? group.parentName() + " / " + group.name() : group.name()));
        }
        return row;
    }

    private JPanel primaryActions(QuizDao.QuizRow quiz, QuizDao.UserState state, boolean expired) {
        JPanel row = new JPanel(new MigLayout("insets 0", "[]8[]12[grow]"));
        row.setOpaque(false);

        if (expired) {
            if (ctx.isLoggedIn()) {
                row.add(Buttons.secondary(I18n.tr("quizzes.detail.pastAttempts"),
                        () -> navigator.show(View.ATTEMPTS)));
                if (QuizDao.canManage(ctx.user(), quiz)) {
                    JButton restore = Buttons.primary(I18n.tr("quizzes.action.restore"),
                            () -> restoreDialog(quiz.id()));
                    stylePrimaryButton(restore);
                    row.add(restore);
                }
            }
            row.add(Labels.small(I18n.tr("quizzes.detail.archivedNote")));
            return row;
        }

        String inProgress = state == null ? null : state.inProgressAttemptId();
        String label = inProgress != null ? I18n.tr("quizzes.detail.resume")
                : state != null && state.submittedCount() > 0 ? I18n.tr("quizzes.detail.retake")
                : I18n.tr("quizzes.detail.start");

        JButton startButton = Buttons.primary(label,
                () -> AttemptFlow.open(navigator, ctx, quiz.id(), inProgress));
        stylePrimaryButton(startButton);
        SwingUtilities.invokeLater(() -> Buttons.makeDefault(getRootPane(), startButton));
        row.add(startButton);

        if (inProgress != null) {
            row.add(Buttons.secondary(I18n.tr("quizzes.detail.newAttempt"),
                    () -> AttemptFlow.open(navigator, ctx, quiz.id(), null)));
        }
        if (!ctx.isLoggedIn()) {
            row.add(Labels.small(I18n.tr("quizzes.detail.guestNote")));
        }
        return row;
    }

    private static void stylePrimaryButton(JButton button) {
        if (ThemeManager.usesCustomWindowDecorations()) {
            button.putClientProperty(FlatClientProperties.STYLE,
                    "background: $Button.default.background; "
                            + "foreground: $Button.default.foreground; "
                            + "borderColor: $Button.default.borderColor; "
                            + "hoverBackground: $Button.default.hoverBackground; "
                            + "pressedBackground: $Button.default.pressedBackground; "
                            + "font: bold");
        }
    }

    private JPanel questionPreview(List<Question> questions) {
        JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        list.setBorder(BorderFactory.createLineBorder(Palette.border()));
        for (int i = 0; i < questions.size(); i++) {
            Question question = questions.get(i);
            JPanel row = new JPanel(new MigLayout("fillx, insets 10 14", "[28!][grow][]"));
            if (i > 0) {
                row.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Palette.border()));
            }
            row.add(Labels.small(String.valueOf(i + 1)));
            row.add(new JLabel(previewText(question.text())), "growx");
            row.add(Badges.chip(question.displayType()));
            list.add(row, "growx");
        }
        return list;
    }

    private static String hex(java.awt.Color color) {
        return String.format("#%06x", color.getRGB() & 0xFFFFFF);
    }

    private static String previewText(String text) {
        String plain = MarkdownPane.plainText(text);
        return plain.length() > 110 ? plain.substring(0, 110) + "…" : plain;
    }

    private void toggleUplink(QuizDao.QuizRow quiz, QuizDao.UserState state) {
        boolean uplinked = state != null && state.uplinked();
        Tasks.run(uplinked ? I18n.tr("uplink.removeTitle") : I18n.tr("uplink.uplinkTitle"), () -> {
            UplinkService service = new UplinkService();
            if (uplinked) {
                service.removeUplink(ctx.user().id(), quiz.id());
            } else {
                service.uplink(ctx.user().id(), quiz.id());
            }
            return true;
        }, done -> load(quiz.id()),
                error -> Dialogs.error(navigator.window(),
                        uplinked ? I18n.tr("uplink.removeTitle") : I18n.tr("uplink.uplinkTitle"), error));
    }

    private void restoreDialog(String quizId) {
        LocalDate minimum = Expiry.minRestoreDate(Instant.now());
        String suggestion = Expiry.defaultRestoreDate(Instant.now()).toString();
        String value = Dialogs.ask(navigator.window(), I18n.tr("quizzes.restore.title"),
                I18n.tr("quizzes.restore.prompt"), suggestion);
        if (value == null || value.isBlank()) {
            return;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(value.trim());
        } catch (Exception error) {
            Dialogs.error(navigator.window(), I18n.tr("quizzes.restore.title"),
                    I18n.tr("quizzes.restore.invalidDate"));
            return;
        }
        if (date.isBefore(minimum)) {
            Dialogs.error(navigator.window(), I18n.tr("quizzes.restore.title"),
                    I18n.tr("quizzes.restore.tooSoon"));
            return;
        }
        Instant expiresAt = Expiry.restoreEndOfDay(date);
        Tasks.run(I18n.tr("quizzes.restore.title"), () -> {
            new QuizMutations().restore(quizId, expiresAt);
            return true;
        }, done -> {
            Dialogs.info(navigator.window(), I18n.tr("quizzes.restore.title"),
                    I18n.tr("quizzes.restore.done", date));
            load(quizId);
        }, error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.restore.title"), error));
    }

    private void expireQuiz(QuizDao.QuizRow quiz) {
        boolean confirmed = Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("quizzes.expire.title"),
                I18n.tr("quizzes.expire.confirmOne", quiz.title()),
                I18n.tr("quizzes.action.expire"));
        if (!confirmed) {
            return;
        }
        Tasks.run("Expire quiz", () -> {
            new QuizMutations().expire(quiz.id());
            return true;
        }, done -> {
            navigator.status(I18n.tr("quizzes.expire.done", 1));
            load(quiz.id());
        }, error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.expire.title"), error));
    }

    private void deleteQuiz(QuizDao.QuizRow quiz) {
        boolean confirmed = Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("quizzes.delete.title"),
                I18n.tr("quizzes.delete.confirmOne", quiz.title()),
                I18n.tr("common.delete"));
        if (!confirmed) {
            return;
        }
        Tasks.run("Delete quiz", () -> {
            new QuizMutations().delete(quiz.id());
            return true;
        }, done -> navigator.show(View.QUIZZES),
                error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.delete.title"), error));
    }

    private record Detail(QuizDao.QuizDetail detail, QuizDao.UserState state) {
    }
}
