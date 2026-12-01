package com.kayde.quizrenderer.ui.answer;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerEditorsLayoutTest {

    @Test
    void multipleChoiceIndicatorsAlignWithRenderedOptionText() throws Exception {
        AtomicReference<AssertionError> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                Question question = new Question(
                        "q1", Question.TYPE_MULTIPLE, "Choose all that apply",
                        null, null, null,
                        List.of(new QOption("a", "One option"), new QOption("b", "Another option")),
                        null, null, null, null, null, null, null, null, null);
                JPanel editor = (JPanel) AnswerEditors.create(question, null, ignored -> {});
                editor.setSize(640, 180);
                layoutChildren(editor);

                JPanel row = (JPanel) editor.getComponent(0);
                JCheckBox checkbox = (JCheckBox) row.getComponent(0);
                MarkdownPane label = (MarkdownPane) row.getComponent(1);
                String documentText = label.getDocument().getText(0, label.getDocument().getLength());
                int textOffset = documentText.indexOf("One option");
                assertThat(textOffset).isGreaterThanOrEqualTo(0);
                Rectangle2D text = label.modelToView2D(textOffset);
                Point indicatorCenter = SwingUtilities.convertPoint(
                        checkbox, 0, checkbox.getHeight() / 2, row);
                Point textCenter = SwingUtilities.convertPoint(
                        label, (int) text.getX(), (int) (text.getCenterY()), row);

                assertThat(Math.abs(indicatorCenter.y - textCenter.y))
                        .as("checkbox center %s should align to text center %s (row=%s, checkbox=%s, label=%s, text=%s)",
                                indicatorCenter, textCenter, row.getBounds(), checkbox.getBounds(),
                                label.getBounds(), text.getBounds())
                        .isLessThanOrEqualTo(2);
            } catch (Exception e) {
                failure.set(new AssertionError("Could not measure answer option layout", e));
            } catch (AssertionError e) {
                failure.set(e);
            }
        });
        if (failure.get() != null) throw failure.get();
    }

    private static void layoutChildren(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layoutChildren(container);
        }
    }
}
