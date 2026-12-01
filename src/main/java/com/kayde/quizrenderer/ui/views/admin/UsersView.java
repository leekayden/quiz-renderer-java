package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.List;

/** Admin user directory with explicit role updates for the selected account. */
public class UsersView extends JPanel implements MainFrame.Refreshable {

    private final AdminDaos admin = new AdminDaos();
    private final UserTableModel model = new UserTableModel();
    private final JTable table = new JTable(model);
    private final JComboBox<String> roleCombo = new JComboBox<>(new String[]{"USER", "ADMIN"});
    private final JButton applyRole = new JButton("Update role");
    private final JLabel summary = Tasks.muted(" ");

    public UsersView(MainFrame frame, AppContext ctx) {
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        add(Tasks.heading("User directory", 20f), "growx");
        add(Tasks.muted("Review account activity and manage administrative roles."),
                "growx, wrap 12");

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        roleCombo.setEnabled(false);
        applyRole.setEnabled(false);
        roleCombo.addActionListener(e -> updateRoleControlsForSelection());
        applyRole.addActionListener(e -> updateSelectedRole());
        actions.add(new JLabel("Selected user's role"));
        actions.add(roleCombo);
        actions.add(applyRole);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(28, table.getRowHeight()));
        table.getAccessibleContext().setAccessibleName("User directory");
        table.getAccessibleContext().setAccessibleDescription(
                "Select a user, choose a role, and activate Update role.");
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateRoleControls();
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setPreferredWidth(280);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        table.getColumnModel().getColumn(4).setPreferredWidth(90);
        table.getColumnModel().getColumn(5).setPreferredWidth(90);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        add(actions, "growx");
        add(summary, "growx, gaptop 10");
        add(scroll, "grow, pushy, gaptop 6");
    }

    @Override
    public void refresh() {
        summary.setText("Loading users…");
        applyRole.setEnabled(false);
        Tasks.run("Users", admin::users, this::render,
                err -> {
                    summary.setText("Could not load users: " + err.getMessage());
                    model.setRows(List.of());
                    table.clearSelection();
                    roleCombo.setEnabled(false);
                    applyRole.setEnabled(false);
                });
    }

    private void render(List<AdminDaos.UserRow> users) {
        model.setRows(users);
        table.clearSelection();
        summary.setText(users.size() + (users.size() == 1 ? " user" : " users"));
        updateRoleControls();
    }

    private void updateRoleControls() {
        int selected = table.getSelectedRow();
        if (selected < 0) {
            roleCombo.setEnabled(false);
            applyRole.setEnabled(false);
            return;
        }
        AdminDaos.UserRow user = model.rowAt(table.convertRowIndexToModel(selected));
        roleCombo.setEnabled(true);
        if (!user.role().equals(roleCombo.getSelectedItem())) {
            roleCombo.setSelectedItem(user.role());
        }
        applyRole.setEnabled(!user.role().equals(roleCombo.getSelectedItem()));
    }

    private void updateRoleControlsForSelection() {
        int selected = table.getSelectedRow();
        if (selected < 0) {
            applyRole.setEnabled(false);
            return;
        }
        AdminDaos.UserRow user = model.rowAt(table.convertRowIndexToModel(selected));
        applyRole.setEnabled(!user.role().equals(roleCombo.getSelectedItem()));
    }

    private void updateSelectedRole() {
        int selected = table.getSelectedRow();
        if (selected < 0) return;
        AdminDaos.UserRow user = model.rowAt(table.convertRowIndexToModel(selected));
        String role = (String) roleCombo.getSelectedItem();
        if (role == null || role.equals(user.role())) return;
        applyRole.setEnabled(false);
        Tasks.run("Update role", () -> {
            admin.updateUserRole(user.id(), role);
            return true;
        }, success -> refresh(),
                err -> {
                    updateRoleControlsForSelection();
                    JOptionPane.showMessageDialog(this, err.getMessage(),
                            "Update role", JOptionPane.ERROR_MESSAGE);
                });
    }

    private static final class UserTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "User", "Email", "Role", "Attempts", "Assigned", "Uplinked"
        };
        private List<AdminDaos.UserRow> rows = List.of();

        void setRows(List<AdminDaos.UserRow> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        AdminDaos.UserRow rowAt(int row) {
            return rows.get(row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column >= 3 ? Long.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            AdminDaos.UserRow user = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> user.name();
                case 1 -> user.email();
                case 2 -> user.role();
                case 3 -> user.attempts();
                case 4 -> user.assignments();
                case 5 -> user.uplinks();
                default -> throw new IndexOutOfBoundsException(
                        "Unknown user column: " + columnIndex);
            };
        }
    }
}
