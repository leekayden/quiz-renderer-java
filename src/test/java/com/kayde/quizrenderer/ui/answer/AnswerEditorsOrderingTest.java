package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The ordering editor is a list beside Up and Down buttons. Moving an item
 * reports the whole order, and a saved order is what the list opens with.
 */
class AnswerEditorsOrderingTest {

    private static final Question QUESTION = new Question("q1", Question.TYPE_ORDERING, "Earliest first",
            null, 1.0, null, null, null, null, null,
            List.of(new QOption("a", "First"), new QOption("b", "Second"), new QOption("c", "Third")),
            null, null, null, null, null);

    @Test
    void theButtonsWaitUntilAnItemIsChosen() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        AtomicReference<Object> reported = new AtomicReference<>();
        JComponent editor = AnswerEditors.create(QUESTION, null, reported::set);

        assertThat(rows(editor)).containsExactly("First", "Second", "Third");
        assertThat(button(editor, I18n.tr("answer.up")).isEnabled()).isFalse();
        assertThat(button(editor, I18n.tr("answer.down")).isEnabled()).isFalse();
        assertThat(reported.get()).isNull();
    }

    @Test
    void movingAnItemReportsTheWholeNewOrder() throws Exception {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        List<Object> reported = new ArrayList<>();
        JComponent editor = AnswerEditors.create(QUESTION, null, reported::add);
        JList<?> list = list(editor);

        // The last item can go up, not down.
        SwingUtilities.invokeAndWait(() -> {
            list.setSelectedIndex(2);
            assertThat(button(editor, I18n.tr("answer.up")).isEnabled()).isTrue();
            assertThat(button(editor, I18n.tr("answer.down")).isEnabled()).isFalse();
            button(editor, I18n.tr("answer.up")).doClick();
        });
        assertThat(reported).containsExactly(List.of("a", "c", "b"));
        assertThat(rows(editor)).containsExactly("First", "Third", "Second");
        assertThat(list.getSelectedIndex()).isEqualTo(1);

        // The choice follows the item, so the same button moves it again.
        SwingUtilities.invokeAndWait(() -> button(editor, I18n.tr("answer.up")).doClick());
        assertThat(reported).containsExactly(List.of("a", "c", "b"), List.of("c", "a", "b"));
        assertThat(rows(editor)).containsExactly("Third", "First", "Second");
        assertThat(list.getSelectedIndex()).isZero();

        SwingUtilities.invokeAndWait(() -> button(editor, I18n.tr("answer.up")).doClick());
        assertThat(reported).hasSize(2);
    }

    @Test
    void aSavedOrderIsWhatTheListOpensWith() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        // "b" is missing from the save; it follows the items the save named.
        JComponent editor = AnswerEditors.create(QUESTION, List.of("c", "a"), ignored -> { });

        assertThat(rows(editor)).containsExactly("Third", "First", "Second");
    }

    @Test
    void theButtonsKeepTheirOwnHeightHoweverTallTheListGrows() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JComponent editor = AnswerEditors.create(QUESTION, null, ignored -> { });
        JButton up = button(editor, I18n.tr("answer.up"));

        // The column of buttons sits at the top of the list's side. Stretched
        // across the whole height, each button grew to half the list.
        Container side = up.getParent().getParent();
        assertThat(side.getLayout()).isInstanceOf(BorderLayout.class);
        assertThat(((BorderLayout) side.getLayout()).getConstraints(up.getParent()))
                .isEqualTo(BorderLayout.NORTH);
    }

    private static JList<?> list(Container editor) {
        return (JList<?>) first(editor, JScrollPane.class).getViewport().getView();
    }

    private static List<String> rows(Container editor) {
        JList<?> list = list(editor);
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            labels.add(((QOption) list.getModel().getElementAt(i)).label());
        }
        return labels;
    }

    private static JButton button(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton found && text.equals(found.getText())) {
                return found;
            }
            if (component instanceof Container container) {
                JButton nested = button(container, text);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private static <T extends Component> T first(Container root, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T nested = first(container, type);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }
}
