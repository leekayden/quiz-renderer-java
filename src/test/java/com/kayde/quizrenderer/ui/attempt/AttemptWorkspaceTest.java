package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;

import org.junit.jupiter.api.Test;

import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.ui.components.MarkdownPane;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButton;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * The working screen on its own, without a window: the menu and the footer
 * are driven by the same actions, the footer follows the question, and the
 * keys answer, check and clear the question under them.
 */
class AttemptWorkspaceTest {

    private static final int BARE = InputEvent.CTRL_DOWN_MASK
            | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK;

    @Test
    void theMenuListsTheCommandsAndNoBareKeyIsAnAccelerator() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        JMenuBar bar = new AttemptWorkspace(session(), () -> { }, () -> { }).menuBar();

        assertThat(menuNames(bar)).containsExactly(I18n.tr("attempt.menu"), I18n.tr("question.menu"),
                I18n.tr("attempt.menu.help"));
        assertThat(itemNames(bar)).containsExactly(I18n.tr("attempt.submit"), I18n.tr("common.close"),
                I18n.tr("attempt.previous"), I18n.tr("attempt.next"), I18n.tr("question.check"),
                I18n.tr("question.clear"), I18n.tr("question.checkAll"), I18n.tr("question.all"),
                I18n.tr("shortcuts.open"));

        // An accelerator without a modifier also fires while an answer box has
        // the keyboard, and would take the digits the learner is typing.
        for (JMenuItem item : items(bar)) {
            KeyStroke accelerator = item.getAccelerator();
            if (accelerator != null) {
                assertThat(accelerator.getModifiers() & BARE)
                        .as(item.getText() + " needs Ctrl, Alt or Meta").isNotZero();
            }
        }
    }

    @Test
    void theMenuAndTheFooterAreDrivenByTheSameActions() {
        AttemptWorkspace workspace = new AttemptWorkspace(session(), () -> { }, () -> { });
        JMenuBar bar = workspace.menuBar();

        // While the attempt is being submitted, nothing can change it. Leaving
        // the window and reading the keys stay possible.
        workspace.setBusy(true);
        assertThat(enabledItems(bar)).containsExactly(I18n.tr("common.close"), I18n.tr("shortcuts.open"));
        assertThat(disabledItems(bar)).containsExactlyInAnyOrder(I18n.tr("attempt.submit"), I18n.tr("attempt.previous"),
                I18n.tr("attempt.next"), I18n.tr("question.check"), I18n.tr("question.clear"),
                I18n.tr("question.checkAll"), I18n.tr("question.all"));
        assertThat(button(workspace, I18n.tr("attempt.submit")).isEnabled()).isFalse();
        assertThat(button(workspace, I18n.tr("attempt.next.button")).isEnabled()).isFalse();

        // The first question is already checked, so it has nothing to check or clear.
        workspace.setBusy(false);
        assertThat(disabledItems(bar)).containsExactlyInAnyOrder(I18n.tr("attempt.previous"), I18n.tr("question.check"),
                I18n.tr("question.clear"));
        assertThat(button(workspace, I18n.tr("attempt.submit")).isEnabled()).isTrue();
        assertThat(button(workspace, I18n.tr("attempt.next.button")).isEnabled()).isTrue();
    }

    @Test
    void theFooterFollowsTheQuestionAndNamesTheDefaultButton() {
        AttemptWorkspace workspace = new AttemptWorkspace(session(), () -> { }, () -> { });
        JRootPane root = new JRootPane();
        root.getContentPane().add(workspace);
        // The default button is the window's to name, so it is chosen once inside one.
        workspace.setBusy(false);
        JButton previous = button(workspace, I18n.tr("attempt.previous.button"));
        JButton next = button(workspace, I18n.tr("attempt.next.button"));
        JButton submit = button(workspace, I18n.tr("attempt.submit"));

        // First of seven, some still unanswered: Next is the way on. Previous
        // stays in its place, greyed out, so the row does not shift about.
        assertThat(previous.isVisible()).isTrue();
        assertThat(previous.isEnabled()).isFalse();
        assertThat(next.isVisible()).isTrue();
        assertThat(submit.isVisible()).isFalse();
        assertThat(root.getDefaultButton()).isSameAs(next);

        // The last question: Submit takes Next's place.
        workspace.showQuestion(6);
        assertThat(previous.isVisible()).isTrue();
        assertThat(previous.isEnabled()).isTrue();
        assertThat(next.isVisible()).isFalse();
        assertThat(submit.isVisible()).isTrue();
        assertThat(root.getDefaultButton()).isSameAs(submit);
    }

    @Test
    void allQuestionsIsATickItemThatShowsEveryQuestionAtOnce() {
        AttemptWorkspace workspace = new AttemptWorkspace(session(), () -> { }, () -> { });
        JCheckBoxMenuItem tick = (JCheckBoxMenuItem) itemNamed(workspace.menuBar(), I18n.tr("question.all"));
        assertThat(tick.isSelected()).isFalse();
        assertThat(count(workspace, QuestionPanel.class)).isEqualTo(1);

        tick.doClick();

        assertThat(workspace.isAllMode()).isTrue();
        assertThat(tick.isSelected()).isTrue();
        assertThat(count(workspace, QuestionPanel.class)).isEqualTo(7);
        assertThat(button(workspace, I18n.tr("attempt.previous.button")).isVisible()).isFalse();
        assertThat(button(workspace, I18n.tr("attempt.submit")).isVisible()).isTrue();

        tick.doClick();

        assertThat(workspace.isAllMode()).isFalse();
        assertThat(tick.isSelected()).isFalse();
        assertThat(count(workspace, QuestionPanel.class)).isEqualTo(1);
    }

    @Test
    void keysAnswerCheckAndClearTheQuestionUnderThemAndSaveAsTheyGo() {
        AtomicInteger saves = new AtomicInteger();
        AttemptSession session = session();
        AttemptWorkspace workspace = new AttemptWorkspace(session, saves::incrementAndGet, () -> { });

        // Question 3 is true or false: 2 means false.
        workspace.showQuestion(2);
        workspace.applyDigit(2);
        assertThat(session.response("q3")).isEqualTo(false);
        assertThat(workspace.currentIndex()).isEqualTo(2);
        assertThat(saves.get()).isEqualTo(1);

        // Enter checks it and stays there; with nothing left to check, Enter moves on.
        workspace.checkFromKeyboard();
        assertThat(session.isGraded(session.question(2))).isTrue();
        assertThat(workspace.currentIndex()).isEqualTo(2);
        assertThat(saves.get()).isEqualTo(2);

        workspace.checkFromKeyboard();
        assertThat(workspace.currentIndex()).isEqualTo(3);

        // Esc clears the answer under the cursor, and that is saved too.
        workspace.clearFromKeyboard();
        assertThat(session.hasResponse(session.question(3))).isFalse();
        assertThat(workspace.currentIndex()).isEqualTo(3);
        assertThat(saves.get()).isEqualTo(3);
    }

    @Test
    void aDigitDoesNothingToAQuestionItCannotAnswer() {
        AttemptSession session = session();
        AttemptWorkspace workspace = new AttemptWorkspace(session, () -> { }, () -> { });

        // The last question is matching: no digit answers it, and nothing changes.
        workspace.showQuestion(6);
        workspace.applyDigit(4);

        assertThat(workspace.currentIndex()).isEqualTo(6);
        assertThat(session.hasResponse(session.question(6))).isFalse();
    }

    @Test
    void theNotesAreOneListStraightInsideTheScroller() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        AttemptWorkspace workspace = new AttemptWorkspace(session(), () -> { }, () -> { });

        // One list, one item to a line, so the notes stay a list however they wrap.
        assertThat(CoverPanel.numberedList(List.of("Read first.", "Two **points** each.")))
                .isEqualTo("1. Read first.\n2. Two **points** each.");

        // The pane sits straight in a scroll pane, which makes it take the tab's
        // width. A page of its own would keep the width of its longest line and
        // run off the side of a narrow tab.
        JTabbedPane tabs = first(workspace, JTabbedPane.class);
        assertThat(tabs.getTitleAt(0)).isEqualTo(I18n.tr("question.listName"));
        assertThat(tabs.getTitleAt(1)).isEqualTo(I18n.tr("cover.notes"));
        JScrollPane scroll = (JScrollPane) tabs.getComponentAt(1);
        MarkdownPane notes = (MarkdownPane) scroll.getViewport().getView();
        assertThat(notes.getParent()).isSameAs(scroll.getViewport());
        assertThat(notes.getScrollableTracksViewportWidth()).isTrue();
        String shown = notes.getText().replaceAll("<[^>]*>", "");
        for (String note : session().quiz().coverNotes()) {
            assertThat(shown).contains(MarkdownPane.plainText(note));
        }
    }

    @Test
    void numberKeysChangeTheAnswerInPlaceWithoutRebuildingTheQuestion() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        AttemptSession session = blankSession();
        AttemptWorkspace workspace = new AttemptWorkspace(session, () -> { }, () -> { });

        // One question at a time. Every key used to rebuild the question, which
        // made it flicker and change its height. The panel and its buttons stay.
        QuestionPanel shown = first(workspace, QuestionPanel.class);
        List<JRadioButton> radios = all(shown, JRadioButton.class);
        assertThat(radios).hasSize(4);
        for (int digit : new int[]{1, 2, 3, 2, 1, 2}) {
            workspace.applyDigit(digit);
            assertThat(first(workspace, QuestionPanel.class)).as("panel after key " + digit).isSameAs(shown);
            assertThat(all(shown, JRadioButton.class)).isEqualTo(radios);
        }
        assertThat(session.response("q1")).isEqualTo("b");
        assertThat(selected(radios)).containsExactly(1);

        // Every question at once: the question that changed keeps its panel too.
        workspace.setAllMode(true);
        List<QuestionPanel> panels = all(workspace, QuestionPanel.class);
        workspace.applyDigit(3);

        assertThat(all(workspace, QuestionPanel.class)).hasSize(7);
        assertThat(all(workspace, QuestionPanel.class).get(0)).isSameAs(panels.get(0));
        assertThat(session.response("q1")).isEqualTo("c");
    }

    @Test
    void aNumberKeyDoesNothingToACheckedQuestion() {
        AttemptSession session = session();
        AttemptWorkspace workspace = new AttemptWorkspace(session, () -> { }, () -> { });

        // The first question is checked and locked on "b".
        workspace.showQuestion(0);
        workspace.applyDigit(1);

        assertThat(session.response("q1")).isEqualTo("b");
    }

    @Test
    void theDividerHasNoOneTouchArrows() {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());

        // The two little arrows on the divider were in the way of the first rows of the list.
        assertThat(first(new AttemptWorkspace(session(), () -> { }, () -> { }), JSplitPane.class)
                .isOneTouchExpandable()).isFalse();
    }

    /** An attempt nobody has answered yet. */
    private static AttemptSession blankSession() {
        QuizDao.QuizDetail quiz = AttemptSamples.sampleQuiz();
        return AttemptSession.of(null, quiz, new AttemptDao.AttemptRow("att-blank", "u1", "quiz-sample",
                "IN_PROGRESS", null, Map.of(), Instant.now(), null), false);
    }

    private static AttemptSession session() {
        return AttemptSamples.sampleSession(AttemptSamples.sampleQuiz());
    }

    /** Positions of the buttons that are selected. */
    private static List<Integer> selected(List<? extends AbstractButton> buttons) {
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).isSelected()) {
                positions.add(i);
            }
        }
        return positions;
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

    private static <T extends Component> T first(Container root, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T found = first(container, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static List<String> menuNames(JMenuBar bar) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < bar.getMenuCount(); i++) {
            names.add(bar.getMenu(i).getText());
        }
        return names;
    }

    private static List<String> itemNames(JMenuBar bar) {
        List<String> names = new ArrayList<>();
        for (JMenuItem item : items(bar)) {
            names.add(item.getText());
        }
        return names;
    }

    private static List<String> enabledItems(JMenuBar bar) {
        List<String> names = new ArrayList<>();
        for (JMenuItem item : items(bar)) {
            if (item.isEnabled()) {
                names.add(item.getText());
            }
        }
        return names;
    }

    private static List<String> disabledItems(JMenuBar bar) {
        List<String> names = itemNames(bar);
        names.removeAll(enabledItems(bar));
        return names;
    }

    private static List<JMenuItem> items(JMenuBar bar) {
        List<JMenuItem> items = new ArrayList<>();
        for (int i = 0; i < bar.getMenuCount(); i++) {
            JMenu menu = bar.getMenu(i);
            for (int j = 0; j < menu.getItemCount(); j++) {
                JMenuItem item = menu.getItem(j);
                if (item != null) {
                    items.add(item);
                }
            }
        }
        return items;
    }

    private static JMenuItem itemNamed(JMenuBar bar, String text) {
        return items(bar).stream().filter(item -> text.equals(item.getText())).findFirst().orElse(null);
    }

    private static JButton button(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && text.equals(button.getText())) {
                return button;
            }
            if (component instanceof Container container) {
                JButton found = button(container, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static int count(Container root, Class<? extends JComponent> type) {
        int found = 0;
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                found++;
            }
            if (component instanceof Container container) {
                found += count(container, type);
            }
        }
        return found;
    }
}
