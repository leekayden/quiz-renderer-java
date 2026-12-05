package com.kayde.quizrenderer.ui.components;

import javax.swing.JPanel;
import javax.swing.Scrollable;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.awt.Rectangle;

/**
 * Panel that tracks its scroll pane's width but keeps its own height.
 *
 * <p>Content inside a {@code JScrollPane} otherwise reports its unwrapped
 * preferred width, which produces horizontal scrollbars and full-width labels
 * in narrow windows. This keeps long text wrapped to the visible width.
 */
public class FillWidthPanel extends JPanel implements Scrollable {

    public FillWidthPanel(LayoutManager layout) {
        super(layout);
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 120;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
