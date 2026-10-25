package com.kayde.quizrenderer.ui.views.admin;

import com.kayde.quizrenderer.core.db.AdminDaos;
import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/** Admin: subject CRUD (web /admin/subjects parity). */
public class SubjectsAdminView extends JPanel implements MainFrame.Refreshable {

    private final AdminDaos admin = new AdminDaos();
    private final LookupDao lookup = new LookupDao();
    private final JPanel list = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    public SubjectsAdminView(MainFrame frame, AppContext ctx) {
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        JPanel header = new JPanel(new MigLayout("insets 0", "[grow][]"));
        header.add(Tasks.heading("Subjects", 18f));
        JButton add = new JButton("New Subject");
        add.addActionListener(e -> editDialog(null));
        header.add(add);
        add(header, "growx");

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 0));
        add(scroll, "grow, pushy");
    }

    @Override
    public void refresh() {
        list.removeAll();
        list.add(Tasks.muted("Loading…"));
        list.revalidate();
        Tasks.run("Subjects", lookup::subjects, this::render,
                err -> JOptionPane.showMessageDialog(this, err.getMessage()));
    }

    private void render(List<LookupDao.SubjectRow> subjects) {
        list.removeAll();
        if (subjects.isEmpty()) {
            list.add(Tasks.muted("No subjects yet — create one to organise quizzes."));
        }
        for (LookupDao.SubjectRow s : subjects) {
            JPanel row = new JPanel(new MigLayout("fillx, insets 8 12", "[grow][][]"));
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                    UIManager.getColor("Component.borderColor")));
            JPanel info = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
            info.setOpaque(false);
            info.add(new JLabel(s.name() + "  ·  /" + s.slug()) {{
                setFont(getFont().deriveFont(Font.BOLD, 12f));
            }});
            info.add(Tasks.muted(s.quizCount() + (s.quizCount() == 1 ? " quiz" : " quizzes")
                    + (s.description() == null ? "" : " · " + s.description())));
            row.add(info, "growx");
            JButton edit = new JButton("Edit");
            edit.addActionListener(e -> editDialog(s));
            JButton delete = new JButton("Delete");
            delete.addActionListener(e -> {
                int ok = JOptionPane.showConfirmDialog(this,
                        "Delete subject \"" + s.name() + "\"? Quizzes keep existing but lose this subject.",
                        "Delete", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
                if (ok != JOptionPane.OK_OPTION) return;
                Tasks.run("Delete subject", () -> {
                    admin.deleteSubject(s.id());
                    return true;
                }, success -> refresh(),
                        err -> JOptionPane.showMessageDialog(this, err.getMessage()));
            });
            row.add(edit);
            row.add(delete);
            list.add(row, "growx");
        }
        list.revalidate();
        list.repaint();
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
}
