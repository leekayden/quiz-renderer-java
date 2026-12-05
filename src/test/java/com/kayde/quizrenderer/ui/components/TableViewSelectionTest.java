package com.kayde.quizrenderer.ui.components;

import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A reload must not cost the reader their place. Every filter change — and the
 * Escape key in the search box — goes through {@code setRows}, which used to
 * clear the selection unconditionally.
 */
class TableViewSelectionTest {

    private record Row(String name) {
    }

    private static TableView<Row> table() {
        return TableView.of("Selection table", Columns.text("Name", 200, Row::name));
    }

    @Test
    void reloadingKeepsTheSelectedRow() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setRows(List.of(new Row("Alpha"), new Row("Beta")));
            table.table().setRowSelectionInterval(1, 1);
            table.setRows(List.of(new Row("Alpha"), new Row("Beta"), new Row("Gamma")));
            ref.set(table);
        });

        assertThat(ref.get().selected()).isEqualTo(new Row("Beta"));
        assertThat(ref.get().selectedCount()).isEqualTo(1);
    }

    @Test
    void reloadingDropsTheSelectionWhenTheRowIsGone() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setRows(List.of(new Row("Alpha"), new Row("Beta")));
            table.table().setRowSelectionInterval(1, 1);
            table.setRows(List.of(new Row("Alpha")));
            ref.set(table);
        });

        assertThat(ref.get().selected()).isNull();
    }

    @Test
    void aLoadingMessageKeepsRowsThatAreAlreadyOnScreen() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setRows(List.of(new Row("Alpha")));
            table.setLoading("Loading…");
            ref.set(table);
        });

        assertThat(ref.get().hasRows()).isTrue();
        assertThat(ref.get().model().rowAt(0)).isEqualTo(new Row("Alpha"));
    }

    @Test
    void aLoadingMessageFillsTheEmptyState() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table();
            table.setEmptyText("No quizzes match these filters.");
            table.setRows(List.of());
            table.setLoading("Loading quizzes…");
            ref.set(table);
        });

        assertThat(ref.get().hasRows()).isFalse();
        assertThat(ref.get().emptyText()).isEqualTo("Loading quizzes…");
    }

    @Test
    void multiSelectAllowsSelectingMultipleRowsAndEscapeClearsAll() throws Exception {
        AtomicReference<TableView<Row>> ref = new AtomicReference<>();
        AtomicReference<javax.swing.JButton> openBtn = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            TableView<Row> table = table().multiSelect();
            openBtn.set(table.openButton("Open"));
            table.setRows(List.of(new Row("Alpha"), new Row("Beta"), new Row("Gamma")));
            table.table().setRowSelectionInterval(0, 1);
            ref.set(table);
        });

        assertThat(ref.get().selectedRows()).containsExactly(new Row("Alpha"), new Row("Beta"));
        assertThat(ref.get().selectedCount()).isEqualTo(2);
        // Open button requires a single selected row.
        assertThat(openBtn.get().isEnabled()).isFalse();

        // Reload keeps all still-present selected rows.
        SwingUtilities.invokeAndWait(() ->
                ref.get().setRows(List.of(new Row("Beta"), new Row("Gamma"), new Row("Delta"))));
        assertThat(ref.get().selectedRows()).containsExactly(new Row("Beta"));
        assertThat(openBtn.get().isEnabled()).isTrue();

        // Escape clears all selections.
        SwingUtilities.invokeAndWait(() -> {
            javax.swing.JTable jTable = ref.get().table();
            jTable.setRowSelectionInterval(0, 1);
            jTable.getActionMap()
                    .get("quizRenderer.clearSelection")
                    .actionPerformed(new java.awt.event.ActionEvent(
                            jTable, java.awt.event.ActionEvent.ACTION_PERFORMED, ""));
        });
        assertThat(ref.get().selectedRows()).isEmpty();
        assertThat(ref.get().selectedCount()).isZero();
        assertThat(openBtn.get().isEnabled()).isFalse();
    }
}
