package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

/** Admin: user directory with role management (web /admin/users parity). */
public class UsersView extends JPanel implements MainFrame.Refreshable {

    private final AppContext ctx;
    private final AdminDaos admin = new AdminDaos();
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"User", "Email", "Role", "Attempts", "Assigned", "Uplinked", ""}, 0) {
        @Override
        public boolean isCellEditable(int row, int col) {
            return col == 2 || col == 6;
        }
    };
    private final JTable table = new JTable(model);

    public UsersView(MainFrame frame, AppContext ctx) {
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("User Directory", 18f));
        add(Tasks.muted("Manage user accounts and assign administrative privileges."), "wrap 10");

        table.setRowHeight(28);
        JScrollPane scroll = new JScrollPane(table);
        add(scroll, "grow, pushy");
    }

    @Override
    public void refresh() {
        model.setRowCount(0);
        Tasks.run("Users", admin::users, this::render,
                err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }

    private void render(List<AdminDaos.UserRow> users) {
        model.setRowCount(0);
        for (AdminDaos.UserRow u : users) {
            model.addRow(new Object[]{
                    u.name(), u.email(), u.role(), u.attempts(), u.assignments(), u.uplinks(),
                    "Apply"});
        }
        // Role editor: combo cell for column 2.
        JComboBox<String> roleCombo = new JComboBox<>(new String[]{"USER", "ADMIN"});
        table.getColumnModel().getColumn(2).setCellEditor(new DefaultCellEditor(roleCombo));
        // Apply button column.
        table.getColumnModel().getColumn(6).setCellRenderer((t, value, isSelected, hasFocus, row, col) -> {
            JButton b = new JButton("Apply");
            b.setMargin(new Insets(2, 8, 2, 8));
            return b;
        });
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                int col = table.columnAtPoint(e.getPoint());
                int row = table.rowAtPoint(e.getPoint());
                if (col == 6 && row >= 0) {
                    String role = String.valueOf(model.getValueAt(row, 2));
                    String email = String.valueOf(model.getValueAt(row, 1));
                    AdminDaos.UserRow target = users.stream()
                            .filter(u -> u.email().equals(email)).findFirst().orElse(null);
                    if (target == null) return;
                    Tasks.run("Update role", () -> {
                        admin.updateUserRole(target.id(), role);
                        return true;
                    }, ok -> refresh(),
                            err -> JOptionPane.showMessageDialog(UsersView.this, err.getMessage()));
                }
            }
        });
    }
}
