package com.kayde.quizrenderer.ui.components;

import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.theme.Palette;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.FlowLayout;

/**
 * Layout primitives shared by every screen.
 *
 * <p>They encode the page rhythm the app uses: page inset, single-column page,
 * bordered card, section row, right-aligned action row and a scroll pane whose
 * only chrome is its scrollbar.
 */
public final class Panels {

    private Panels() {
    }

    /** Outer page: fill, 24 px inset, one growing column, rows wrap. */
    public static JPanel page() {
        return new JPanel(new MigLayout(
                "fill, insets " + UiMetrics.PAGE_INSET + ", wrap 1", "[grow]"));
    }

    /** Vertical stack with no padding, for content inside a page or card. */
    public static JPanel column() {
        return new JPanel(new MigLayout("fillx, insets 0, wrap 1", "[grow]"));
    }

    /** Vertical stack with the standard section gap. */
    public static JPanel sections() {
        return new JPanel(new MigLayout("fillx, insets 0, wrap 1, gapy " + UiMetrics.SECTION_GAP,
                "[grow]"));
    }

    /** Bordered card with comfortable padding. */
    public static JPanel card() {
        JPanel panel = new JPanel(new MigLayout("fillx, insets 16, wrap 1", "[grow]"));
        panel.setBorder(BorderFactory.createLineBorder(Palette.border()));
        return panel;
    }

    /** Titled group used in forms and settings pages. */
    public static JPanel group(String title) {
        JPanel panel = new JPanel(new MigLayout("fillx, insets 12, wrap 2", "[][grow]"));
        panel.setBorder(BorderFactory.createTitledBorder(title));
        return panel;
    }

    /** Single hairline across the available width. */
    public static JSeparator separator() {
        JSeparator separator = new JSeparator(SwingConstants.HORIZONTAL);
        separator.setForeground(Palette.divider());
        return separator;
    }

    public static JPanel row(JComponent... components) {
        return row(UiMetrics.CONTROL_GAP, components);
    }

    public static JPanel row(int gap, JComponent... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, gap, 0));
        panel.setOpaque(false);
        for (JComponent component : components) {
            panel.add(component);
        }
        return panel;
    }

    /** Action row pinned to the right edge (dialog footers, card headers). */
    public static JPanel actions(JComponent... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, UiMetrics.CONTROL_GAP, 0));
        panel.setOpaque(false);
        for (JComponent component : components) {
            panel.add(component);
        }
        return panel;
    }

    /** Spacer that absorbs remaining horizontal space. */
    public static JComponent grow() {
        JPanel spacer = new JPanel();
        spacer.setOpaque(false);
        return spacer;
    }

    /** Header block: title, optional description, optional action row on the right. */
    public static JPanel header(String title, String description, JComponent actions) {
        JPanel text = new JPanel(new MigLayout("insets 0, wrap 1", "[grow]"));
        text.setOpaque(false);
        text.add(Labels.title(title), "growx");
        if (description != null && !description.isBlank()) {
            text.add(Labels.description(description), "growx");
        }

        JPanel header = new JPanel(new BorderLayout(UiMetrics.SECTION_GAP, 0));
        header.setOpaque(false);
        header.add(text, BorderLayout.CENTER);
        if (actions != null) {
            header.add(actions, BorderLayout.EAST);
        }
        return header;
    }

    /** Section row: heading on the left, optional secondary action on the right. */
    public static JPanel sectionHeader(String title, JComponent action) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(Labels.heading(title), BorderLayout.WEST);
        if (action != null) {
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            right.setOpaque(false);
            right.add(action);
            header.add(right, BorderLayout.EAST);
        }
        return header;
    }

    /** Content scroll pane: no border, comfortable wheel step. */
    public static JScrollPane scroll(Component view) {
        JScrollPane scroll = new JScrollPane(view);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        return scroll;
    }

    /** Scroll pane for a width-tracking page: never scrolls horizontally. */
    public static JScrollPane pageScroll(Component view) {
        JScrollPane scroll = scroll(view);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return scroll;
    }

    /** Border around free-standing content (tables, trees, preview rows). */
    public static <T extends JComponent> T bordered(T component) {
        component.setBorder(BorderFactory.createLineBorder(Palette.border()));
        return component;
    }

    /** Adds padding inside an existing border. */
    public static void pad(JComponent component, int top, int left, int bottom, int right) {
        component.setBorder(BorderFactory.createCompoundBorder(component.getBorder(),
                BorderFactory.createEmptyBorder(top, left, bottom, right)));
    }

    /** Box spacer for BoxLayout rows. */
    public static Component gap(int width) {
        return Box.createHorizontalStrut(width);
    }

    /** Removes and discards all children, then revalidates. */
    public static void clear(Container container) {
        container.removeAll();
        container.revalidate();
        container.repaint();
    }

    /** Applies the same empty border on every side. */
    public static void padAll(JComponent component, int pad) {
        pad(component, pad, pad, pad, pad);
    }
}
