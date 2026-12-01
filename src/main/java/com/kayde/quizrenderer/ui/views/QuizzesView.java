package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.LookupDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.ui.AppContext;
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
import java.util.List;

/** Desktop quiz library with native table navigation, filtering, and paging. */
public class QuizzesView extends JPanel implements MainFrame.Refreshable {

    private static final int PAGE_SIZE = 20;

    private final MainFrame frame;
    private final AppContext ctx;
    private final QuizDao quizDao = new QuizDao();
    private final LookupDao lookupDao = new LookupDao();
    private final QuizTableModel tableModel = new QuizTableModel();
    private final JTable quizTable = new JTable(tableModel);
    private final JComboBox<StatusOption> statusCombo = new JComboBox<>();
    private final JTextField searchField = new JTextField(22);
    private final JComboBox<SubjectItem> subjectCombo = new JComboBox<>();
    private final JLabel subtitle = Tasks.muted(" ");
    private final JLabel emptyState = Tasks.muted(" ");
    private final JPanel resultsPanel = new JPanel(new CardLayout());
    private final CardLayout resultsCards = (CardLayout) resultsPanel.getLayout();
    private final JPanel pager = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
    private final JButton openButton = new JButton("Open quiz");

    private QuizDao.Status status = QuizDao.Status.ACTIVE;
    private int page = 1;
    private long total;
    private String pendingSubjectId;
    private String pendingGroupId;
    private boolean updatingStatusOptions;

    private record SubjectItem(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record StatusOption(QuizDao.Status status, long count) {
        @Override
        public String toString() {
            String label = status.name().charAt(0)
                    + status.name().substring(1).toLowerCase();
            return label + " (" + count + ")";
        }
    }

    public QuizzesView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
        buildUi();
    }

    /** Navigation hook: open the quizzes view pre-filtered. */
    public void presetFilter(String subjectId, String groupId) {
        pendingSubjectId = subjectId;
        pendingGroupId = groupId;
        page = 1;
    }

    private void buildUi() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setOpaque(false);
        JPanel heading = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        heading.setOpaque(false);
        heading.add(Tasks.heading("Quiz library", 20f), "growx");
        heading.add(subtitle, "growx");
        header.add(heading, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, UiMetrics.CONTROL_GAP, 0));
        actions.setOpaque(false);
        openButton.setEnabled(false);
        openButton.addActionListener(e -> openSelected());
        actions.add(openButton);
        JButton newQuiz = new JButton("New quiz");
        newQuiz.setEnabled(ctx.isLoggedIn());
        newQuiz.setToolTipText(ctx.isLoggedIn()
                ? "Create a quiz" : "Sign in to create a quiz");
        newQuiz.addActionListener(e ->
                QuizEditorDialog.openNew(frame, ctx, id -> frame.openQuizDetail(id)));
        actions.add(newQuiz);
        header.add(actions, BorderLayout.EAST);

        JToolBar filters = new JToolBar();
        filters.setFloatable(false);
        filters.setRollover(true);
        filters.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0,
                        UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(5, 0, 7, 0)));

        for (QuizDao.Status option : QuizDao.Status.values()) {
            statusCombo.addItem(new StatusOption(option, 0));
        }
        statusCombo.setSelectedIndex(0);
        statusCombo.getAccessibleContext().setAccessibleName("Quiz status filter");
        statusCombo.addActionListener(e -> {
            StatusOption selected = (StatusOption) statusCombo.getSelectedItem();
            if (selected == null || updatingStatusOptions || selected.status() == status) return;
            status = selected.status();
            page = 1;
            reload();
        });

        filters.add(new JLabel("Status"));
        filters.add(Box.createHorizontalStrut(6));
        filters.add(statusCombo);
        filters.addSeparator();
        searchField.getAccessibleContext().setAccessibleName("Search quiz titles");
        searchField.putClientProperty("JTextField.placeholder", "Search quiz titles");
        searchField.setToolTipText("Enter a title or part of a title");
        searchField.addActionListener(e -> applyFilters());
        filters.add(searchField);
        filters.add(Box.createHorizontalStrut(6));

        subjectCombo.addItem(new SubjectItem("", "All subjects"));
        subjectCombo.getAccessibleContext().setAccessibleName("Filter by subject");
        filters.add(subjectCombo);
        JButton apply = new JButton("Apply");
        apply.addActionListener(e -> applyFilters());
        filters.add(apply);
        JButton clear = new JButton("Clear");
        clear.addActionListener(e -> {
            searchField.setText("");
            subjectCombo.setSelectedIndex(0);
            pendingSubjectId = null;
            pendingGroupId = null;
            page = 1;
            reload();
        });
        filters.add(clear);

        quizTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        quizTable.setAutoCreateRowSorter(true);
        quizTable.setFillsViewportHeight(true);
        quizTable.setRowHeight(Math.max(28, quizTable.getRowHeight()));
        quizTable.getAccessibleContext().setAccessibleName("Quiz library results");
        quizTable.getAccessibleContext().setAccessibleDescription(
                "Select a quiz and press Enter or activate Open quiz to view it.");
        quizTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                openButton.setEnabled(quizTable.getSelectedRow() >= 0);
            }
        });
        quizTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    openSelected();
                }
            }
        });
        quizTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ENTER"), "openSelectedQuiz");
        quizTable.getActionMap().put("openSelectedQuiz", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                openSelected();
            }
        });
        configureColumns();

        JScrollPane tableScroll = new JScrollPane(quizTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        emptyState.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel emptyPanel = new JPanel(new BorderLayout());
        emptyPanel.add(emptyState, BorderLayout.CENTER);
        resultsPanel.add(tableScroll, "table");
        resultsPanel.add(emptyPanel, "empty");

        add(header, "growx");
        add(filters, "growx");
        add(resultsPanel, "grow, pushy, gaptop " + UiMetrics.SECTION_GAP);
        add(pager, "growx, gaptop " + UiMetrics.CONTROL_GAP);
    }

    private void configureColumns() {
        quizTable.getColumnModel().getColumn(0).setPreferredWidth(380);
        quizTable.getColumnModel().getColumn(1).setPreferredWidth(150);
        quizTable.getColumnModel().getColumn(2).setPreferredWidth(90);
        quizTable.getColumnModel().getColumn(3).setPreferredWidth(120);
        quizTable.getColumnModel().getColumn(4).setPreferredWidth(140);
        quizTable.getColumnModel().getColumn(5).setPreferredWidth(120);

        DefaultTableCellRenderer numberRenderer = new DefaultTableCellRenderer();
        numberRenderer.setHorizontalAlignment(SwingConstants.RIGHT);
        quizTable.getColumnModel().getColumn(2).setCellRenderer(numberRenderer);
    }

    @Override
    public void refresh() {
        loadSubjects();
        reload();
    }

    private void loadSubjects() {
        Tasks.run("Subjects", lookupDao::subjects, subjects -> {
            subjectCombo.removeAllItems();
            subjectCombo.addItem(new SubjectItem("", "All subjects"));
            int pendingIndex = -1;
            for (LookupDao.SubjectRow subject : subjects) {
                subjectCombo.addItem(new SubjectItem(subject.id(),
                        subject.name() + " (" + subject.quizCount() + ")"));
                if (subject.id().equals(pendingSubjectId)) {
                    pendingIndex = subjectCombo.getItemCount() - 1;
                }
            }
            if (pendingIndex >= 0) {
                subjectCombo.setSelectedIndex(pendingIndex);
                reload();
            }
        }, err -> subtitle.setText("Could not load subjects: " + err.getMessage()));
    }

    private void applyFilters() {
        SubjectItem selected = (SubjectItem) subjectCombo.getSelectedItem();
        pendingSubjectId = selected == null || selected.id().isBlank() ? null : selected.id();
        page = 1;
        reload();
    }

    private void reload() {
        SubjectItem selected = (SubjectItem) subjectCombo.getSelectedItem();
        String subjectId = selected == null ? null : selected.id();
        if ((subjectId == null || subjectId.isBlank()) && pendingSubjectId != null) {
            subjectId = pendingSubjectId;
        }
        final String subjectFilter = subjectId == null || subjectId.isBlank() ? null : subjectId;
        String searchText = searchField.getText().trim();
        final String searchFilter = searchText.isEmpty() ? null : searchText;
        final String groupFilter = pendingGroupId;
        final QuizDao.Status statusFilter = status;
        boolean guest = !ctx.isLoggedIn();
        QuizDao.Filters filters = new QuizDao.Filters(
                subjectFilter,
                groupFilter,
                searchFilter,
                statusFilter,
                page,
                PAGE_SIZE,
                guest);

        subtitle.setText("Loading quizzes…");
        Tasks.run("Quizzes", () -> {
            QuizDao.Page result = quizDao.page(filters);
            QuizDao.Counts counts = quizDao.counts(subjectFilter, groupFilter, searchFilter, guest);
            return new Object[]{result, counts};
        }, data -> {
            QuizDao.Page result = (QuizDao.Page) data[0];
            QuizDao.Counts counts = (QuizDao.Counts) data[1];
            total = result.total();
            render(result.rows(), counts);
        }, err -> showEmpty("Could not load quizzes: " + err.getMessage(), true));
    }

    private void render(List<QuizDao.QuizRow> rows, QuizDao.Counts counts) {
        updateStatusOptions(counts);
        subtitle.setText(total + (total == 1 ? " quiz" : " quizzes")
                + " · " + counts.active() + " active · " + counts.archived() + " archived");
        tableModel.setRows(rows);

        if (rows.isEmpty()) {
            String message = switch (status) {
                case ARCHIVED -> "No archived quizzes.";
                case EXTERNAL -> "No external quizzes have been added.";
                default -> "No quizzes match these filters.";
            };
            showEmpty(message, false);
        } else {
            resultsCards.show(resultsPanel, "table");
        }

        renderPager();
        openButton.setEnabled(false);
        quizTable.clearSelection();
    }

    private void updateStatusOptions(QuizDao.Counts counts) {
        updatingStatusOptions = true;
        statusCombo.removeAllItems();
        statusCombo.addItem(new StatusOption(QuizDao.Status.ACTIVE, counts.active()));
        statusCombo.addItem(new StatusOption(QuizDao.Status.ARCHIVED, counts.archived()));
        statusCombo.addItem(new StatusOption(QuizDao.Status.EXTERNAL, counts.external()));
        for (int i = 0; i < statusCombo.getItemCount(); i++) {
            if (statusCombo.getItemAt(i).status() == status) {
                statusCombo.setSelectedIndex(i);
                break;
            }
        }
        updatingStatusOptions = false;
    }

    private void showEmpty(String message, boolean error) {
        tableModel.setRows(List.of());
        emptyState.setText(message);
        emptyState.setForeground(error ? ThemeManager.danger() : ThemeManager.mutedFg());
        resultsCards.show(resultsPanel, "empty");
        pager.removeAll();
        pager.revalidate();
        pager.repaint();
    }

    private void renderPager() {
        pager.removeAll();
        int totalPages = (int) Math.ceil(total / (double) PAGE_SIZE);
        if (totalPages > 1) {
            JButton previous = new JButton("Previous");
            previous.setEnabled(page > 1);
            previous.addActionListener(e -> {
                page--;
                reload();
            });
            pager.add(previous);
            pager.add(new JLabel("Page " + page + " of " + totalPages));
            JButton next = new JButton("Next");
            next.setEnabled(page < totalPages);
            next.addActionListener(e -> {
                page++;
                reload();
            });
            pager.add(next);
        }
        pager.revalidate();
        pager.repaint();
    }

    private void openSelected() {
        int selectedRow = quizTable.getSelectedRow();
        if (selectedRow < 0) return;
        int modelRow = quizTable.convertRowIndexToModel(selectedRow);
        frame.openQuizDetail(tableModel.rowAt(modelRow).id());
    }

    private static final class QuizTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Quiz", "Subject", "Questions", "Feedback", "Expiry", "Access"
        };
        private List<QuizDao.QuizRow> rows = List.of();

        void setRows(List<QuizDao.QuizRow> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        QuizDao.QuizRow rowAt(int row) {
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
            return column == 2 ? Integer.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            QuizDao.QuizRow quiz = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> quiz.title();
                case 1 -> quiz.subjectName() == null ? "—" : quiz.subjectName();
                case 2 -> quiz.questionCount();
                case 3 -> quiz.feedbackMode() == null
                        ? "—" : quiz.feedbackMode().toLowerCase();
                case 4 -> quiz.expiresAt() == null ? "—"
                        : (Expiry.isExpired(quiz.expiresAt()) ? "Expired · " : "")
                        + Expiry.formatDate(quiz.expiresAt());
                case 5 -> quiz.accessCode() != null ? "Code required"
                        : quiz.isPublic() ? "Public" : "Private";
                default -> throw new IndexOutOfBoundsException("Unknown quiz column: " + columnIndex);
            };
        }
    }
}
