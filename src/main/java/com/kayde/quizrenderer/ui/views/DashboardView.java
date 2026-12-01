package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AssignmentDao;
import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Grades;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.AttemptFlow;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Desktop dashboard for assignments, recent work, and grading reference. */
public class DashboardView extends JPanel implements MainFrame.Refreshable {

    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("MMM d");

    private final MainFrame frame;
    private final AppContext ctx;
    private final AssignmentDao assignmentDao = new AssignmentDao();
    private final AttemptDao attemptDao = new AttemptDao();
    private final JPanel body = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    public DashboardView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET, "[grow]"));
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, "grow");
    }

    @Override
    public void refresh() {
        if (!ctx.isLoggedIn()) {
            body.removeAll();
            body.add(Tasks.muted("Log in to see your dashboard."));
            body.revalidate();
            return;
        }
        body.removeAll();
        body.add(Tasks.muted("Loading…"));
        body.revalidate();

        Tasks.run("Dashboard", () -> new Object[]{
                assignmentDao.forUser(ctx.user().id()),
                attemptDao.listForUser(ctx.user().id(), 8),
                assignmentDao.uplinksForUser(ctx.user().id())
        }, this::render, err -> {
            body.removeAll();
            body.add(Tasks.muted("Could not load dashboard: " + err.getMessage()));
            body.revalidate();
        });
    }

    private void render(Object[] data) {
        @SuppressWarnings("unchecked")
        List<AssignmentDao.AssignmentRow> assignments = (List<AssignmentDao.AssignmentRow>) data[0];
        @SuppressWarnings("unchecked")
        List<AttemptDao.AttemptListRow> attempts = (List<AttemptDao.AttemptListRow>) data[1];
        @SuppressWarnings("unchecked")
        List<AssignmentDao.UplinkRow> uplinks = (List<AssignmentDao.UplinkRow>) data[2];

        body.removeAll();
        body.add(Tasks.heading("Welcome back, " + ctx.user().displayName(), 20f), "wrap 2");
        body.add(Tasks.muted("Your assignments and recent quiz activity."), "wrap 12");

        // ── assignments ───────────────────────────────────────────────
        body.add(sectionHeader("Assignments", "All quizzes",
                () -> frame.showView(MainFrame.View.QUIZZES)), "growx, wrap 6");
        if (assignments.isEmpty()) {
            body.add(Tasks.muted("No assignments yet."), "growx, wrap 10");
        } else {
            AssignmentTableModel model = new AssignmentTableModel(assignments);
            JTable table = new JTable(model);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setAutoCreateRowSorter(true);
            table.setFillsViewportHeight(true);
            table.setRowHeight(Math.max(28, table.getRowHeight()));
            table.getAccessibleContext().setAccessibleName("Assignments");
            table.getAccessibleContext().setAccessibleDescription(
                    "Select an assignment and activate Open assignment to continue.");
            table.getColumnModel().getColumn(0).setPreferredWidth(340);
            table.getColumnModel().getColumn(1).setPreferredWidth(90);
            table.getColumnModel().getColumn(2).setPreferredWidth(180);
            table.getColumnModel().getColumn(3).setPreferredWidth(150);
            table.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable source, Object value,
                                                              boolean selected, boolean focus,
                                                              int row, int column) {
                    super.getTableCellRendererComponent(source, value, selected, focus, row, column);
                    if (value instanceof DueDisplay due) {
                        setText(due.label());
                        if (!selected) {
                            setForeground(due.urgency() < 0 ? ThemeManager.danger()
                                    : due.urgency() > 0 ? ThemeManager.warning()
                                    : source.getForeground());
                        }
                    }
                    return this;
                }
            });
            JButton open = new JButton("Open assignment");
            open.setEnabled(false);
            table.getSelectionModel().addListSelectionListener(e ->
                    open.setEnabled(!e.getValueIsAdjusting() && table.getSelectedRow() >= 0));
            Runnable openSelected = () -> openAssignment(table, assignments);
            open.addActionListener(e -> openSelected.run());
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        openSelected.run();
                    }
                }
            });
            table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .put(KeyStroke.getKeyStroke("ENTER"), "openSelectedAssignment");
            table.getActionMap().put("openSelectedAssignment", new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    openSelected.run();
                }
            });
            JPanel assignmentSection = new JPanel(new MigLayout(
                    "fillx, wrap 1, insets 0, gapy 6", "[grow]"));
            JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            actionRow.setOpaque(false);
            actionRow.add(open);
            assignmentSection.add(actionRow, "growx");
            JScrollPane scroll = new JScrollPane(table);
            scroll.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            assignmentSection.add(scroll, "growx, h 190!");
            body.add(assignmentSection, "growx, wrap 12");
        }

        // ── recent attempts ───────────────────────────────────────────
        body.add(sectionHeader("Recent Attempts", "View all",
                () -> frame.showView(MainFrame.View.ATTEMPTS)), "growx, wrap 6");
        if (attempts.isEmpty()) {
            body.add(Tasks.muted("No attempts yet."), "wrap 12");
        } else {
            AttemptTableModel model = new AttemptTableModel(attempts);
            JTable table = new JTable(model);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setAutoCreateRowSorter(true);
            table.setFillsViewportHeight(true);
            table.setRowHeight(Math.max(28, table.getRowHeight()));
            table.getAccessibleContext().setAccessibleName("Recent attempts");
            table.getAccessibleContext().setAccessibleDescription(
                    "Select an attempt and activate Open attempt to review or resume it.");
            table.getColumnModel().getColumn(0).setPreferredWidth(340);
            table.getColumnModel().getColumn(1).setPreferredWidth(120);
            table.getColumnModel().getColumn(2).setPreferredWidth(120);
            table.getColumnModel().getColumn(3).setPreferredWidth(180);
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
                            ? SHORT_DATE.format(instant.atZone(ZoneId.systemDefault()))
                            : "Unknown date");
                    return this;
                }
            });
            JButton open = new JButton("Open attempt");
            open.setEnabled(false);
            table.getSelectionModel().addListSelectionListener(e ->
                    open.setEnabled(!e.getValueIsAdjusting() && table.getSelectedRow() >= 0));
            Runnable openSelected = () -> openAttempt(table, attempts);
            open.addActionListener(e -> openSelected.run());
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        openSelected.run();
                    }
                }
            });
            table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .put(KeyStroke.getKeyStroke("ENTER"), "openSelectedAttempt");
            table.getActionMap().put("openSelectedAttempt", new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    openSelected.run();
                }
            });
            JPanel attemptSection = new JPanel(new MigLayout(
                    "fillx, wrap 1, insets 0, gapy 6", "[grow]"));
            JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            actionRow.setOpaque(false);
            actionRow.add(open);
            attemptSection.add(actionRow, "growx");
            JScrollPane scroll = new JScrollPane(table);
            scroll.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            attemptSection.add(scroll, "growx, h 210!");
            body.add(attemptSection, "growx, wrap 12");
        }

        // ── grading scale ─────────────────────────────────────────────
        body.add(Tasks.heading("Grading Scale", 13f), "wrap 6");
        JPanel scale = new JPanel(new MigLayout("fillx, wrap 2, insets 12", "[grow][grow]"));
        scale.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        for (Grades.GradeBand g : Grades.SCALE) {
            JPanel row = new JPanel(new MigLayout("insets 2 0", "[]8[54!][60!][grow]56!"));
            row.setOpaque(false);
            JPanel dot = new JPanel();
            dot.setBackground(g.color());
            dot.setPreferredSize(new Dimension(9, 9));
            row.add(dot);
            row.add(new JLabel(g.grade()) {{
                setFont(getFont().deriveFont(Font.BOLD, 11f));
            }});
            row.add(Tasks.muted(g.rangeLabel()));
            row.add(Tasks.muted(g.description()));
            row.add(Tasks.muted(g.gradePoint() == null ? "—"
                    : String.format("%.1f", g.gradePoint())));
            scale.add(row, "growx");
        }
        body.add(scale, "growx, wrap 12");

        // ── uplinked ──────────────────────────────────────────────────
        if (!uplinks.isEmpty()) {
            body.add(sectionHeader("Uplinked for Offline", "Manage",
                    () -> frame.showView(MainFrame.View.UPLINK)), "growx, wrap 6");
            JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            chips.setOpaque(false);
            for (AssignmentDao.UplinkRow u : uplinks) {
                String quizId = u.quizId();
                chips.add(Tasks.linkLike(u.title(), () -> frame.openQuizDetail(quizId)));
            }
            body.add(chips, "growx, wrap 10");
        }

        body.revalidate();
        body.repaint();
    }

    private void openAssignment(JTable table, List<AssignmentDao.AssignmentRow> assignments) {
        int selected = table.getSelectedRow();
        if (selected < 0) return;
        AssignmentDao.AssignmentRow assignment =
                assignments.get(table.convertRowIndexToModel(selected));
        if (assignment.quizId() != null) {
            frame.openQuizDetail(assignment.quizId());
        } else if (assignment.groupId() != null) {
            frame.showQuizzesFiltered(null, assignment.groupId());
        }
    }

    private void openAttempt(JTable table, List<AttemptDao.AttemptListRow> attempts) {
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

    private static String displayStatus(String status) {
        String text = status.toLowerCase().replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static DueDisplay dueDisplay(AssignmentDao.AssignmentRow assignment) {
        Instant dueAt = assignment.dueAt();
        if (dueAt == null) return new DueDisplay(null, "—", 0);
        Instant now = Instant.now();
        boolean overdue = dueAt.isBefore(now);
        boolean soon = !overdue && dueAt.isBefore(now.plusSeconds(48 * 3600));
        String prefix = overdue ? "Overdue · " : soon ? "Due soon · " : "Due · ";
        return new DueDisplay(dueAt,
                prefix + SHORT_DATE.format(dueAt.atZone(ZoneId.systemDefault())),
                overdue ? -1 : soon ? 1 : 0);
    }

    private record DueDisplay(Instant dueAt, String label, int urgency)
            implements Comparable<DueDisplay> {
        @Override
        public int compareTo(DueDisplay other) {
            if (dueAt == null) return other.dueAt == null ? 0 : 1;
            if (other.dueAt == null) return -1;
            return dueAt.compareTo(other.dueAt);
        }
    }

    private static final class AssignmentTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Assignment", "Type", "Due", "Status"};
        private final List<AssignmentDao.AssignmentRow> rows;

        AssignmentTableModel(List<AssignmentDao.AssignmentRow> rows) {
            this.rows = List.copyOf(rows);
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
            return column == 2 ? DueDisplay.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            AssignmentDao.AssignmentRow assignment = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> assignment.quizTitle() != null ? assignment.quizTitle()
                        : assignment.groupName() != null ? assignment.groupName() : "Unknown";
                case 1 -> assignment.quizId() != null ? "Quiz" : "Group";
                case 2 -> dueDisplay(assignment);
                case 3 -> {
                    boolean archived = assignment.quizId() != null
                            && assignment.quizExpiresAt() != null
                            && Expiry.isExpired(Instant.parse(assignment.quizExpiresAt()));
                    if (archived && assignment.isOptional()) yield "Archived · optional";
                    if (archived) yield "Archived";
                    yield assignment.isOptional() ? "Optional" : "Required";
                }
                default -> throw new IndexOutOfBoundsException(
                        "Unknown assignment column: " + columnIndex);
            };
        }
    }

    private static final class AttemptTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Quiz", "Status", "Score", "Date"};
        private final List<AttemptDao.AttemptListRow> rows;

        AttemptTableModel(List<AttemptDao.AttemptListRow> rows) {
            this.rows = List.copyOf(rows);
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

    /** Desktop section heading with an optional secondary action. */
    private JPanel sectionHeader(String title, String linkLabel, Runnable action) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(Tasks.heading(title, 13f), BorderLayout.WEST);
        if (action != null) {
            JButton link = Tasks.linkLike(linkLabel, action);
            link.setFont(link.getFont().deriveFont(11.5f));
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            wrap.setOpaque(false);
            wrap.add(link);
            p.add(wrap, BorderLayout.EAST);
        }
        return p;
    }
}
