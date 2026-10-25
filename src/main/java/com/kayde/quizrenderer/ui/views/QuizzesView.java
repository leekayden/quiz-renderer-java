package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;

/**
 * Quizzes browsing view — status tabs, search, subject filter, pagination and
 * the card grid. Populated in Phase 5.
 */
public class QuizzesView extends JPanel implements MainFrame.Refreshable {

    private final MainFrame frame;
    private final AppContext ctx;

    public QuizzesView(MainFrame frame, AppContext ctx) {
        this.frame = frame;
        this.ctx = ctx;
        setLayout(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        add(new JLabel("Quizzes view — populated in Phase 5"));
    }

    @Override
    public void refresh() {
        // Reload happens here once the DAO layer lands (Phase 5).
    }
}
