package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import java.awt.Component;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;

/**
 * Table cell renderers with one rule: a row without a value says so ("—")
 * instead of showing an empty cell that looks like a rendering bug.
 */
public final class TableRenderers {

    /** Turns a value into the string shown in the cell. */
    @FunctionalInterface
    public interface Format {
        String format(Object value);
    }

    private static final String NONE = "—";

    private TableRenderers() {
    }

    public static TableCellRenderer text() {
        return formatted(value -> {
            if (value == null) return NONE;
            String text = String.valueOf(value);
            return text.isBlank() ? NONE : text;
        }, SwingConstants.LEFT);
    }

    public static TableCellRenderer muted() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                setText(value == null || String.valueOf(value).isBlank()
                        ? NONE : String.valueOf(value));
                if (!selected) setForeground(Palette.mutedText());
                return this;
            }
        };
    }

    public static TableCellRenderer right() {
        return formatted(value -> value == null ? NONE : String.valueOf(value),
                SwingConstants.RIGHT);
    }

    public static TableCellRenderer mono() {
        return formatted(value -> value == null ? NONE : String.valueOf(value),
                SwingConstants.LEFT, Typography.mono());
    }

    /** Cell painted in a semantic colour, aligned left (dates, statuses). */
    public static TableCellRenderer colored(Format format, Function<Object, java.awt.Color> color) {
        return colored(format, color, SwingConstants.LEFT);
    }

    /** Right-aligned cell painted in a semantic colour (scores). */
    public static TableCellRenderer semantic(Format format, Function<Object, java.awt.Color> color) {
        return colored(format, color, SwingConstants.RIGHT);
    }

    private static TableCellRenderer colored(Format format, Function<Object, java.awt.Color> color,
                                             int alignment) {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                setHorizontalAlignment(alignment);
                setText(value == null ? NONE : format.format(value));
                if (!selected && value != null) setForeground(color.apply(value));
                return this;
            }
        };
    }

    /** Dates in the user's locale zone; nulls render as an em dash. */
    public static TableCellRenderer date(DateTimeFormatter formatter) {
        return formatted(value -> value instanceof Instant instant
                        ? formatter.format(instant.atZone(ZoneId.systemDefault()))
                        : NONE,
                SwingConstants.LEFT);
    }

    public static TableCellRenderer formatted(Format format, int alignment) {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                setHorizontalAlignment(alignment);
                setText(value == null ? NONE : format.format(value));
                return this;
            }
        };
    }

    /** Version of {@link #formatted} that also applies a font. */
    public static TableCellRenderer formatted(Format format, int alignment, java.awt.Font font) {
        TableCellRenderer base = formatted(format, alignment);
        return new TableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean selected, boolean focus,
                                                           int row, int column) {
                Component component = base.getTableCellRendererComponent(
                        table, value, selected, focus, row, column);
                if (component instanceof JLabel label) label.setFont(font);
                return component;
            }
        };
    }
}
