package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.FillWidthPanel;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.util.List;

/**
 * What the learner reads before the first question: the quiz description and
 * the notes the author wants seen first, with one line of facts and the
 * button that starts the attempt.
 *
 * <p>Stock components at look-and-feel defaults. The notes are one numbered
 * list inside a titled box. The quiz's title is not repeated here; it is the
 * window title.
 */
final class CoverPanel extends FillWidthPanel {

    private final JButton start = new JButton(I18n.tr("quizzes.detail.start"));

    CoverPanel(AttemptSession session, Runnable onStart) {
        super(new MigLayout("fillx, insets " + UiMetrics.PAGE_INSET, "[grow]"));
        start.addActionListener(e -> onStart.run());

        JPanel column = new JPanel(new MigLayout("fillx, insets 0, wrap 1, gapy 16", "[grow]"));
        String description = session.quiz().description();
        if (description != null && !description.isBlank()) {
            MarkdownPane pane = new MarkdownPane(true);
            pane.setMarkdown(description);
            column.add(pane, "growx");
        }

        List<String> notes = session.quiz().coverNotes();
        if (notes != null && !notes.isEmpty()) {
            JPanel box = Panels.group(I18n.tr("cover.beforeStart"));
            MarkdownPane pane = new MarkdownPane(true);
            pane.setMarkdown(numberedList(notes));
            box.add(pane, "span, growx");
            column.add(box, "growx");
        }

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.add(Labels.muted(facts(session)), BorderLayout.CENTER);
        footer.add(start, BorderLayout.EAST);
        column.add(footer, "growx");

        add(column, "wmax 800, growx, alignx center, aligny top");
    }

    /** "5 questions · 10 minute limit"; the limit only when there is one. */
    private static String facts(AttemptSession session) {
        String facts = I18n.plural("attempt.questionCount", session.questionCount());
        Integer seconds = session.timeLimitSeconds();
        return seconds == null
                ? facts : facts + " · " + I18n.plural("cover.minuteLimit", seconds / 60);
    }

    /** The notes as one numbered Markdown list, one item to a line. */
    static String numberedList(List<String> notes) {
        StringBuilder list = new StringBuilder();
        int number = 1;
        for (String note : notes) {
            if (!list.isEmpty()) {
                list.append('\n');
            }
            list.append(number++).append(". ").append(note);
        }
        return list.toString();
    }

    /** The button that starts the attempt, so the window can make it the default. */
    JButton startButton() {
        return start;
    }
}
