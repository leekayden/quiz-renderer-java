package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** Admin subject directory with explicit create, edit, and delete actions. */
public class SubjectsAdminView extends JPanel implements MainFrame.Refreshable {

    private final AdminDaos admin = new AdminDaos();
    private final LookupDao lookup = new LookupDao();
    private final SubjectTableModel model = new SubjectTableModel();
    private final JTable table = new JTable(model);
    private final JLabel summary = Tasks.muted(" ");
    private final JButton editButton = new JButton("Edit");
    private final JButton deleteButton = new JButton("Delete");

    public SubjectsAdminView(MainFrame frame, AppContext ctx) {
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        JPanel heading = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        heading.setOpaque(false);
        heading.add(Tasks.heading("Subjects", 20f), "growx");
        heading.add(Tasks.muted("Create and maintain subjects used to organise quizzes."),
                "growx");
        header.add(heading, BorderLayout.CENTER);
        JButton add = new JButton("New subject");
        add.addActionListener(e -> editDialog(null));
        header.add(add, BorderLayout.EAST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        editButton.setEnabled(false);
        deleteButton.setEnabled(false);
        editButton.addActionListener(e -> editSelected());
        deleteButton.addActionListener(e -> deleteSelected());
        actions.add(editButton);
        actions.add(deleteButton);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(28, table.getRowHeight()));
        table.getAccessibleContext().setAccessibleName("Subjects");
        table.getAccessibleContext().setAccessibleDescription(
                "Select a subject to edit or delete it.");
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateActions();
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    editSelected();
                }
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "editSelectedSubject");
        table.getActionMap().put("editSelectedSubject", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                editSelected();
            }
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(180);
        table.getColumnModel().getColumn(1).setPreferredWidth(160);
        table.getColumnModel().getColumn(2).setPreferredWidth(120);
        table.getColumnModel().getColumn(3).setPreferredWidth(420);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        add(header, "growx");
        add(actions, "growx, gaptop 14");
        add(summary, "growx, gaptop 8");
        add(scroll, "grow, pushy, gaptop 6");
    }

    @Override
    public void refresh() {
        summary.setText("Loading subjects…");
        table.clearSelection();
        model.setRows(List.of());
        Tasks.run("Subjects", lookup::subjects, this::render,
                err -> summary.setText("Could not load subjects: " + err.getMessage()));
    }

    private void render(List<LookupDao.SubjectRow> subjects) {
        model.setRows(subjects);
        summary.setText(subjects.isEmpty() ? "No subjects yet."
                : subjects.size() + (subjects.size() == 1 ? " subject" : " subjects"));
        updateActions();
    }

    private void updateActions() {
        boolean selected = table.getSelectedRow() >= 0;
        editButton.setEnabled(selected);
        deleteButton.setEnabled(selected);
    }

    private LookupDao.SubjectRow selectedSubject() {
        int selected = table.getSelectedRow();
        return selected < 0 ? null : model.rowAt(table.convertRowIndexToModel(selected));
    }

    private void editSelected() {
        LookupDao.SubjectRow subject = selectedSubject();
        if (subject != null) editDialog(subject);
    }

    private void deleteSelected() {
        LookupDao.SubjectRow subject = selectedSubject();
        if (subject == null) return;
        int ok = JOptionPane.showConfirmDialog(this,
                "Delete subject \"" + subject.name()
                        + "\"? Existing quizzes will no longer have this subject.",
                "Delete subject", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        deleteButton.setEnabled(false);
        Tasks.run("Delete subject", () -> {
            admin.deleteSubject(subject.id());
            return true;
        }, success -> refresh(),
                err -> {
                    updateActions();
                    JOptionPane.showMessageDialog(this, err.getMessage(),
                            "Delete subject", JOptionPane.ERROR_MESSAGE);
                });
    }

    private void editDialog(LookupDao.SubjectRow existing) {
        JTextField name = new JTextField(existing == null ? "" : existing.name(), 20);
        JTextField slug = new JTextField(existing == null ? "" : existing.slug(), 20);
        JTextField description = new JTextField(existing == null ? "" :
                (existing.description() == null ? "" : existing.description()), 24);
        JPanel panel = new JPanel(new MigLayout("wrap 2", "[][grow]"));
        panel.add(new JLabel("Name:"));
        panel.add(name);
        panel.add(new JLabel("Slug (a-z, 0-9, -):"));
        panel.add(slug);
        panel.add(new JLabel("Description:"));
        panel.add(description);
        int ok = JOptionPane.showConfirmDialog(this, panel,
                existing == null ? "New Subject" : "Edit Subject",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION || name.getText().isBlank() || slug.getText().isBlank()) return;
        Tasks.run("Save subject", () -> {
            if (existing == null) {
                admin.createSubject(name.getText().trim(), slug.getText().trim(), description.getText());
            } else {
                admin.updateSubject(existing.id(), name.getText().trim(), slug.getText().trim(),
                        description.getText());
            }
            return true;
        }, success -> refresh(),
                err -> JOptionPane.showMessageDialog(this, err.getMessage(), "Save", JOptionPane.ERROR_MESSAGE));
    }

    private static final class SubjectTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Subject", "Slug", "Active quizzes", "Description"
        };
        private List<LookupDao.SubjectRow> rows = List.of();

        void setRows(List<LookupDao.SubjectRow> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        LookupDao.SubjectRow rowAt(int row) {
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
            return column == 2 ? Long.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            LookupDao.SubjectRow subject = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> subject.name();
                case 1 -> subject.slug();
                case 2 -> subject.quizCount();
                case 3 -> subject.description() == null || subject.description().isBlank()
                        ? "—" : subject.description();
                default -> throw new IndexOutOfBoundsException(
                        "Unknown subject column: " + columnIndex);
            };
        }
    }
}
