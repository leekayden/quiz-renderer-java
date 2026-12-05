package com.kayde.quizrenderer.ui.components;

import javax.swing.table.TableCellRenderer;
import java.util.function.Function;

/**
 * Column specification for {@link TableView}.
 *
 * <p>A column declares its header, its preferred width, the value type (used
 * by the row sorter) and how to read the value from a row. The renderer is
 * optional; text columns get the shared "—" fallback.
 */
public final class Columns {

    private Columns() {
    }

    public record Column<T>(String header, int width, Class<?> type,
                            Function<T, Object> value, TableCellRenderer renderer) {

        public Column<T> withRenderer(TableCellRenderer newRenderer) {
            return new Column<>(header, width, type, value, newRenderer);
        }

        public Column<T> rightAligned() {
            return withRenderer(TableRenderers.right());
        }

        public Column<T> muted() {
            return withRenderer(TableRenderers.muted());
        }
    }

    /** Free text column; nulls render as an em dash. */
    public static <T> Column<T> text(String header, int width, Function<T, String> value) {
        return new Column<>(header, width, String.class, row -> value.apply(row),
                TableRenderers.text());
    }

    /** Numeric column (sortable as a number, right aligned). */
    public static <T> Column<T> number(String header, int width,
                                       Function<T, ? extends Number> value) {
        return new Column<>(header, width, Number.class, row -> value.apply(row),
                TableRenderers.right());
    }

    /** Any other value type, e.g. {@code Instant}, with a format function. */
    public static <T> Column<T> of(String header, int width, Class<?> type,
                                   Function<T, Object> value, TableCellRenderer renderer) {
        return new Column<>(header, width, type, value, renderer);
    }

    /** Text column rendered in the muted colour (metadata, descriptions). */
    public static <T> Column<T> mutedText(String header, int width, Function<T, String> value) {
        return new Column<>(header, width, String.class, row -> value.apply(row),
                TableRenderers.muted());
    }
}
