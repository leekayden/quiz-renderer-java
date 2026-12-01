package com.kayde.quizrenderer.ui.views;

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

/** Sortable subject directory with explicit navigation to filtered quizzes. */
public class SubjectsView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final LookupDao lookupDao = new LookupDao();
    private final SubjectTableModel tableModel = new SubjectTableModel();
    private final JTable table = new JTable(tableModel);
    private final JLabel summary = Tasks.muted(" ");
    private final JLabel emptyState = Tasks.muted(" ");
    private final JPanel results = new JPanel(new CardLayout());
    private final CardLayout resultCards = (CardLayout) results.getLayout();
    private final JButton browseButton = new JButton("Browse quizzes");
    private List<LookupDao.SubjectRow> subjects = List.of();

    public SubjectsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        JPanel header = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        header.setOpaque(false);
        header.add(Tasks.heading("Subjects", 20f), "growx");
        header.add(Tasks.muted("Choose a subject to narrow the quiz library."), "growx");

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        browseButton.setEnabled(false);
        browseButton.addActionListener(e -> browseSelected());
        actions.add(browseButton);
        header.add(actions, "growx, wrap");

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(28, table.getRowHeight()));
        table.getAccessibleContext().setAccessibleName("Subjects");
        table.getAccessibleContext().setAccessibleDescription(
                "Select a subject and press Enter or activate Browse quizzes.");
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) browseButton.setEnabled(table.getSelectedRow() >= 0);
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    browseSelected();
                }
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "browseSelectedSubject");
        table.getActionMap().put("browseSelectedSubject", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                browseSelected();
            }
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(110);
        table.getColumnModel().getColumn(2).setPreferredWidth(520);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        emptyState.setHorizontalAlignment(SwingConstants.CENTER);
        results.add(tableScroll, "table");
        JPanel emptyPanel = new JPanel(new BorderLayout());
        emptyPanel.add(emptyState, BorderLayout.CENTER);
        results.add(emptyPanel, "empty");

        add(header, "growx");
        add(summary, "growx, gaptop 14");
        add(results, "grow, pushy, gaptop 8");
    }

    @Override
    public void refresh() {
        summary.setText("Loading subjects…");
        browseButton.setEnabled(false);
        Tasks.run("Subjects", lookupDao::subjects, this::render,
                err -> show("Could not load subjects: " + err.getMessage()));
    }

    private void render(List<LookupDao.SubjectRow> subjects) {
        this.subjects = List.copyOf(subjects);
        tableModel.setRows(this.subjects);
        table.clearSelection();
        browseButton.setEnabled(false);
        summary.setText(subjects.size() + (subjects.size() == 1
                ? " subject" : " subjects"));
        if (subjects.isEmpty()) {
            show("No subjects yet.");
            return;
        }
        resultCards.show(results, "table");
    }

    private void show(String message) {
        subjects = List.of();
        tableModel.setRows(subjects);
        table.clearSelection();
        browseButton.setEnabled(false);
        summary.setText(message);
        emptyState.setText(message);
        resultCards.show(results, "empty");
    }

    private void browseSelected() {
        int selected = table.getSelectedRow();
        if (selected < 0) return;
        LookupDao.SubjectRow subject = subjects.get(table.convertRowIndexToModel(selected));
        frame.showQuizzesFiltered(subject.id(), null);
    }

    private static final class SubjectTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Subject", "Active quizzes", "Description"};
        private List<LookupDao.SubjectRow> rows = List.of();

        void setRows(List<LookupDao.SubjectRow> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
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
            return column == 1 ? Long.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            LookupDao.SubjectRow subject = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> subject.name();
                case 1 -> subject.quizCount();
                case 2 -> subject.description() == null || subject.description().isBlank()
                        ? "—" : subject.description();
                default -> throw new IndexOutOfBoundsException(
                        "Unknown subject column: " + columnIndex);
            };
        }
    }
}
