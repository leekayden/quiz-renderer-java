package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.quiz.Question;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The fill-blank editor is the sentence itself: text, field, text, on the
 * text baseline. A part that does not fit starts the next row whole, and the
 * editor's height follows its rows.
 */
class AnswerEditorsFillBlankTest {

    private static final Question QUESTION = new Question("q1", Question.TYPE_FILL_BLANK,
            "Alpha {{blank}} beta {{blank}} gamma {{blank}} delta.", null, 1.0, null,
            null, null, null, List.of("a", "b", "c"), null, null, null, null, null, null);

    @Test
    void thePartsReadAcrossInOneRowWhenTheyFit() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JPanel editor = editor();
        Component[] parts = parts(editor);
        int widest = 0;
        for (Component part : parts) {
            widest += part.getPreferredSize().width;
        }

        layOut(editor, widest + 40);

        List<Component> texts = texts(editor);
        assertThat(texts).hasSize(4);
        assertThat(texts).allSatisfy(text ->
                assertThat(text.getY()).as("every text on the first row").isEqualTo(texts.get(0).getY()));
        for (int i = 1; i < parts.length; i++) {
            assertThat(parts[i - 1].getX()).as("part " + i + " comes after part " + (i - 1))
                    .isLessThan(parts[i].getX());
        }
    }

    @Test
    void aPartThatDoesNotFitStartsTheNextRowWhole() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JPanel editor = editor();
        Component[] parts = parts(editor);
        // Wide enough for the first three parts, not for the fourth.
        int width = parts[0].getPreferredSize().width + parts[1].getPreferredSize().width
                + parts[2].getPreferredSize().width + parts[3].getPreferredSize().width / 2;

        layOut(editor, width);

        assertThat(parts[2].getY()).isEqualTo(parts[0].getY());
        assertThat(parts[3].getY()).isGreaterThan(parts[0].getY());
        // Whole: not squeezed into the rest of the first row.
        assertThat(parts[3].getWidth()).isEqualTo(parts[3].getPreferredSize().width);
        // The text after the field follows it there. Both sit on the text
        // baseline, so their top edges are not the same.
        assertThat(parts[4].getY()).isBetween(parts[3].getY(), parts[3].getY() + parts[3].getHeight() - 1);
    }

    @Test
    void theEditorTakesTheHeightOfItsWrappedRows() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JPanel editor = editor();
        Component[] parts = parts(editor);
        int width = parts[0].getPreferredSize().width + parts[1].getPreferredSize().width
                + parts[2].getPreferredSize().width + parts[3].getPreferredSize().width / 2;

        layOut(editor, width);

        int bottom = 0;
        for (Component part : parts) {
            bottom = Math.max(bottom, part.getY() + part.getHeight());
        }
        WrappingFlowLayout layout = (WrappingFlowLayout) editor.getLayout();
        assertThat(layout.preferredLayoutSize(editor).height)
                .as("the height the editor asks for").isEqualTo(bottom);
        assertThat(bottom).isGreaterThan(parts[0].getPreferredSize().height);
    }

    @Test
    void aBlankReportsEveryBlankInTheOrderTheyRead() {
        List<Object> reported = new ArrayList<>();
        JPanel editor = (JPanel) AnswerEditors.create(QUESTION, null, reported::add);
        List<JTextField> fields = fields(editor);

        assertThat(fields).hasSize(3);
        fields.get(1).setText("two");

        assertThat(reported).isNotEmpty();
        assertThat(reported.get(reported.size() - 1)).isEqualTo(List.of("", "two", ""));
    }

    @Test
    void aSavedAnswerOpensInItsOwnBlank() {
        JPanel editor = (JPanel) AnswerEditors.create(QUESTION, List.of("one", "", "three"), ignored -> { });

        List<JTextField> fields = fields(editor);
        assertThat(fields.get(0).getText()).isEqualTo("one");
        assertThat(fields.get(1).getText()).isEmpty();
        assertThat(fields.get(2).getText()).isEqualTo("three");
    }

    private static JPanel editor() {
        return (JPanel) AnswerEditors.create(QUESTION, null, ignored -> { });
    }

    /** Lays the editor out by hand: no window, so no validation from above. */
    private static void layOut(JPanel editor, int width) {
        editor.setSize(width, 200);
        editor.doLayout();
    }

    private static Component[] parts(JPanel editor) {
        return editor.getComponents();
    }

    private static List<JTextField> fields(Container editor) {
        List<JTextField> fields = new ArrayList<>();
        for (Component part : editor.getComponents()) {
            if (part instanceof JTextField field) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static List<Component> texts(Container editor) {
        List<Component> texts = new ArrayList<>();
        for (Component part : editor.getComponents()) {
            if (!(part instanceof JTextField)) {
                texts.add(part);
            }
        }
        return texts;
    }
}
