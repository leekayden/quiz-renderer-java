package com.kayde.quizrenderer.ui.components;

import org.junit.jupiter.api.Test;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Behaviour of the shared table component: rows, empty state, activation. */
class TableViewTest {

    private record Row(String name, int count) {
    }

    private static TableView<Row> table() {
        return TableView.of("Test table",
                Columns.text("Name", 200, Row::name),
                Columns.number("Count", 80, Row::count));
    }

    @Test
    void showsRowsAndReportsSelection() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        List<Row> selections = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.onSelection(row -> {
                if (row != null) {
                    selections.add(row);
                }
            });
            table.setRows(List.of(new Row("Alpha", 1), new Row("Beta", 2)));
            ref.set(table);
        });

        TableView<Row> table = ref.get();
        assertThat(table.model().getRowCount()).isEqualTo(2);
        assertThat(table.hasRows()).isTrue();
        assertThat(table.model().getColumnName(1)).isEqualTo("Count");
        assertThat(table.model().getColumnClass(1)).isEqualTo(Number.class);

        SwingUtilities.invokeAndWait(() -> table.table().setRowSelectionInterval(1, 1));
        assertThat(table.selected()).isEqualTo(new Row("Beta", 2));
        assertThat(selections).containsExactly(new Row("Beta", 2));
        assertThat(table.selectedCount()).isEqualTo(1);
    }

    @Test
    void emptyRowsShowTheEmptyStateAndClearSelection() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setEmptyText("Nothing here.");
            table.setRows(List.of(new Row("Alpha", 1)));
            table.setRows(List.of());
            ref.set(table);
        });

        TableView<Row> table = ref.get();
        assertThat(table.hasRows()).isFalse();
        assertThat(table.selected()).isNull();
    }

    @Test
    void enterKeyActivatesTheSelectedRow() throws Exception {
        List<Row> activated = new ArrayList<>();
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.onActivate(activated::add);
            table.setRows(List.of(new Row("Alpha", 1), new Row("Beta", 2)));
            table.table().setRowSelectionInterval(0, 0);
            ref.set(table);
        });

        SwingUtilities.invokeAndWait(() -> {
            JTable swingTable = ref.get().table();
            swingTable.getActionMap()
                    .get("quizRenderer.activateRow")
                    .actionPerformed(new ActionEvent(swingTable, ActionEvent.ACTION_PERFORMED, ""));
        });

        assertThat(activated).containsExactly(new Row("Alpha", 1));
        assertThat(ref.get().table()
                .getInputMap(JTable.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0)))
                .isEqualTo("quizRenderer.activateRow");
    }

    @Test
    void openButtonFollowsTheSelection() throws Exception {
        AtomicReference<javax.swing.JButton> button = new AtomicReference<>();
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setRows(List.of(new Row("Alpha", 1)));
            button.set(table.openButton("Open"));
            ref.set(table);
        });

        assertThat(button.get().isEnabled()).isFalse();
        SwingUtilities.invokeAndWait(() -> ref.get().table().setRowSelectionInterval(0, 0));
        assertThat(button.get().isEnabled()).isTrue();
        assertThat(button.get().getText()).isEqualTo("Open");
    }

    @Test
    void copyActionIsBoundToTheTable() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setRows(List.of(new Row("Alpha", 1)));
            ref.set(table);
        });
        JTable swingTable = ref.get().table();
        assertThat(swingTable.getComponentPopupMenu()).isNotNull();
        assertThat(swingTable.getActionMap().get("quizRenderer.copyRow")).isNotNull();
    }
}
