package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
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

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Admin: account directory with role changes. */
public final class UsersView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final AdminDaos admin = new AdminDaos();
    private final TableView<AdminDaos.UserRow> table;
    private final JComboBox<String> roleCombo = new JComboBox<>(new String[]{"USER", "ADMIN"});
    private final JButton applyRole = new JButton("Update role");
    private final JLabel summary = Labels.description(" ");

    public UsersView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        table = TableView.of("User directory",
                Columns.text("User", 180, AdminDaos.UserRow::name),
                Columns.text("Email", 260, AdminDaos.UserRow::email),
                Columns.text("Role", 90, AdminDaos.UserRow::role),
                Columns.number("Attempts", 90, AdminDaos.UserRow::attempts),
                Columns.number("Assigned", 90, AdminDaos.UserRow::assignments),
                Columns.number("Uplinked", 90, AdminDaos.UserRow::uplinks));
        table.setEmptyText("No accounts yet.");
        table.onSelection(this::selectionChanged);

        roleCombo.setEnabled(false);
        applyRole.setEnabled(false);
        roleCombo.addActionListener(e -> applyRole.setEnabled(roleChangePending()));
        applyRole.addActionListener(e -> applyRole());

        JPanel toolbar = new JPanel(new MigLayout("insets 0 0 8 0, fillx", "[]6[]10[grow]"));
        toolbar.add(Labels.small("Selected user's role"));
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
        summary.setText("Loading users…");
        Tasks.run("Users", admin::users, users -> {
            table.setRows(users);
            summary.setText(Labels.plural(users.size(), "user", "users"));
            selectionChanged(null);
        }, error -> {
            table.setMessage("Could not load users: " + Dialogs.describe(error));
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
                    Dialogs.error(navigator.window(), "Update role", error);
                });
    }
}
