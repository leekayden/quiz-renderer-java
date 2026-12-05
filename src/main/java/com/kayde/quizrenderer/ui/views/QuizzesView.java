package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.api.LookupDao;
import com.kayde.quizrenderer.core.api.Parallel;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.api.QuizMutations;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Pager;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableRenderers;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Quiz library: status tabs with counts, search, subject filter, paging,
 * multi-selection, CRUD actions, and expiry/restore.
 */
public final class QuizzesView extends JPanel implements Refreshable {

    private static final int PAGE_SIZE = 20;

    private final Navigator navigator;
    private final AppContext ctx;
    private final QuizDao quizzes = new QuizDao();
    private final LookupDao lookups = new LookupDao();

    private final JLabel subtitle = Labels.description(" ");
    private final JComboBox<StatusOption> statusCombo = new JComboBox<>();
    private final JComboBox<SubjectOption> subjectCombo = new JComboBox<>();
    private final JTextField searchField = new JTextField(20);
    private final TableView<QuizDao.QuizRow> table;
    private final Pager pager = new Pager(this::goToPage);
    private final JButton openButton;
    private final JButton editButton;
    private final JButton expireButton;
    private final JButton restoreButton;
    private final JButton deleteButton;
    private final JButton newQuizButton;

    private QuizDao.Status status = QuizDao.Status.ACTIVE;
    private int page = 1;
    private long total;
    private String pendingSubjectId;
    private String pendingGroupId;
    private boolean updatingStatusOptions;

    /** Counts stay unknown until the first fetch returns; {@code null} hides them. */
    record StatusOption(QuizDao.Status status, Long count) {
        @Override
        public String toString() {
            String key = "quizzes.status." + status.name().toLowerCase(Locale.ROOT);
            String name = I18n.tr(key);
            return count == null ? name : name + " (" + count + ")";
        }
    }

    private record SubjectOption(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public QuizzesView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;
        this.ctx = ctx;

        table = TableView.of(I18n.tr("quizzes.title"),
                        Columns.text(I18n.tr("quizzes.col.quiz"), 340, QuizDao.QuizRow::title),
                        Columns.text(I18n.tr("quizzes.col.subject"), 140, row -> row.subjectName() == null
                                ? null : row.subjectName()),
                        Columns.number(I18n.tr("quizzes.col.questions"), 90, QuizDao.QuizRow::questionCount),
                        Columns.text(I18n.tr("quizzes.col.feedback"), 100, row -> row.feedbackMode() == null
                                ? null : row.feedbackMode().toLowerCase(Locale.ROOT)),
                        Columns.of(I18n.tr("quizzes.col.expiry"), 140, String.class, row -> row.expiresAt() == null
                                ? null : row.expiresAt(), TableRenderers.date(
                                java.time.format.DateTimeFormatter.ofPattern(I18n.tr("quizzes.date")))),
                        Columns.text(I18n.tr("quizzes.col.access"), 110, row -> row.locked()
                                ? I18n.tr("quizzes.access.code")
                                : row.isPublic() ? I18n.tr("quizzes.access.public")
                                : I18n.tr("quizzes.access.private")))
                .multiSelect();
        table.onActivate(row -> navigator.openQuizDetail(row.id()));
        table.setEmptyText(I18n.tr("quizzes.empty.loading"));
        table.table().getAccessibleContext().setAccessibleDescription(
                I18n.tr("quizzes.tableHint"));

        openButton = table.openButton(I18n.tr("quizzes.action.open"));
        editButton = Buttons.secondary(I18n.tr("quizzes.action.edit"), this::editSelected);
        expireButton = Buttons.secondary(I18n.tr("quizzes.action.expire"), this::expireSelected);
        restoreButton = Buttons.secondary(I18n.tr("quizzes.action.restore"), this::restoreSelected);
        deleteButton = Buttons.secondary(I18n.tr("quizzes.action.delete"), this::deleteSelected);
        newQuizButton = Buttons.secondary(I18n.tr("quizzes.action.new"), this::newQuiz);

        editButton.setEnabled(false);
        expireButton.setEnabled(false);
        restoreButton.setEnabled(false);
        deleteButton.setEnabled(false);
        newQuizButton.setEnabled(ctx.isLoggedIn());
        newQuizButton.setToolTipText(ctx.isLoggedIn()
                ? I18n.tr("quizzes.newTooltip") : I18n.tr("quizzes.newSignInTooltip"));

        table.onMultiSelection(this::updateActionStates);

        buildUi();
    }

    private void buildUi() {
        JPanel header = Panels.header(I18n.tr("quizzes.title"),
                I18n.tr("quizzes.description"),
                Panels.actions(openButton, editButton, expireButton, restoreButton, deleteButton,
                        newQuizButton));
        add(header, "growx");
        add(buildFilterBar(), "growx, gaptop " + UiMetrics.SECTION_GAP);
        add(table, "grow, pushy");
        add(pager, "growx, gaptop " + UiMetrics.CONTROL_GAP);
        add(subtitle, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    private JPanel buildFilterBar() {
        JPanel bar = new JPanel(new MigLayout("insets 0 0 8 0, fillx", "[]6[]12[]6[grow]6[]6[]"));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Palette.border()));

        for (QuizDao.Status option : QuizDao.Status.values()) {
            statusCombo.addItem(new StatusOption(option, null));
        }
        statusCombo.setSelectedIndex(0);
        Buttons.describe(statusCombo, I18n.tr("quizzes.filter.statusName"), I18n.tr("quizzes.filter.statusDescription"));
        statusCombo.addActionListener(e -> {
            StatusOption selected = (StatusOption) statusCombo.getSelectedItem();
            if (selected == null || updatingStatusOptions || selected.status() == status) {
                return;
            }
            status = selected.status();
            page = 1;
            reload();
        });

        searchField.putClientProperty("JTextField.placeholder",
                I18n.tr("quizzes.filter.searchPlaceholder"));
        searchField.setToolTipText(I18n.tr("quizzes.filter.searchTooltip"));
        Buttons.describe(searchField, I18n.tr("quizzes.filter.searchName"), I18n.tr("quizzes.filter.searchDescription"));
        searchField.addActionListener(e -> {
            page = 1;
            reload();
        });
        searchField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                "clearSearch");
        searchField.getActionMap().put("clearSearch", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (searchField.getText().isEmpty()) {
                    table.clearSelection();
                    return;
                }
                searchField.setText("");
                page = 1;
                reload();
            }
        });

        subjectCombo.addItem(new SubjectOption("", I18n.tr("quizzes.filter.allSubjects")));
        Buttons.describe(subjectCombo, I18n.tr("quizzes.filter.subjectName"), I18n.tr("quizzes.filter.subjectDescription"));
        subjectCombo.addActionListener(e -> {
            page = 1;
            reload();
        });

        JButton clear = Buttons.secondary(I18n.tr("quizzes.filter.clear"), this::clearFilters);
        clear.setToolTipText(I18n.tr("quizzes.filter.clearTooltip"));

        bar.add(Labels.small(I18n.tr("quizzes.filter.status")));
        bar.add(statusCombo);
        bar.add(Labels.small(I18n.tr("quizzes.filter.search")));
        bar.add(searchField, "growx, width 240:320");
        bar.add(subjectCombo, "width 180!");
        bar.add(clear);
        return bar;
    }

    @Override
    public void refresh() {
        // Subjects, the page and the tab counts are three requests; asked
        // together they cost one round trip instead of three.
        subtitle.setText(I18n.tr("quizzes.empty.loading"));
        table.setLoading(I18n.tr("quizzes.empty.loading"));
        Tasks.run("Quizzes", () -> {
            var subjects = Parallel.async(lookups::subjects);
            var page = loadPage();
            return new Library(Parallel.await(subjects), page);
        }, library -> {
            renderSubjects(library.subjects());
            render(library.page().page(), library.page().counts());
        }, error -> {
            table.setMessage(I18n.tr("quizzes.loadError", Dialogs.describe(error)));
            subtitle.setText(" ");
        });
    }

    private record Library(List<LookupDao.SubjectRow> subjects, Result page) {}

    /** The page and its tab counts, fetched side by side. */
    private Result loadPage() throws Exception {
        SubjectOption subject = (SubjectOption) subjectCombo.getSelectedItem();
        String selectedSubject = subject == null || subject.id().isBlank() ? null : subject.id();
        String subjectFilter = selectedSubject != null ? selectedSubject : pendingSubjectId;
        String search = searchField.getText().trim();
        QuizDao.Filters filters = new QuizDao.Filters(subjectFilter, pendingGroupId,
                search.isEmpty() ? null : search, status, page, PAGE_SIZE, !ctx.isLoggedIn());
        boolean guestsOnly = !ctx.isLoggedIn();
        var page = Parallel.async(() -> quizzes.page(filters));
        var counts = Parallel.async(() -> quizzes.counts(subjectFilter, pendingGroupId,
                search.isEmpty() ? null : search, guestsOnly));
        return new Result(Parallel.await(page), Parallel.await(counts));
    }

    /** Entry point for "browse this subject / group" navigation. */
    public void applyFilter(String subjectId, String groupId) {
        pendingSubjectId = subjectId == null || subjectId.isBlank() ? null : subjectId;
        pendingGroupId = groupId == null || groupId.isBlank() ? null : groupId;
        page = 1;
        selectPendingSubject();
        reload();
    }

    private void goToPage(int target) {
        page = target;
        reload();
    }

    private void renderSubjects(List<LookupDao.SubjectRow> subjects) {
        Object selected = subjectCombo.getSelectedItem();
        String previous = selected instanceof SubjectOption option ? option.id() : "";
        subjectCombo.removeAllItems();
        subjectCombo.addItem(new SubjectOption("", I18n.tr("quizzes.filter.allSubjects")));
        for (LookupDao.SubjectRow subject : subjects) {
            subjectCombo.addItem(new SubjectOption(subject.id(),
                    I18n.tr("quizzes.filter.subjectOption", subject.name(), subject.quizCount())));
        }
        if (pendingSubjectId != null) {
            selectPendingSubject();
        } else {
            selectSubject(previous);
        }
    }

    private void selectPendingSubject() {
        if (pendingSubjectId == null) {
            return;
        }
        for (int i = 0; i < subjectCombo.getItemCount(); i++) {
            if (pendingSubjectId.equals(subjectCombo.getItemAt(i).id())) {
                subjectCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void selectSubject(String subjectId) {
        for (int i = 0; i < subjectCombo.getItemCount(); i++) {
            if (subjectCombo.getItemAt(i).id().equals(subjectId == null ? "" : subjectId)) {
                subjectCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void clearFilters() {
        pendingSubjectId = null;
        pendingGroupId = null;
        searchField.setText("");
        if (subjectCombo.getItemCount() > 0) {
            subjectCombo.setSelectedIndex(0);
        }
        page = 1;
        reload();
    }

    private void reload() {
        subtitle.setText(I18n.tr("quizzes.empty.loading"));
        table.setLoading(I18n.tr("quizzes.empty.loading"));
        Tasks.run("Quizzes", this::loadPage,
                result -> render(result.page(), result.counts()),
                error -> {
                    table.setMessage(I18n.tr("quizzes.loadError", Dialogs.describe(error)));
                    subtitle.setText(" ");
                    pager.setVisible(false);
                });
    }

    private void render(QuizDao.Page result, QuizDao.Counts counts) {
        updateStatusOptions(counts);
        total = result.total();
        subtitle.setText(I18n.tr("quizzes.summary",
                I18n.plural("quizzes.count", total),
                counts.active(), counts.archived()));
        table.setRows(result.rows());
        if (result.rows().isEmpty()) {
            table.setEmptyText(switch (status) {
                case ARCHIVED -> I18n.tr("quizzes.empty.archived");
                case EXTERNAL -> I18n.tr("quizzes.empty.external");
                default -> I18n.tr("quizzes.empty.default");
            });
            table.setEmptyAction(ctx.isLoggedIn() ? I18n.tr("quizzes.action.new") : null,
                    ctx.isLoggedIn() ? this::newQuiz : null);
        }
        pager.update(page, PAGE_SIZE, total);
        updateActionStates(table.selectedRows());
    }

    private void updateStatusOptions(QuizDao.Counts counts) {
        updatingStatusOptions = true;
        try {
            statusCombo.removeAllItems();
            statusCombo.addItem(new StatusOption(QuizDao.Status.ACTIVE, counts.active()));
            statusCombo.addItem(new StatusOption(QuizDao.Status.ARCHIVED, counts.archived()));
            statusCombo.addItem(new StatusOption(QuizDao.Status.EXTERNAL, counts.external()));
            for (int i = 0; i < statusCombo.getItemCount(); i++) {
                if (statusCombo.getItemAt(i).status() == status) {
                    statusCombo.setSelectedIndex(i);
                    break;
                }
            }
        } finally {
            updatingStatusOptions = false;
        }
    }

    private void updateActionStates(List<QuizDao.QuizRow> selected) {
        boolean anySelected = selected != null && !selected.isEmpty();
        boolean allManageable = anySelected && selected.stream()
                .allMatch(row -> QuizDao.canManage(ctx.user(), row));
        boolean allActive = anySelected && selected.stream()
                .allMatch(row -> !Expiry.isExpired(row.expiresAt()));
        boolean allExpired = anySelected && selected.stream()
                .allMatch(row -> Expiry.isExpired(row.expiresAt()));

        editButton.setEnabled(selected != null && selected.size() == 1
                && allManageable && allActive);
        expireButton.setEnabled(allManageable && allActive);
        restoreButton.setEnabled(allManageable && allExpired);
        deleteButton.setEnabled(allManageable);
    }

    private void newQuiz() {
        QuizEditorDialog.openNew(navigator.window(), ctx, navigator::openQuizDetail);
    }

    private void editSelected() {
        List<QuizDao.QuizRow> selected = table.selectedRows();
        if (selected.size() != 1) {
            return;
        }
        QuizDao.QuizRow row = selected.get(0);
        if (!QuizDao.canManage(ctx.user(), row) || Expiry.isExpired(row.expiresAt())) {
            return;
        }
        editButton.setEnabled(false);
        Tasks.run("Load quiz", () -> quizzes.findDetail(row.id()), detail -> {
            updateActionStates(table.selectedRows());
            if (detail == null) {
                Dialogs.error(navigator.window(), I18n.tr("quizzes.action.edit"),
                        I18n.tr("quizzes.notFound"));
                return;
            }
            QuizEditorDialog.openEdit(navigator.window(), ctx, detail, id -> refresh());
        }, error -> {
            updateActionStates(table.selectedRows());
            Dialogs.error(navigator.window(), I18n.tr("quizzes.action.edit"), error);
        });
    }

    private void expireSelected() {
        List<QuizDao.QuizRow> selected = table.selectedRows();
        if (selected.isEmpty()) {
            return;
        }
        if (!selected.stream().allMatch(row -> QuizDao.canManage(ctx.user(), row)
                && !Expiry.isExpired(row.expiresAt()))) {
            return;
        }
        String prompt = selected.size() == 1
                ? I18n.tr("quizzes.expire.confirmOne", selected.get(0).title())
                : I18n.tr("quizzes.expire.confirmMany", selected.size());
        if (!Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("quizzes.expire.title"), prompt, I18n.tr("quizzes.action.expire"))) {
            return;
        }
        List<String> ids = selected.stream().map(QuizDao.QuizRow::id).toList();
        Tasks.run("Expire quizzes", () -> {
            new QuizMutations().expireAll(ids);
            return ids.size();
        }, count -> {
            navigator.status(I18n.tr("quizzes.expire.done", count));
            refresh();
        }, error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.expire.title"), error));
    }

    private void restoreSelected() {
        List<QuizDao.QuizRow> selected = table.selectedRows();
        if (selected.isEmpty()) {
            return;
        }
        if (!selected.stream().allMatch(row -> QuizDao.canManage(ctx.user(), row)
                && Expiry.isExpired(row.expiresAt()))) {
            return;
        }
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
        List<String> ids = selected.stream().map(QuizDao.QuizRow::id).toList();
        Tasks.run("Restore quizzes", () -> {
            new QuizMutations().restoreAll(ids, expiresAt);
            return ids.size();
        }, count -> {
            navigator.status(count == 1
                    ? I18n.tr("quizzes.restore.done", date)
                    : I18n.tr("quizzes.restore.doneMany", count, date));
            refresh();
        }, error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.restore.title"), error));
    }

    private void deleteSelected() {
        List<QuizDao.QuizRow> selected = table.selectedRows();
        if (selected.isEmpty()) {
            return;
        }
        if (!selected.stream().allMatch(row -> QuizDao.canManage(ctx.user(), row))) {
            return;
        }
        String prompt = selected.size() == 1
                ? I18n.tr("quizzes.delete.confirmOne", selected.get(0).title())
                : I18n.tr("quizzes.delete.confirmMany", selected.size());
        if (!Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("quizzes.delete.title"), prompt, I18n.tr("common.delete"))) {
            return;
        }
        List<String> ids = selected.stream().map(QuizDao.QuizRow::id).toList();
        Tasks.run("Delete quizzes", () -> {
            new QuizMutations().deleteAll(ids);
            return ids.size();
        }, count -> {
            navigator.status(I18n.tr("quizzes.delete.done", count));
            refresh();
        }, error -> Dialogs.error(navigator.window(), I18n.tr("quizzes.delete.title"), error));
    }

    /** Package-private for tests: checks whether every selected quiz can be expired. */
    static boolean canExpireSelection(com.kayde.quizrenderer.core.auth.SessionUser user,
                                      List<QuizDao.QuizRow> selected) {
        return selected != null && !selected.isEmpty() && selected.stream()
                .allMatch(row -> QuizDao.canManage(user, row) && !Expiry.isExpired(row.expiresAt()));
    }

    /** Package-private for tests: checks whether every selected quiz can be deleted. */
    static boolean canDeleteSelection(com.kayde.quizrenderer.core.auth.SessionUser user,
                                      List<QuizDao.QuizRow> selected) {
        return selected != null && !selected.isEmpty() && selected.stream()
                .allMatch(row -> QuizDao.canManage(user, row));
    }

    private record Result(QuizDao.Page page, QuizDao.Counts counts) {
    }
}
