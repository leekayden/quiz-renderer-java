package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Columns.Column;
import com.kayde.quizrenderer.ui.theme.Palette;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A sortable, single-selection table with an empty state, double-click/Enter
 * activation and a copy action â€” the table every screen in this app uses.
 *
 * <p>Before this class each view repeated the same twenty lines of table
 * configuration, its own empty-state card and its own Enter/double-click
 * plumbing. Those behaviours now live here, so they cannot drift apart.
 */
public final class TableView<T> extends JPanel {

    private static final String CARD_TABLE = "table";
    private static final String CARD_EMPTY = "empty";

    private final ListTableModel<T> model;
    private final JTable table;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel deck = new JPanel(cardLayout);
    private final JLabel emptyLabel = Labels.muted("");
    private final JPanel emptyPanel = new JPanel(new BorderLayout());
    private JComponent emptyAction;

    private Consumer<T> onActivate;
    private final List<Consumer<T>> selectionListeners = new ArrayList<>();
    private final List<Consumer<List<T>>> multiSelectionListeners = new ArrayList<>();

    private TableView(List<Column<T>> columns, String accessibleName) {
        super(new BorderLayout());
        setOpaque(false);

        model = new ListTableModel<>(columns);
        table = new HoverTable(model);
        configureTable(accessibleName);
        configureColumns(columns);
        installActivation();
        installEscapeClear();
        installCopyAction();

        // The table fills the viewport so its empty area keeps the striped
        // background instead of showing through the page.
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Palette.border()));
        scroll.getVerticalScrollBar().setUnitIncrement(18);

        emptyLabel.setHorizontalAlignment(SwingConstants.CENTER);
        emptyPanel.add(emptyLabel, BorderLayout.CENTER);
        emptyPanel.setBorder(BorderFactory.createLineBorder(Palette.border()));

        deck.add(scroll, CARD_TABLE);
        deck.add(emptyPanel, CARD_EMPTY);
        add(deck, BorderLayout.CENTER);

        cardLayout.show(deck, CARD_EMPTY);
    }

    @SafeVarargs
    public static <T> TableView<T> of(Column<T>... columns) {
        return new TableView<>(listOf(columns), null);
    }

    @SafeVarargs
    public static <T> TableView<T> of(String accessibleName, Column<T>... columns) {
        return new TableView<>(listOf(columns), accessibleName);
    }

    private static <T> List<Column<T>> listOf(Column<T>[] columns) {
        List<Column<T>> list = new ArrayList<>();
        for (Column<T> column : columns) {
            list.add(column);
        }
        return list;
    }

    public static <T> TableView<T> of(List<Column<T>> columns, String accessibleName) {
        return new TableView<>(columns, accessibleName);
    }

    private void configureTable(String accessibleName) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowSelectionAllowed(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        table.getTableHeader().setReorderingAllowed(false);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        if (accessibleName != null) {
            table.getAccessibleContext().setAccessibleName(accessibleName);
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                fireSelection();
            }
        });
    }

    private void configureColumns(List<Column<T>> columns) {
        for (int i = 0; i < columns.size(); i++) {
            Column<T> spec = columns.get(i);
            TableColumn column = table.getColumnModel().getColumn(i);
            column.setPreferredWidth(spec.width());
            column.setMinWidth(Math.min(48, spec.width()));
            if (spec.renderer() != null) {
                column.setCellRenderer(spec.renderer());
            }
        }
        alignNumericHeaders();
    }

    /** Header titles: centred in their column, with padding at both ends. */
    private void alignNumericHeaders() {
        JTableHeader header = table.getTableHeader();
        TableCellRenderer base = header.getDefaultRenderer();
        header.setDefaultRenderer((source, value, selected, focus, row, column) -> {
            java.awt.Component component = base.getTableCellRendererComponent(
                    source, value, selected, focus, row, column);
            if (component instanceof JLabel label) {
                // Header titles need their own breathing room: a right-aligned
                // title and the next column's left-aligned one otherwise touch.
                label.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
                // Centred titles, as in the desktop clients this app sits
                // beside: a right-aligned title collides with its neighbour,
                // and the cells below carry the alignment instead.
                label.setHorizontalAlignment(SwingConstants.CENTER);
            }
            return component;
        });
    }

    private void installActivation() {
        String key = "quizRenderer.activateRow";
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), key);
        table.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                activateSelected();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    activateSelected();
                }
            }
        });
    }

    private void installEscapeClear() {
        String key = "quizRenderer.clearSelection";
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), key);
        table.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                clearSelection();
            }
        });
    }

    private void installCopyAction() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem copy = new JMenuItem(I18n.tr("table.copyRow"));
        copy.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C,
                java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        copy.addActionListener(e -> copySelection());
        menu.add(copy);
        table.setComponentPopupMenu(menu);

        String key = "quizRenderer.copyRow";
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_C,
                        java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()), key);
        table.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                copySelection();
            }
        });
    }

    /** Enables multi-row selection (Ctrl+click / Shift+click). */
    public TableView<T> multiSelect() {
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        return this;
    }

    /** Called on Enter, double-click, or {@link #activateSelected()}. */
    public TableView<T> onActivate(Consumer<T> action) {
        this.onActivate = action;
        return this;
    }

    /** Called whenever the selection changes; receives null when cleared. */
    public TableView<T> onSelection(Consumer<T> action) {
        if (action != null) {
            selectionListeners.add(action);
        }
        return this;
    }

    /** Called whenever the selection changes with all currently selected rows. */
    public TableView<T> onMultiSelection(Consumer<List<T>> action) {
        if (action != null) {
            multiSelectionListeners.add(action);
        }
        return this;
    }

    public void activateSelected() {
        if (table.getSelectedRowCount() != 1) {
            return;
        }
        T row = selected();
        if (row != null && onActivate != null) {
            onActivate.accept(row);
        }
    }

    public void clearSelection() {
        table.clearSelection();
    }

    public T selected() {
        int index = table.getSelectedRow();
        return index < 0 ? null : model.rowAt(table.convertRowIndexToModel(index));
    }

    public List<T> selectedRows() {
        int[] indices = table.getSelectedRows();
        List<T> selected = new ArrayList<>(indices.length);
        for (int viewRow : indices) {
            if (viewRow >= 0) {
                selected.add(model.rowAt(table.convertRowIndexToModel(viewRow)));
            }
        }
        return List.copyOf(selected);
    }

    public int selectedCount() {
        return table.getSelectedRowCount();
    }

    public void setRows(List<T> rows) {
        List<T> previous = selectedRows();
        model.setRows(rows);
        table.clearSelection();
        if (rows.isEmpty()) {
            cardLayout.show(deck, CARD_EMPTY);
        } else {
            cardLayout.show(deck, CARD_TABLE);
            reselect(previous);
        }
        fireSelection();
    }

    /**
     * Keeps the reader's place across a reload: rows that are still in the list
     * stay selected.
     */
    private void reselect(List<T> previous) {
        if (previous == null || previous.isEmpty()) {
            return;
        }
        List<T> rows = model.rows();
        for (int modelRow = 0; modelRow < rows.size(); modelRow++) {
            if (previous.contains(rows.get(modelRow))) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    table.addRowSelectionInterval(viewRow, viewRow);
                }
            }
        }
    }

    /**
     * Marks the table as still fetching: the message shows in place of rows,
     * and rows already on screen stay put so a filter change does not flash an
     * empty list.
     */
    public void setLoading(String message) {
        setEmptyText(message);
        if (!hasRows()) {
            cardLayout.show(deck, CARD_EMPTY);
        }
    }

    /** Clears the table and shows {@code message} in place of the rows. */
    public void setMessage(String message) {
        setEmptyText(message);
        setRows(List.of());
    }

    public void setEmptyText(String message) {
        emptyLabel.setText(message == null ? "" : message);
        rebuildEmptyPanel();
    }

    /** Exposed for tests: the line shown when the table has no rows. */
    public String emptyText() {
        return emptyLabel.getText();
    }

    /** Optional button under the empty-state text ("New quiz"); null removes it. */
    public TableView<T> setEmptyAction(String label, Runnable action) {
        this.emptyAction = label == null || action == null
                ? null : Buttons.secondary(label, action);
        rebuildEmptyPanel();
        return this;
    }

    private void rebuildEmptyPanel() {
        emptyPanel.removeAll();
        JPanel stack = new JPanel();
        stack.setLayout(new javax.swing.BoxLayout(stack, javax.swing.BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        emptyLabel.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
        stack.add(javax.swing.Box.createVerticalGlue());
        stack.add(emptyLabel);
        if (emptyAction != null) {
            emptyAction.setAlignmentX(java.awt.Component.CENTER_ALIGNMENT);
            stack.add(javax.swing.Box.createVerticalStrut(UiMetrics.CONTROL_GAP));
            stack.add(emptyAction);
        }
        stack.add(javax.swing.Box.createVerticalGlue());
        emptyPanel.add(stack, BorderLayout.CENTER);
        emptyPanel.revalidate();
        emptyPanel.repaint();
    }

    /** Standard "Open …" button bound to single-row selection and activation. */
    public javax.swing.JButton openButton(String label) {
        javax.swing.JButton button = Buttons.secondary(label, this::activateSelected);
        button.setEnabled(false);
        onMultiSelection(rows -> button.setEnabled(rows.size() == 1));
        return button;
    }

    /** True while the table shows rows (not the empty state). */
    public boolean hasRows() {
        return model.getRowCount() > 0;
    }

    public JTable table() {
        return table;
    }

    public ListTableModel<T> model() {
        return model;
    }

    private void fireSelection() {
        T single = table.getSelectedRowCount() == 1 ? selected() : null;
        for (Consumer<T> listener : selectionListeners) {
            listener.accept(single);
        }
        if (!multiSelectionListeners.isEmpty()) {
            List<T> selected = selectedRows();
            for (Consumer<List<T>> listener : multiSelectionListeners) {
                listener.accept(selected);
            }
        }
    }

    private void copySelection() {
        int[] selectedViewRows = table.getSelectedRows();
        if (selectedViewRows.length == 0) {
            return;
        }
        List<String> lines = new ArrayList<>(selectedViewRows.length);
        for (int viewRow : selectedViewRows) {
            int modelRow = table.convertRowIndexToModel(viewRow);
            List<String> cells = new ArrayList<>();
            for (int column = 0; column < model.getColumnCount(); column++) {
                Object value = model.getValueAt(modelRow, column);
                cells.add(value == null ? "" : String.valueOf(value));
            }
            lines.add(String.join("\t", cells));
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(String.join("\n", lines)), null);
        } catch (IllegalStateException ignored) {
            // Clipboard unavailable (another process holds it); nothing to do.
        }
    }

    /** Table model over a fixed column list; rows are plain objects. */
    public static final class ListTableModel<T> extends AbstractTableModel {

        private final List<Column<T>> columns;
        private List<T> rows = List.of();

        private ListTableModel(List<Column<T>> columns) {
            this.columns = List.copyOf(columns);
        }

        public void setRows(List<T> newRows) {
            this.rows = List.copyOf(newRows);
            fireTableDataChanged();
        }

        public T rowAt(int row) {
            return rows.get(row);
        }

        public List<T> rows() {
            return rows;
        }

        public List<Column<T>> columns() {
            return columns;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.size();
        }

        @Override
        public String getColumnName(int column) {
            return columns.get(column).header();
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return columns.get(column).type();
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }

        @Override
        public Object getValueAt(int row, int column) {
            return columns.get(column).value().apply(rows.get(row));
        }
    }

    /**
     * A table that washes the row under the pointer. FlatLaf paints selection
     * and hover only for buttons and lists, so tables get it here: one light
     * tint, drawn under the cells, never over the selection.
     */
    private static final class HoverTable extends JTable {

        private int hoverRow = -1;

        HoverTable(javax.swing.table.TableModel model) {
            super(model);
            addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                @Override
                public void mouseMoved(java.awt.event.MouseEvent e) {
                    int row = rowAtPoint(e.getPoint());
                    if (row != hoverRow) {
                        hoverRow = row;
                        repaint();
                    }
                }
            });
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseExited(java.awt.event.MouseEvent e) {
                    if (hoverRow != -1) {
                        hoverRow = -1;
                        repaint();
                    }
                }
            });
        }

        @Override
        public java.awt.Component prepareRenderer(javax.swing.table.TableCellRenderer renderer,
                                                  int row, int column) {
            java.awt.Component component = super.prepareRenderer(renderer, row, column);
            if (row == hoverRow && !isRowSelected(row) && component instanceof javax.swing.JComponent c) {
                c.setOpaque(true);
                c.setBackground(com.kayde.quizrenderer.ui.theme.Palette.hover());
            }
            return component;
        }
    }
}
