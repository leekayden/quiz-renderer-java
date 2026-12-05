package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.theme.Palette;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.function.IntConsumer;

/**
 * The questions of an attempt as a list, for jumping between them.
 *
 * <p>Each row is a question's number, then a mark for its state: a tick for
 * checked and right, a cross for checked and wrong, a dot for answered. The
 * current question is the selected row, in the list's own highlight.
 *
 * <p>The list stays out of the keyboard's order. A Swing list that holds the
 * keyboard jumps to the row a typed character starts, so "4" used to send the
 * learner to question 4 instead of picking the fourth option. Clicking a row
 * moves the attempt, never the keyboard. {@link QuizShortcuts} keeps a handled
 * digit from any control as a second line of defence.
 */
final class QuestionNavigator extends JPanel {

    /** What the attempt knows about a question, in the order it is learned. */
    enum State { UNANSWERED, ANSWERED, CORRECT, WRONG }

    private static final String TICK = "✓";
    private static final String CROSS = "✗";
    private static final String DOT = "●";

    private final AttemptSession session;
    private final JList<Integer> list;
    private boolean adjusting;

    QuestionNavigator(AttemptSession session, IntConsumer onSelect) {
        super(new BorderLayout());
        this.session = session;

        Integer[] numbers = new Integer[session.questionCount()];
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = i + 1;
        }
        list = new JList<>(numbers);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFocusable(false);
        list.setCellRenderer(new Marks());
        list.getAccessibleContext().setAccessibleName(I18n.tr("question.listName"));
        list.addListSelectionListener(event -> {
            if (adjusting || event.getValueIsAdjusting()) {
                return;
            }
            int selected = list.getSelectedIndex();
            if (selected >= 0) {
                onSelect.accept(selected);
            }
        });

        JScrollPane scroll = new JScrollPane(list);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);
    }

    /** Selects the row for a question. A selection made here is not a jump. */
    void setSelectedIndex(int index) {
        if (index < 0 || index >= list.getModel().getSize()
                || list.getSelectedIndex() == index) {
            return;
        }
        adjusting = true;
        try {
            list.setSelectedIndex(index);
        } finally {
            adjusting = false;
        }
        list.ensureIndexIsVisible(index);
    }

    /** Scrolls the selected row into view; safe to call before the first layout. */
    void ensureSelectedVisible() {
        int selected = list.getSelectedIndex();
        if (selected >= 0) {
            list.ensureIndexIsVisible(selected);
        }
    }

    /** Rereads every row's mark and tooltip from the session. */
    void refreshStates() {
        list.repaint();
    }

    /** The state of one question of the attempt. */
    State stateOf(int index) {
        Question question = session.question(index);
        if (session.isGraded(question)) {
            return Answers.isCorrect(question, session.response(question.id()))
                    ? State.CORRECT : State.WRONG;
        }
        return session.hasResponse(question) ? State.ANSWERED : State.UNANSWERED;
    }

    /** The list itself, for tests. */
    JList<Integer> questionList() {
        return list;
    }

    /** One row: the question's number, then the mark for its state. */
    private final class Marks extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> source, Object value, int index,
                                                      boolean selected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(
                    source, value, index, selected, cellHasFocus);

            State state = stateOf(index);
            // The number leads, so the numbers line up: the marks come from
            // whichever font has them and are not all the same width.
            label.setText(index + 1 + (state == State.UNANSWERED ? "" : " " + mark(state)));
            // A selected row keeps the list's own highlight colours.
            if (!selected) {
                label.setForeground(colour(state, list.getForeground()));
            }
            Question question = session.question(index);
            label.setToolTipText(I18n.tr("question.tooltip", index + 1,
                    MarkdownPane.plainText(question.text()), session.status(question)));
            return label;
        }
    }

    private static String mark(State state) {
        return switch (state) {
            case CORRECT -> TICK;
            case WRONG -> CROSS;
            case ANSWERED -> DOT;
            case UNANSWERED -> "";
        };
    }

    /** Text colour of a row: green, red, accent, or the list's own colour. */
    static Color colour(State state, Color plain) {
        return switch (state) {
            case CORRECT -> Palette.success();
            case WRONG -> Palette.danger();
            case ANSWERED -> Palette.accent();
            case UNANSWERED -> plain;
        };
    }
}
