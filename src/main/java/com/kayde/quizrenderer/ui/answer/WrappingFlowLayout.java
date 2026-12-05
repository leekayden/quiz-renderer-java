package com.kayde.quizrenderer.ui.answer;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * A flow layout that reports the height its wrapped rows need.
 *
 * <p>{@link FlowLayout} moves a component to a new row when the container is
 * too narrow, but it always reports the height of one unwrapped row. In a
 * container that takes its height from its layout, the rows it wrapped were
 * then cut off. This layout measures at the container's width, and when the
 * rows turn out to need other room than the container was given, it asks for
 * that room.
 *
 * <p>Parts sit on the text baseline, and the gaps are zero: a part that needs
 * room around it brings that room as its own border.
 */
final class WrappingFlowLayout extends FlowLayout {

    /**
     * How often the layout may ask for other room at one width. One ask is
     * usually enough; the limit is there so that asking can never go round
     * forever.
     */
    private static final int ASK_LIMIT = 3;

    private int askedWidth = -1;
    private int asks;

    WrappingFlowLayout() {
        super(FlowLayout.LEFT, 0, 0);
        setAlignOnBaseline(true);
    }

    /** The size at the container's width, which is one row before the first layout. */
    @Override
    public Dimension preferredLayoutSize(Container target) {
        Insets insets = target.getInsets();
        return sizeAt(target, target.getWidth() - insets.left - insets.right - getHgap() * 2);
    }

    /**
     * No wider than a bare row. One unwrapped row here would be the least a
     * parent layout may shrink the container to, and the parts would never
     * wrap; the parts can always break onto more rows instead.
     */
    @Override
    public Dimension minimumLayoutSize(Container target) {
        Insets insets = target.getInsets();
        int tallest = 0;
        for (Component part : target.getComponents()) {
            if (part.isVisible()) {
                tallest = Math.max(tallest, part.getPreferredSize().height);
            }
        }
        return new Dimension(insets.left + insets.right, insets.top + insets.bottom + tallest);
    }

    /**
     * A parent layout measures this container before the container has its
     * new width, so the rows it wrapped often need other room than it was
     * given. Then the container asks to be sized again.
     *
     * <p>The request is posted to run after this layout pass. A request made
     * now would not reach past the parent: Swing carries an invalidation up
     * only to a parent that is valid, and the parent is still laying itself
     * out.
     */
    @Override
    public void layoutContainer(Container target) {
        super.layoutContainer(target);
        int bottom = 0;
        for (Component part : target.getComponents()) {
            if (part.isVisible()) {
                bottom = Math.max(bottom, part.getY() + part.getHeight());
            }
        }
        int needed = bottom + target.getInsets().bottom;
        if (needed == target.getHeight()) {
            asks = 0;
        } else if (target.getWidth() != askedWidth) {
            askedWidth = target.getWidth();
            asks = 1;
            SwingUtilities.invokeLater(target::revalidate);
        } else if (asks < ASK_LIMIT) {
            asks++;
            SwingUtilities.invokeLater(target::revalidate);
        }
    }

    /**
     * The size the parts take in the given width, wrapping the way
     * {@link FlowLayout} wraps. A width that is not known yet makes one row.
     */
    private Dimension sizeAt(Container target, int available) {
        Insets insets = target.getInsets();
        int x = 0;
        int rowHeight = 0;
        int width = 0;
        int height = 0;
        for (Component part : target.getComponents()) {
            if (!part.isVisible()) {
                continue;
            }
            Dimension size = part.getPreferredSize();
            if (available > 0 && x > 0 && x + size.width > available) {
                width = Math.max(width, x);
                height += getVgap() + rowHeight;
                x = 0;
                rowHeight = 0;
            }
            x += size.width + getHgap();
            rowHeight = Math.max(rowHeight, size.height);
        }
        width = Math.max(width, x);
        height += rowHeight;
        return new Dimension(insets.left + width + insets.right,
                insets.top + height + insets.bottom);
    }
}
