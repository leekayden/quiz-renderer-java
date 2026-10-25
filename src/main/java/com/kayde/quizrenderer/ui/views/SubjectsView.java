package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * Subjects browser: table of subjects with active quiz counts; selecting one
 * navigates to the quizzes view filtered to it (web: /subjects + detail).
 */
public class SubjectsView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final AppContext ctx;
    private final LookupDao lookupDao = new LookupDao();
    private final JPanel listPanel = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    public SubjectsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 20, wrap 1", "[grow]"));
        add(Tasks.heading("Subjects", 18f));
        add(Tasks.muted("Browse quizzes by subject."), "wrap 10");

        JScrollPane scroll = new JScrollPane(listPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 0));
        add(scroll, "grow, pushy");
    }

    @Override
    public void refresh() {
        listPanel.removeAll();
        listPanel.add(Tasks.muted("Loading…"));
        listPanel.revalidate();

        Tasks.run("Subjects", lookupDao::subjects, this::render,
                err -> show("Could not load subjects: " + err.getMessage()));
    }

    private void render(List<LookupDao.SubjectRow> subjects) {
        listPanel.removeAll();
        if (subjects.isEmpty()) {
            show("No subjects yet.");
            return;
        }
        for (LookupDao.SubjectRow s : subjects) {
            JPanel row = new JPanel(new MigLayout("fillx, insets 10 14 10 14", "[grow][]"));
            JLabel name = Tasks.heading(s.name(), 14f);
            row.add(name, "growx");
            row.add(Badges.muted(s.quizCount() + (s.quizCount() == 1 ? " quiz" : " quizzes")));
            if (s.description() != null && !s.description().isBlank()) {
                row.add(Tasks.muted(s.description()), "growx, span 2, wrap");
            }
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                    UIManager.getColor("Component.borderColor")));
            row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String subjectId = s.id();
            row.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    frame.showQuizzesFiltered(subjectId, null);
                }
            });
            listPanel.add(row, "growx");
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private void show(String message) {
        listPanel.removeAll();
        listPanel.add(Tasks.muted(message), "growx, gaptop 30");
        listPanel.revalidate();
        listPanel.repaint();
    }
}
