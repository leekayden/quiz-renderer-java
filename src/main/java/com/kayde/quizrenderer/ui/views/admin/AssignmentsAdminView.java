package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.api.AdminDaos;
import com.kayde.quizrenderer.core.api.LookupDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableRenderers;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Component;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Admin: assign quizzes or groups to users, and review existing assignments. */
public final class AssignmentsAdminView extends JPanel implements Refreshable {

    private static final String TYPE_QUIZ = "Quiz";
    private static final String TYPE_GROUP = "Group";

    private final Navigator navigator;
    private final AdminDaos admin = new AdminDaos();
    private final TableView<AdminDaos.AdminAssignmentRow> table;
    private final JComboBox<AdminDaos.UserRow> userCombo = new JComboBox<>();
    private final JComboBox<TargetOption> targetCombo = new JComboBox<>();
    private final JComboBox<String> typeCombo = new JComboBox<>(new String[]{TYPE_QUIZ, TYPE_GROUP});
    private final JCheckBox optional = new JCheckBox(I18n.tr("admin.assignments.requirement.optional"));
    private final JTextField due = new JTextField(10);
    private final JButton delete = new JButton(I18n.tr("admin.assignments.deleteSelected"));
    private final JLabel summary = Labels.description(" ");

    private boolean targetIsQuiz = true;

    private record TargetOption(String label, String id) {
        @Override
        public String toString() {
            return label;
        }
    }

    public AssignmentsAdminView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        DateTimeFormatter date = DateTimeFormatter.ofPattern(
                I18n.tr("admin.assignments.datePattern"), I18n.locale());
        table = TableView.of(I18n.tr("admin.assignments.title"),
                Columns.text(I18n.tr("admin.assignments.col.user"), 160,
                        AdminDaos.AdminAssignmentRow::userName),
                Columns.text(I18n.tr("admin.assignments.col.target"), 300, row -> row.quizTitle() != null
                        ? I18n.tr("admin.assignments.target.quiz", row.quizTitle())
                        : I18n.tr("admin.assignments.target.group",
                                row.groupName() == null ? "?" : row.groupName())),
                Columns.text(I18n.tr("admin.assignments.col.requirement"), 110, row -> row.isOptional()
                        ? I18n.tr("admin.assignments.requirement.optional")
                        : I18n.tr("admin.assignments.requirement.required")),
                Columns.of(I18n.tr("admin.assignments.col.due"), 120, Instant.class,
                        AdminDaos.AdminAssignmentRow::dueAt,
                        TableRenderers.date(date)),
                Columns.of(I18n.tr("admin.assignments.col.created"), 120, Instant.class,
                        AdminDaos.AdminAssignmentRow::createdAt, TableRenderers.date(date)));
        table.setEmptyText(I18n.tr("admin.assignments.empty"));
        table.onSelection(row -> delete.setEnabled(row != null));

        delete.setEnabled(false);
        delete.addActionListener(e -> deleteSelected());

        add(Panels.header(I18n.tr("admin.assignments.title"),
                I18n.tr("admin.assignments.description"), null),
                "growx");
        add(form(), "growx, gaptop " + UiMetrics.SECTION_GAP);
        add(table, "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);
        add(Panels.row(delete, summary), "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    private JPanel form() {
        JPanel card = new JPanel(new MigLayout("fillx, insets 12, wrap 3", "[][220!][][grow][][]"));
        card.setBorder(javax.swing.BorderFactory.createTitledBorder(I18n.tr("admin.assignments.form.title")));

        userCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof AdminDaos.UserRow user) {
                    setText(I18n.tr("admin.assignments.user.entry", user.name(), user.email()));
                }
                return this;
            }
        });
        typeCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (TYPE_QUIZ.equals(value)) {
                    setText(I18n.tr("admin.assignments.type.quiz"));
                } else if (TYPE_GROUP.equals(value)) {
                    setText(I18n.tr("admin.assignments.type.group"));
                }
                return this;
            }
        });
        typeCombo.addActionListener(e -> {
            targetIsQuiz = TYPE_QUIZ.equals(typeCombo.getSelectedItem());
            loadTargets(targetIsQuiz);
        });
        due.setToolTipText(I18n.tr("admin.assignments.due.tooltip"));
        due.putClientProperty("JTextField.placeholder", "YYYY-MM-DD");

        JButton assign = Buttons.primary(I18n.tr("admin.assignments.assign"), this::assign);

        card.add(new JLabel(I18n.tr("admin.assignments.col.user")));
        card.add(userCombo, "width 240!");
        card.add(new JLabel(I18n.tr("admin.assignments.col.type")));
        card.add(typeCombo);
        card.add(optional);
        card.add(new JPanel(), "wrap");

        card.add(new JLabel(I18n.tr("admin.assignments.col.target")));
        card.add(targetCombo, "span 3, growx");
        card.add(new JLabel(I18n.tr("admin.assignments.col.due")));
        card.add(due, "width 120!, wrap");
        card.add(assign, "skip 5, alignx right");
        return card;
    }

    @Override
    public void refresh() {
        summary.setText(I18n.tr("common.loading"));
        Tasks.run("Users and assignments", () -> new Data(admin.users(), admin.allAssignments()),
                data -> {
                    userCombo.removeAllItems();
                    for (AdminDaos.UserRow user : data.users()) {
                        userCombo.addItem(user);
                    }
                    table.setRows(data.assignments());
                    summary.setText(I18n.plural("admin.assignments.count", data.assignments().size()));
                    loadTargets(targetIsQuiz);
                },
                error -> {
                    summary.setText(I18n.tr("admin.assignments.loadFailed"));
                    Dialogs.error(navigator.window(), I18n.tr("admin.assignments.title"), error);
                });
    }

    private void loadTargets(boolean quizzes) {
        targetCombo.removeAllItems();
        Tasks.run("Targets", () -> quizzes
                        ? new TargetList(new QuizDao().page(new QuizDao.Filters(
                        null, null, null, QuizDao.Status.ACTIVE, 1, 300, false)), null)
                        : new TargetList(null, new LookupDao().groupTree()),
                targets -> {
                    if (quizzes) {
                        for (QuizDao.QuizRow quiz : targets.quizzes().rows()) {
                            targetCombo.addItem(new TargetOption(quiz.title(), quiz.id()));
                        }
                    } else {
                        for (LookupDao.GroupTreeNode node : targets.groups()) {
                            targetCombo.addItem(new TargetOption(
                                    "    ".repeat(node.depth()) + node.group().name(),
                                    node.group().id()));
                        }
                    }
                },
                error -> Dialogs.error(navigator.window(), I18n.tr("admin.assignments.col.target"), error));
    }

    private void assign() {
        AdminDaos.UserRow user = (AdminDaos.UserRow) userCombo.getSelectedItem();
        TargetOption target = (TargetOption) targetCombo.getSelectedItem();
        if (user == null || target == null) {
            Dialogs.error(navigator.window(), I18n.tr("admin.assignments.assign"),
                    I18n.tr("admin.assignments.chooseTarget"));
            return;
        }
        Instant dueAt = null;
        String dueText = due.getText().trim();
        if (!dueText.isEmpty()) {
            try {
                dueAt = LocalDate.parse(dueText).atStartOfDay(ZoneId.systemDefault()).toInstant();
            } catch (Exception error) {
                Dialogs.error(navigator.window(), I18n.tr("admin.assignments.assign"),
                        I18n.tr("admin.assignments.invalidDate"));
                return;
            }
        }
        final Instant dueInstant = dueAt;
        boolean quiz = targetIsQuiz;
        boolean isOptional = optional.isSelected();
        String targetId = target.id();
        Tasks.run("Create assignment", () -> {
            admin.createAssignment(user.id(), quiz ? targetId : null,
                    quiz ? null : targetId, isOptional, dueInstant);
            return true;
        }, done -> {
            due.setText("");
            optional.setSelected(false);
            refresh();
        }, error -> Dialogs.error(navigator.window(), I18n.tr("admin.assignments.assign"), error));
    }

    private void deleteSelected() {
        AdminDaos.AdminAssignmentRow assignment = table.selected();
        if (assignment == null) {
            return;
        }
        boolean confirmed = Dialogs.confirmDestructive(navigator.window(),
                I18n.tr("admin.assignments.delete.title"),
                I18n.tr("admin.assignments.delete.confirm", assignment.userName()),
                I18n.tr("common.delete"));
        if (!confirmed) {
            return;
        }
        Tasks.run("Delete assignment", () -> {
            admin.deleteAssignment(assignment.id());
            return true;
        }, done -> refresh(),
                error -> Dialogs.error(navigator.window(), I18n.tr("admin.assignments.delete.title"), error));
    }

    private record Data(java.util.List<AdminDaos.UserRow> users,
                        java.util.List<AdminDaos.AdminAssignmentRow> assignments) {
    }

    private record TargetList(QuizDao.Page quizzes, java.util.List<LookupDao.GroupTreeNode> groups) {
    }
}
