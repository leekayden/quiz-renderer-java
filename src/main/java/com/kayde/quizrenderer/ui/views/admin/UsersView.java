package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.api.AdminDaos;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import java.awt.Component;

/** Admin: account directory with role changes. */
public final class UsersView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final AdminDaos admin = new AdminDaos();
    private final TableView<AdminDaos.UserRow> table;
    private final JComboBox<String> roleCombo = new JComboBox<>(new String[]{"USER", "ADMIN"});
    private final JButton applyRole = new JButton(I18n.tr("admin.users.updateRole"));
    private final JLabel summary = Labels.description(" ");

    private static String roleName(String role) {
        return "ADMIN".equals(role)
                ? I18n.tr("sidebar.role.admin") : I18n.tr("sidebar.role.student");
    }

    public UsersView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        table = TableView.of(I18n.tr("admin.users.title"),
                Columns.text(I18n.tr("admin.users.col.user"), 180, AdminDaos.UserRow::name),
                Columns.text(I18n.tr("admin.users.col.email"), 260, AdminDaos.UserRow::email),
                Columns.text(I18n.tr("admin.users.col.role"), 90, row -> roleName(row.role())),
                Columns.number(I18n.tr("admin.users.col.attempts"), 90, AdminDaos.UserRow::attempts),
                Columns.number(I18n.tr("admin.users.col.assigned"), 90,
                        AdminDaos.UserRow::assignments),
                Columns.number(I18n.tr("admin.users.col.uplinked"), 90, AdminDaos.UserRow::uplinks));
        table.setEmptyText(I18n.tr("admin.users.empty"));
        table.onSelection(this::selectionChanged);

        roleCombo.setEnabled(false);
        roleCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                setText(roleName((String) value));
                return this;
            }
        });
        applyRole.setEnabled(false);
        roleCombo.addActionListener(e -> applyRole.setEnabled(roleChangePending()));
        applyRole.addActionListener(e -> applyRole());

        JPanel toolbar = new JPanel(new MigLayout("insets 0 0 8 0, fillx", "[]6[]10[grow]"));
        toolbar.add(Labels.small(I18n.tr("admin.users.roleLabel")));
        toolbar.add(roleCombo);
        toolbar.add(applyRole);

        add(Panels.header(I18n.tr("admin.users.title"),
                I18n.tr("admin.users.description"), null), "growx");
        add(toolbar, "growx, gaptop " + UiMetrics.SECTION_GAP);
        add(table, "grow, pushy");
        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    @Override
    public void refresh() {
        summary.setText(I18n.tr("admin.users.loading"));
        Tasks.run("Users", admin::users, users -> {
            table.setRows(users);
            summary.setText(I18n.plural("admin.users.count", users.size()));
            selectionChanged(null);
        }, error -> {
            table.setMessage(I18n.tr("admin.users.loadFailed", Dialogs.describe(error)));
            summary.setText(" ");
        });
    }

    private void selectionChanged(AdminDaos.UserRow user) {
        roleCombo.setEnabled(user != null);
        if (user == null) {
            applyRole.setEnabled(false);
            return;
        }
        if (!user.role().equals(roleCombo.getSelectedItem())) {
            roleCombo.setSelectedItem(user.role());
        }
        applyRole.setEnabled(false);
    }

    private boolean roleChangePending() {
        AdminDaos.UserRow user = table.selected();
        return user != null && !user.role().equals(roleCombo.getSelectedItem());
    }

    private void applyRole() {
        AdminDaos.UserRow user = table.selected();
        String role = (String) roleCombo.getSelectedItem();
        if (user == null || role == null || role.equals(user.role())) {
            return;
        }
        applyRole.setEnabled(false);
        Tasks.run("Update role", () -> {
            admin.updateUserRole(user.id(), role);
            return true;
        }, done -> refresh(),
                error -> {
                    applyRole.setEnabled(true);
                    Dialogs.error(navigator.window(), I18n.tr("admin.users.updateRole"), error);
                });
    }
}
