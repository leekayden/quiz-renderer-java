package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.Refreshable;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Columns;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.TableView;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Admin: create, edit and delete subjects. */
public final class SubjectsAdminView extends JPanel implements Refreshable {

    private final Navigator navigator;
    private final AdminDaos admin = new AdminDaos();
    private final LookupDao lookups = new LookupDao();
    private final TableView<LookupDao.SubjectRow> table;
    private final JButton edit = new JButton("Edit");
    private final JButton delete = new JButton("Delete");
    private final JLabel summary = Labels.description(" ");

    public SubjectsAdminView(Navigator navigator, AppContext ctx) {
        super(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        this.navigator = navigator;

        table = TableView.of("Subjects",
                Columns.text("Subject", 180, LookupDao.SubjectRow::name),
                Columns.text("Slug", 160, LookupDao.SubjectRow::slug),
                Columns.number("Active quizzes", 110, LookupDao.SubjectRow::quizCount),
                Columns.mutedText("Description", 420, LookupDao.SubjectRow::description));
        table.setEmptyText("No subjects yet.");
        table.onSelection(row -> {
            edit.setEnabled(row != null);
            delete.setEnabled(row != null);
        });
        table.onActivate(row -> editDialog(row));

        edit.setEnabled(false);
        delete.setEnabled(false);
        edit.addActionListener(e -> editDialog(table.selected()));
        delete.addActionListener(e -> delete(table.selected()));

        JButton add = Buttons.primary("New subject", () -> editDialog(null));
        add(Panels.header(I18n.tr("admin.subjects.title"),
                I18n.tr("admin.subjects.description"),
                Panels.actions(add)), "growx");
        add(Panels.actions(edit, delete), "growx, gaptop " + UiMetrics.SECTION_GAP);
        add(table, "grow, pushy, gaptop " + UiMetrics.CONTROL_GAP);
        add(summary, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    @Override
    public void refresh() {
        summary.setText("Loading subjects…");
        Tasks.run("Subjects", lookups::subjects, subjects -> {
            table.setRows(subjects);
            summary.setText(Labels.plural(subjects.size(), "subject", "subjects"));
        }, error -> {
            table.setMessage("Could not load subjects: " + Dialogs.describe(error));
            summary.setText(" ");
        });
    }

    private void delete(LookupDao.SubjectRow subject) {
        if (subject == null) {
            return;
        }
        boolean confirmed = Dialogs.confirmDestructive(navigator.window(), "Delete subject",
                "Delete \"" + subject.name() + "\"?\n"
                        + "Quizzes in this subject keep existing but lose the subject.", "Delete");
        if (!confirmed) {
            return;
        }
        delete.setEnabled(false);
        Tasks.run("Delete subject", () -> {
            admin.deleteSubject(subject.id());
            return true;
        }, done -> refresh(),
                error -> {
                    delete.setEnabled(true);
                    Dialogs.error(navigator.window(), "Delete subject", error);
                });
    }

    private void editDialog(LookupDao.SubjectRow existing) {
        JTextField name = new JTextField(existing == null ? "" : existing.name(), 22);
        JTextField slug = new JTextField(existing == null ? "" : existing.slug(), 22);
        JTextField description = new JTextField(existing == null ? ""
                : existing.description() == null ? "" : existing.description(), 30);

        JPanel form = new JPanel(new MigLayout("insets 10, wrap 2", "[][grow]"));
        addRow(form, "Name", name);
        addRow(form, "Slug (a-z, 0-9, -)", slug);
        addRow(form, "Description", description);

        JOptionPane pane = new JOptionPane(form, JOptionPane.PLAIN_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        javax.swing.JDialog dialog = pane.createDialog(navigator.window(),
                existing == null ? "New subject" : "Edit subject");
        dialog.setVisible(true);
        Object value = pane.getValue();
        if (!(value instanceof Integer choice) || choice != JOptionPane.OK_OPTION) {
            return;
        }
        if (name.getText().isBlank() || slug.getText().isBlank()) {
            Dialogs.error(navigator.window(), "Save subject", "Name and slug are required.");
            return;
        }
        String cleanName = name.getText().trim();
        String cleanSlug = slug.getText().trim();
        String cleanDescription = description.getText().trim();
        Tasks.run("Save subject", () -> {
            if (existing == null) {
                admin.createSubject(cleanName, cleanSlug, cleanDescription);
            } else {
                admin.updateSubject(existing.id(), cleanName, cleanSlug, cleanDescription);
            }
            return true;
        }, done -> refresh(), error -> Dialogs.error(navigator.window(), "Save subject", error));
    }

    private void addRow(JPanel form, String label, JComponent field) {
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        form.add(caption);
        form.add(field, "growx, wrap");
    }
}
