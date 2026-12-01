package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.components.Tasks;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Sortable attempt history with explicit review, resume, and details actions. */
public class AttemptsView extends JPanel implements MainFrame.Refreshable {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a");

    private final MainFrame frame;
    private final AppContext ctx;
    private final AttemptDao attemptDao = new AttemptDao();
    private final AttemptTableModel tableModel = new AttemptTableModel();
    private final JTable table = new JTable(tableModel);
    private final JLabel summary = Tasks.muted(" ");
    private final JLabel emptyState = Tasks.muted(" ");
    private final JPanel results = new JPanel(new CardLayout());
    private final CardLayout resultCards = (CardLayout) results.getLayout();
    private final JButton openButton = new JButton("Open attempt");
    private List<AttemptDao.AttemptListRow> attempts = List.of();

    public AttemptsView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        JPanel header = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        header.setOpaque(false);
        header.add(Tasks.heading("Attempt history", 20f), "growx");
        header.add(Tasks.muted("Review submitted work or resume an attempt in progress."), "growx");

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        openButton.setEnabled(false);
        openButton.addActionListener(e -> openSelected());
        actions.add(openButton);
        header.add(actions, "growx, wrap");

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(Math.max(28, table.getRowHeight()));
        table.getAccessibleContext().setAccessibleName("Attempt history");
        table.getAccessibleContext().setAccessibleDescription(
                "Select an attempt and press Enter or activate Open attempt.");
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateOpenButton();
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    openSelected();
                }
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "openSelectedAttempt");
        table.getActionMap().put("openSelectedAttempt", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                openSelected();
            }
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(380);
        table.getColumnModel().getColumn(1).setPreferredWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(190);
        table.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value,
                                                          boolean selected, boolean focus,
                                                          int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focus, row, column);
                setHorizontalAlignment(SwingConstants.RIGHT);
                if (value instanceof Number number) {
                    double score = number.doubleValue();
                    setText(String.format("%.0f%% · %s", score, Grades.forScore(score).grade()));
                } else {
                    setText("—");
                }
                return this;
            }
        });
        table.getColumnModel().getColumn(3).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value,
                                                          boolean selected, boolean focus,
                                                          int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focus, row, column);
                setText(value instanceof Instant instant
                        ? DATE_TIME.format(instant.atZone(ZoneId.systemDefault()))
                        : "Unknown date");
                return this;
            }
        });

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
        if (!ctx.isLoggedIn()) {
            show("Log in to track your attempts.");
            return;
        }
        summary.setText("Loading attempts…");
        openButton.setEnabled(false);
        Tasks.run("Attempts", () -> attemptDao.listForUser(ctx.user().id(), 200),
                this::render, err -> show("Could not load attempts: " + err.getMessage()));
    }

    private void render(List<AttemptDao.AttemptListRow> attempts) {
        this.attempts = List.copyOf(attempts);
        tableModel.setRows(this.attempts);
        table.clearSelection();
        updateOpenButton();
        summary.setText(attempts.size() + (attempts.size() == 1
                ? " attempt" : " attempts"));
        if (attempts.isEmpty()) {
            show("No attempts yet.");
            return;
        }
        resultCards.show(results, "table");
    }

    private void show(String message) {
        attempts = List.of();
        tableModel.setRows(attempts);
        table.clearSelection();
        openButton.setEnabled(false);
        summary.setText(message);
        emptyState.setText(message);
        resultCards.show(results, "empty");
    }

    private void updateOpenButton() {
        int selected = table.getSelectedRow();
        if (selected < 0) {
            openButton.setText("Open attempt");
            openButton.setEnabled(false);
            return;
        }
        int modelRow = table.convertRowIndexToModel(selected);
        AttemptDao.AttemptListRow attempt = attempts.get(modelRow);
        openButton.setText(actionLabel(attempt));
        openButton.setEnabled(true);
    }

    private void openSelected() {
        int selected = table.getSelectedRow();
        if (selected < 0) return;
        AttemptDao.AttemptListRow attempt = attempts.get(table.convertRowIndexToModel(selected));
        if (attempt.score() != null) {
            frame.openAttemptReview(attempt.id());
        } else if ("IN_PROGRESS".equals(attempt.status())) {
            AttemptFlow.open(frame, ctx, attempt.quizId(), attempt.id());
        } else {
            frame.openQuizDetail(attempt.quizId());
        }
    }

    private static String actionLabel(AttemptDao.AttemptListRow attempt) {
        if (attempt.score() != null) return "Review attempt";
        if ("IN_PROGRESS".equals(attempt.status())) return "Resume attempt";
        return "Open quiz";
    }

    private static String displayStatus(String status) {
        String text = status.toLowerCase().replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static final class AttemptTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Quiz", "Status", "Score", "Date"};
        private List<AttemptDao.AttemptListRow> rows = List.of();

        void setRows(List<AttemptDao.AttemptListRow> rows) {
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
            return switch (column) {
                case 2 -> Double.class;
                case 3 -> Instant.class;
                default -> String.class;
            };
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            AttemptDao.AttemptListRow attempt = rows.get(rowIndex);
            Instant when = attempt.submittedAt() != null
                    ? attempt.submittedAt() : attempt.startedAt();
            return switch (columnIndex) {
                case 0 -> attempt.quizTitle();
                case 1 -> displayStatus(attempt.status());
                case 2 -> attempt.score();
                case 3 -> when;
                default -> throw new IndexOutOfBoundsException(
                        "Unknown attempt column: " + columnIndex);
            };
        }
    }
}
