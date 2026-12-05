package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import org.junit.jupiter.api.Test;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The prompt follows the form. These are the requirement lines that are rebuilt
 * on every change, checked without opening a window.
 */
class GeneratorViewTest {

    @Test
    void requirementsTextTrimsUserInput() {
        assertThat(GeneratorView.requirementsText("  A quiz on photosynthesis  "))
                .isEqualTo("A quiz on photosynthesis");
    }

    @Test
    void anEmptyRequestProducesEmptyRequirements() {
        assertThat(GeneratorView.requirementsText("   ")).isEmpty();
        assertThat(GeneratorView.requirementsText(null)).isEmpty();
    }

    @Test
    void generatorUsesWrappedBorderedTextAreasAndTogglesCoverNotesInstructions() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        AppConfig config = AppConfig.load();
        AppContext ctx = AppContext.init(config);
        AtomicReference<GeneratorView> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            MainFrame frame = new MainFrame(ctx);
            try {
                ref.set(new GeneratorView(frame, ctx));
            } finally {
                frame.dispose();
            }
        });

        List<JTextArea> textAreas = new ArrayList<>();
        List<JTextPane> textPanes = new ArrayList<>();
        List<JCheckBox> checkBoxes = new ArrayList<>();
        List<JComboBox<?>> combos = new ArrayList<>();
        List<JList<?>> lists = new ArrayList<>();
        List<JSpinner> spinners = new ArrayList<>();
        List<JLabel> labels = new ArrayList<>();
        collectComponents(ref.get(), textAreas, textPanes, checkBoxes, combos, lists, spinners, labels);

        assertThat(textPanes).isEmpty();
        assertThat(combos).isEmpty();
        assertThat(lists).isEmpty();
        assertThat(spinners).isEmpty();
        assertThat(labels.stream().map(JLabel::getText).toList())
                .contains("Cover notes instructions")
                .doesNotContain("Cover-notes instructions");
        assertThat(textAreas).hasSize(3);
        for (JTextArea area : textAreas) {
            assertThat(area.getLineWrap()).isTrue();
            assertThat(area.getWrapStyleWord()).isTrue();
            assertThat(area.getParent().getParent()).isInstanceOf(JScrollPane.class);
        }

        assertThat(checkBoxes).hasSize(1);
        JCheckBox coverNotes = checkBoxes.get(0);
        assertThat(coverNotes.getText()).isEqualTo("Include cover notes");
        assertThat(coverNotes.isSelected()).isFalse();

        // Cover notes instructions area (2 rows) starts disabled and enables when checked.
        JTextArea coverExtra = textAreas.stream()
                .filter(a -> a.isEditable() && a.getRows() == 2)
                .findFirst()
                .orElseThrow();
        assertThat(coverExtra.isEnabled()).isFalse();

        SwingUtilities.invokeAndWait(coverNotes::doClick);
        assertThat(coverNotes.isSelected()).isTrue();
        assertThat(coverExtra.isEnabled()).isTrue();

        SwingUtilities.invokeAndWait(coverNotes::doClick);
        assertThat(coverNotes.isSelected()).isFalse();
        assertThat(coverExtra.isEnabled()).isFalse();
    }

    private static void collectComponents(Container root, List<JTextArea> areas,
                                          List<JTextPane> panes, List<JCheckBox> checkBoxes,
                                          List<JComboBox<?>> combos, List<JList<?>> lists,
                                          List<JSpinner> spinners, List<JLabel> labels) {
        for (Component c : root.getComponents()) {
            if (c instanceof JTextArea area) {
                areas.add(area);
            } else if (c instanceof JTextPane pane) {
                panes.add(pane);
            } else if (c instanceof JCheckBox box) {
                checkBoxes.add(box);
            } else if (c instanceof JComboBox<?> combo) {
                combos.add(combo);
            } else if (c instanceof JList<?> list) {
                lists.add(list);
            } else if (c instanceof JSpinner spinner) {
                spinners.add(spinner);
            } else if (c instanceof JLabel label) {
                labels.add(label);
            }
            if (c instanceof Container nested) {
                collectComponents(nested, areas, panes, checkBoxes, combos, lists, spinners, labels);
            }
        }
    }
}
