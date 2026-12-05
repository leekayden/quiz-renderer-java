package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;
import org.junit.jupiter.api.Test;

import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JRadioButton;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * An editor with options can be made to show a response, without reporting it
 * back. A number key relies on this: the answer changes under the editor, and
 * the editor follows it in place.
 */
class AnswerEditorsOptionsTest {

    private static final List<QOption> OPTIONS = List.of(
            new QOption("a", "Alpha"), new QOption("b", "Beta"), new QOption("c", "Gamma"));

    private static final Question SINGLE = question(Question.TYPE_SINGLE, OPTIONS);
    private static final Question MULTIPLE = question(Question.TYPE_MULTIPLE, OPTIONS);
    private static final Question TRUE_FALSE = new Question("q3", Question.TYPE_TRUE_FALSE, "True or false",
            null, 1.0, null, null, null, null, null, null, null, null, null, null, null);

    @Test
    void aSingleEditorMovesItsSelectionAndReportsNothing() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        List<Object> reported = new ArrayList<>();
        JComponent editor = AnswerEditors.create(SINGLE, null, reported::add);

        AnswerEditors.show(editor, "c");

        assertThat(selected(radios(editor))).containsExactly(2);
        assertThat(reported).isEmpty();
    }

    @Test
    void aMultipleEditorShowsTheChosenOptions() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        List<Object> reported = new ArrayList<>();
        JComponent editor = AnswerEditors.create(MULTIPLE, List.of("b"), reported::add);

        AnswerEditors.show(editor, List.of("a", "c"));
        assertThat(selected(boxes(editor))).containsExactly(0, 2);

        AnswerEditors.show(editor, List.of("b"));
        assertThat(selected(boxes(editor))).containsExactly(1);

        assertThat(reported).isEmpty();
    }

    @Test
    void aTrueFalseEditorShowsItsChoice() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        List<Object> reported = new ArrayList<>();
        JComponent editor = AnswerEditors.create(TRUE_FALSE, null, reported::add);

        AnswerEditors.show(editor, Boolean.FALSE);
        assertThat(selected(radios(editor))).containsExactly(1);

        AnswerEditors.show(editor, Boolean.TRUE);
        assertThat(selected(radios(editor))).containsExactly(0);

        assertThat(reported).isEmpty();
    }

    @Test
    void anEditorWithoutOptionsHasNothingToShow() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        List<Object> reported = new ArrayList<>();
        Question shortAnswer = new Question("q4", Question.TYPE_SHORT_ANSWER, "In one word",
                null, 1.0, null, null, "x", null, null, null, null, null, null, null, null);
        JComponent editor = AnswerEditors.create(shortAnswer, null, reported::add);

        AnswerEditors.show(editor, "anything");

        assertThat(reported).isEmpty();
    }

    private static Question question(String type, List<QOption> options) {
        return new Question("q1", type, "Pick", null, 1.0, null, options,
                null, null, null, null, null, null, null, null, null);
    }

    /** Positions of the buttons that are selected. */
    private static List<Integer> selected(List<? extends javax.swing.AbstractButton> buttons) {
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).isSelected()) {
                positions.add(i);
            }
        }
        return positions;
    }

    private static List<JRadioButton> radios(Container editor) {
        return all(editor, JRadioButton.class);
    }

    private static List<JCheckBox> boxes(Container editor) {
        return all(editor, JCheckBox.class);
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                found.add(type.cast(component));
            }
            if (component instanceof Container container) {
                found.addAll(all(container, type));
            }
        }
        return found;
    }
}
