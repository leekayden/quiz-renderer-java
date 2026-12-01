package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Admin: assignment management (web /admin/assignments parity) — create
 * (user + quiz XOR group, optional flag, due date), delete, table view.
 */
public class AssignmentsAdminView extends JPanel implements MainFrame.Refreshable {

    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("MMM d, yyyy");

    private final AdminDaos admin = new AdminDaos();
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"User", "Target", "Optional", "Due", "Created"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final JComboBox<AdminDaos.UserRow> userCombo = new JComboBox<>();
    private final JComboBox<TargetOption> targetCombo = new JComboBox<>();
    private final JCheckBox optionalBox = new JCheckBox("Optional");
    private final JTextField dueField = new JTextField(10);
    private List<AdminDaos.AdminAssignmentRow> assignmentRows = List.of();
    private boolean targetTypeIsQuiz = true;

    private record TargetOption(String label, String id) {
        @Override
        public String toString() {
            return label;
        }
    }

    public AssignmentsAdminView(MainFrame frame, com.kayde.quizrenderer.ui.AppContext ctx) {
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        add(Tasks.heading("Assignments", 20f), "growx");
        add(Tasks.muted("Assign quizzes or groups to users and manage existing assignments."),
                "growx, wrap 12");

        // ── create form ───────────────────────────────────────────────
        JPanel form = new JPanel(new MigLayout("fillx, insets 12", "[][][][grow][][]"));
        form.setBorder(BorderFactory.createTitledBorder("New Assignment"));
        userCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof AdminDaos.UserRow u) setText(u.name() + " (" + u.email() + ")");
                return this;
            }
        });
        JComboBox<String> typeCombo = new JComboBox<>(new String[]{"Quiz", "Group"});
        typeCombo.addActionListener(e -> {
            targetTypeIsQuiz = "Quiz".equals(typeCombo.getSelectedItem());
            loadTargets((String) typeCombo.getSelectedItem());
        });
        dueField.setToolTipText("YYYY-MM-DD (optional)");
        JButton create = new JButton("Assign");
        create.addActionListener(e -> create());
        form.add(new JLabel("User:"));
        form.add(userCombo, "width 220!");
        form.add(new JLabel("Type:"));
        form.add(typeCombo);
        form.add(targetCombo, "growx");
        form.add(optionalBox);
        form.add(new JLabel("Due:"));
        form.add(dueField, "wrap");
        form.add(new JLabel(" "), "span 6, growx");
        form.add(create, "span, alignx right");
        add(form, "growx, wrap 8");

        // ── table ─────────────────────────────────────────────────────
        JScrollPane scroll = new JScrollPane(table);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(28, table.getRowHeight()));
        table.getAccessibleContext().setAccessibleName("Assignments");
        table.getAccessibleContext().setAccessibleDescription(
                "Select an assignment and activate Delete selected to remove it.");
        table.getColumnModel().getColumn(0).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setPreferredWidth(340);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(4).setPreferredWidth(140);
        scroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        add(scroll, "grow, pushy");

        JButton delete = new JButton("Delete selected");
        delete.setEnabled(false);
        table.getSelectionModel().addListSelectionListener(e ->
                delete.setEnabled(!e.getValueIsAdjusting() && table.getSelectedRow() >= 0));
        delete.addActionListener(e -> deleteSelected());
        add(delete, "alignx left");
    }

    @Override
    public void refresh() {
        Tasks.run("Users", admin::users, users -> {
            userCombo.removeAllItems();
            for (AdminDaos.UserRow u : users) userCombo.addItem(u);
            loadTargets("Quiz");
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage()));
        reloadTable();
    }

    private void loadTargets(String type) {
        targetCombo.removeAllItems();
        Tasks.run("Targets", () -> "Group".equals(type)
                ? new LookupDao().groupTree()
                : (Object) new QuizDao().page(new QuizDao.Filters(
                        null, null, null, QuizDao.Status.ACTIVE, 1, 300, false)),
                data -> {
                    if (data instanceof List<?> groups) {
                        for (Object o : groups) {
                            LookupDao.GroupTreeNode n = (LookupDao.GroupTreeNode) o;
                            targetCombo.addItem(new TargetOption(
                                    "    ".repeat(n.depth()) + n.group().name(), n.group().id()));
                        }
                    } else {
                        QuizDao.Page page = (QuizDao.Page) data;
                        for (QuizDao.QuizRow q : page.rows()) {
                            targetCombo.addItem(new TargetOption(q.title(), q.id()));
                        }
                    }
                }, err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }

    private void create() {
        int selectedUser = userCombo.getSelectedIndex();
        AdminDaos.UserRow user = selectedUser < 0 ? null : userCombo.getItemAt(selectedUser);
        TargetOption target = (TargetOption) targetCombo.getSelectedItem();
        if (user == null || target == null) {
            JOptionPane.showMessageDialog(this, "Pick a user and a target.", "Assign", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String id = target.id();
        boolean isQuiz = targetTypeIsQuiz;
        java.time.Instant dueAt = null;
        String due = dueField.getText().trim();
        if (!due.isEmpty()) {
            try {
                dueAt = java.time.LocalDate.parse(due).atStartOfDay(ZoneId.systemDefault()).toInstant();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, "Due date must be YYYY-MM-DD.", "Assign", JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
        final java.time.Instant finalDue = dueAt;
        final boolean quiz = isQuiz;
        final boolean optional = optionalBox.isSelected();
        Tasks.run("Create assignment", () -> {
            admin.createAssignment(user.id(), quiz ? id : null, quiz ? null : id,
                    optional, finalDue);
            return true;
        }, success -> {
            dueField.setText("");
            optionalBox.setSelected(false);
            reloadTable();
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Assign", JOptionPane.ERROR_MESSAGE));
    }

    private void reloadTable() {
        model.setRowCount(0);
        Tasks.run("Assignments", admin::allAssignments, rows -> {
            assignmentRows = List.copyOf(rows);
            for (AdminDaos.AdminAssignmentRow a : rows) {
                model.addRow(new Object[]{
                        a.userName(),
                        a.quizTitle() != null ? "Quiz: " + a.quizTitle()
                                : "Group: " + (a.groupName() != null ? a.groupName() : "?"),
                        a.isOptional() ? "optional" : "required",
                        a.dueAt() == null ? "—" : DUE.format(a.dueAt().atZone(ZoneId.systemDefault())),
                        DUE.format(a.createdAt().atZone(ZoneId.systemDefault()))});
            }
        }, err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }

    private void deleteSelected() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        int ok = JOptionPane.showConfirmDialog(this, "Delete the selected assignment?",
                "Delete", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        int modelRow = table.convertRowIndexToModel(row);
        AdminDaos.AdminAssignmentRow target = assignmentRows.get(modelRow);
        Tasks.run("Delete assignment", () -> {
            admin.deleteAssignment(target.id());
            return true;
        }, success -> reloadTable(),
                err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }
}
