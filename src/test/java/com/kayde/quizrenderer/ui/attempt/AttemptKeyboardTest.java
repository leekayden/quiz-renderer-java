package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButton;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real key events in a real attempt window, sent through the keyboard focus
 * manager exactly as keys typed on the keyboard are. The number keys answer
 * the question on show and never move to another question, the arrow keys and
 * Enter move and check, typing keeps its digits, and an open dropdown keeps
 * its own keys.
 *
 * <p>Each test needs its window to hold the keyboard. On a machine without a
 * display, or where another window keeps the keyboard, the tests are skipped
 * rather than reported as passing.
 */
class AttemptKeyboardTest {

    private static final char NONE = KeyEvent.CHAR_UNDEFINED;

    private static final String QUIZ = """
            {
              "title": "Keyboard quiz",
              "feedbackMode": "immediate",
              "questions": [
                { "id": "q1", "type": "single", "points": 1, "text": "Question one",
                  "options": [{"id":"a","label":"Alpha"},{"id":"b","label":"Beta"},{"id":"c","label":"Gamma"},{"id":"d","label":"Delta"}],
                  "answer": "d" },
                { "id": "q2", "type": "single", "points": 1, "text": "Question two",
                  "options": [{"id":"a","label":"Alpha"},{"id":"b","label":"Beta"},{"id":"c","label":"Gamma"},{"id":"d","label":"Delta"}],
                  "answer": "a" },
                { "id": "q3", "type": "single", "points": 1, "text": "Question three",
                  "options": [{"id":"a","label":"Alpha"},{"id":"b","label":"Beta"},{"id":"c","label":"Gamma"}],
                  "answer": "c" },
                { "id": "q4", "type": "true-false", "points": 1, "text": "Question four", "answer": true },
                { "id": "q5", "type": "short-answer", "points": 1, "text": "Question five", "answer": "x" },
                { "id": "q6", "type": "matching", "points": 1, "text": "Question six",
                  "prompts": [{"id":"p1","label":"Prompt one"},{"id":"p2","label":"Prompt two"}],
                  "responses": [{"id":"r1","label":"Response one"},{"id":"r2","label":"Response two"},{"id":"r3","label":"Response three"}],
                  "answer": {"p1":"r2","p2":"r3"} },
                { "id": "q7", "type": "multiple", "points": 1, "text": "Question seven",
                  "options": [{"id":"a","label":"Alpha"},{"id":"b","label":"Beta"},{"id":"c","label":"Gamma"},{"id":"d","label":"Delta"}],
                  "answers": ["a","c"] },
                { "id": "q8", "type": "single", "points": 1, "text": "Question eight",
                  "options": [{"id":"a","label":"Alpha"},{"id":"b","label":"Beta"},{"id":"c","label":"Gamma"},{"id":"d","label":"Delta"}],
                  "answer": "b" }
              ]
            }
            """;

    private AttemptFrame frame;

    @BeforeEach
    void openWindow() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        closeEveryWindow();
        ThemeManager.applyTheme(ThemeManager.Theme.LIGHT);
        QuizDao.QuizRow row = new QuizDao.QuizRow("quiz-kb", "Keyboard quiz", null,
                null, null, 8, null, true, null, null, null, null);
        QuizDao.QuizDetail detail = new QuizDao.QuizDetail(row, QUIZ, List.of());
        AttemptSession session = AttemptSession.of(null, detail,
                new AttemptDao.AttemptRow("att-kb", "u1", "quiz-kb", "IN_PROGRESS", null,
                        Map.of(), Instant.now(), null), false);
        frame = AttemptFrame.openForTest(session);
        frame.toFront();
        assumeTrue(await(frame::isActive, 5000), "the test window must hold the keyboard");
    }

    @AfterEach
    void closeWindow() throws Exception {
        closeEveryWindow();
    }

    // ── number keys ─────────────────────────────────────────────────────────

    @Test
    void numberKeysPickOptionsAndStayOnTheQuestion() throws Exception {
        // Nothing has been clicked: the question text holds the keyboard.
        digit(4);
        assertThat(frame.responses()).containsEntry("q1", "d");
        assertThat(frame.currentIndex()).isZero();

        // Once an option has been clicked, that option holds the keyboard.
        focus(radios().get(0));
        digit(2);
        assertThat(frame.responses()).containsEntry("q1", "b");
        assertThat(frame.currentIndex()).isZero();

        // A number past the last option does nothing at all.
        goTo(2);
        focus(questionText());
        digit(4);
        assertThat(frame.responses()).doesNotContainKey("q3");
        assertThat(frame.currentIndex()).isEqualTo(2);

        // True or false: 1 is true, 2 is false.
        goTo(3);
        focus(questionText());
        digit(2);
        assertThat(frame.responses()).containsEntry("q4", false);
        assertThat(frame.currentIndex()).isEqualTo(3);
    }

    @Test
    void numberKeysChangeTheAnswerWithoutRebuildingTheQuestion() throws Exception {
        // The first answer brings "Check answer" and "Clear" on show. That is
        // the one change of size; nothing may move after it.
        digit(1);
        digit(2);
        QuestionPanel[] shown = new QuestionPanel[1];
        Rectangle[] bounds = new Rectangle[1];
        AtomicReference<List<JRadioButton>> radiosAtStart = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            shown[0] = all(QuestionPanel.class).get(0);
            bounds[0] = shown[0].getBounds();
            radiosAtStart.set(radios());
        });

        digit(1);
        digit(3);
        digit(2);

        assertThat(frame.responses()).containsEntry("q1", "b");
        assertThat(frame.currentIndex()).isZero();
        SwingUtilities.invokeAndWait(() -> {
            // The same panel, the same buttons, at the same place and size.
            assertThat(all(QuestionPanel.class)).hasSize(1);
            assertThat(all(QuestionPanel.class).get(0)).isSameAs(shown[0]);
            assertThat(all(QuestionPanel.class).get(0).getBounds()).isEqualTo(bounds[0]);
            assertThat(radios()).isEqualTo(radiosAtStart.get());
            assertThat(radios().get(1).isSelected()).isTrue();
        });
    }

    @Test
    void aDigitAnswersTheQuestionChosenInTheNavigator() throws Exception {
        goTo(7);
        focus(questionText());
        digit(1);

        assertThat(frame.responses()).containsEntry("q8", "a");
        assertThat(frame.currentIndex()).isEqualTo(7);
    }

    @Test
    void aClickOnTheNavigatorMovesTheAttemptButNeverTheKeyboard() throws Exception {
        focus(questionText());
        JList<?> list = all(QuestionNavigator.class).get(0).questionList();

        clickRow(list, 7);

        // The list that caused the bug took the keyboard with the click. This
        // one cannot, so nothing in it can react to what is typed next.
        assertThat(list.isFocusOwner()).isFalse();
        assertThat(frame.currentIndex()).isEqualTo(7);

        // "4" after that click picks the fourth option of the question on show.
        focus(questionText());
        digit(4);
        assertThat(frame.responses()).containsEntry("q8", "d");
        assertThat(frame.currentIndex()).isEqualTo(7);
    }

    @Test
    void withEveryQuestionShownADigitAnswersTheCardThatHoldsTheKeyboard() throws Exception {
        clickMenuItem(I18n.tr("question.all"));

        focus(checkBoxes().get(0));
        digit(1);
        assertThat(frame.responses()).containsEntry("q7", List.of("a"));

        // The card is redrawn after the first press, so the boxes are new ones.
        focus(checkBoxes().get(2));
        digit(3);
        assertThat(frame.responses()).containsEntry("q7", List.of("a", "c"));
    }

    @Test
    void aHandledDigitNeverReachesTheControlThatHoldsTheKeyboard() throws Exception {
        // The attempt used to list the questions in a Swing list, and a list
        // that holds the keyboard jumps to the row that starts with a typed
        // character: "4" went to question 4. The question list is a list again,
        // but kept out of the keyboard's order; the dispatcher stays the rule
        // for any other list, so this rebuilds that situation to hold it.
        // The attempt window makes room: the list must hold the keyboard.
        SwingUtilities.invokeAndWait(frame::dispose);
        List<String> calls = new ArrayList<>();
        QuizShortcuts shortcuts = new QuizShortcuts(new QuizShortcuts.Actions() {
            @Override public void digit(int digit) { calls.add("digit:" + digit); }
            @Override public void check() { calls.add("check"); }
            @Override public void previous() { calls.add("previous"); }
            @Override public void next() { calls.add("next"); }
            @Override public void clear() { calls.add("clear"); }
            @Override public boolean active() { return true; }
        });
        DefaultListModel<String> model = new DefaultListModel<>();
        for (int number = 1; number <= 22; number++) {
            model.addElement(String.valueOf(number));
        }
        JList<String> list = new JList<>(model);
        List<Character> typedIntoList = new ArrayList<>();
        list.addKeyListener(new KeyListener() {
            @Override public void keyTyped(KeyEvent event) { typedIntoList.add(event.getKeyChar()); }
            @Override public void keyPressed(KeyEvent event) { }
            @Override public void keyReleased(KeyEvent event) { }
        });
        JFrame window = show(new JFrame("List"), list);
        KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        manager.addKeyEventDispatcher(shortcuts);
        try {
            focus(list);
            digit(4);

            assertThat(calls).containsExactly("digit:4");
            assertThat(typedIntoList).isEmpty();
            assertThat(list.getSelectedIndex()).isEqualTo(-1);
        } finally {
            manager.removeKeyEventDispatcher(shortcuts);
            dispose(window);
        }
    }

    // ── moving, checking, clearing ──────────────────────────────────────────

    @Test
    void arrowsMoveAndEnterChecksBeforeMovingOn() throws Exception {
        digit(1);
        key(KeyEvent.VK_RIGHT);
        assertThat(frame.currentIndex()).isEqualTo(1);
        key(KeyEvent.VK_LEFT);
        assertThat(frame.currentIndex()).isZero();

        // Enter checks the answer on show (option "a" is wrong for question 1).
        enter();
        assertThat(stateOf(0)).isEqualTo(QuestionNavigator.State.WRONG);
        assertThat(frame.currentIndex()).isZero();

        // With nothing left to check, Enter carries on.
        enter();
        assertThat(frame.currentIndex()).isEqualTo(1);
        enter();
        assertThat(frame.currentIndex()).isEqualTo(2);
    }

    @Test
    void digitsTypedIntoAnAnswerStayInTheAnswer() throws Exception {
        goTo(4);
        JTextArea answer = all(JTextArea.class).get(0);
        focus(answer);

        digit(4);
        digit(2);
        assertThat(answer.getText()).isEqualTo("42");
        assertThat(frame.responses()).containsEntry("q5", "42");
        assertThat(frame.currentIndex()).isEqualTo(4);

        // Enter checks the answer instead of adding a line to it.
        enter();
        assertThat(answer.getText()).isEqualTo("42");
        assertThat(stateOf(4)).isEqualTo(QuestionNavigator.State.WRONG);
    }

    @Test
    void escapeClearsTheAnswer() throws Exception {
        digit(2);
        key(KeyEvent.VK_ESCAPE);

        assertThat(frame.responses()).doesNotContainKey("q1");
        assertThat(frame.currentIndex()).isZero();
    }

    @Test
    void anOpenDropdownKeepsItsOwnKeys() throws Exception {
        goTo(5);
        JComboBox<?> combo = all(JComboBox.class).get(0);
        focus(combo);

        // The learner opens the list, and the next Down highlights a choice,
        // which already counts as a draft answer.
        openList(combo);
        assertThat(combo.isPopupVisible()).isTrue();
        key(KeyEvent.VK_DOWN);
        assertThat(frame.responses().get("q6")).isEqualTo(Map.of("p1", "r1"));

        // The arrow keys move between questions only while no list is open.
        key(KeyEvent.VK_RIGHT);
        assertThat(combo.isPopupVisible()).isTrue();
        assertThat(frame.currentIndex()).isEqualTo(5);

        // Enter confirms the highlighted choice. It used to check and lock
        // the whole question while the second dropdown was still empty.
        enter();
        assertThat(combo.isPopupVisible()).isFalse();
        assertThat(frame.responses().get("q6")).isEqualTo(Map.of("p1", "r1"));
        assertThat(stateOf(5)).isEqualTo(QuestionNavigator.State.ANSWERED);
        assertThat(frame.currentIndex()).isEqualTo(5);

        // Escape closes the list and leaves the answer alone.
        openList(combo);
        assertThat(combo.isPopupVisible()).isTrue();
        key(KeyEvent.VK_ESCAPE);
        assertThat(combo.isPopupVisible()).isFalse();
        assertThat(frame.responses().get("q6")).isEqualTo(Map.of("p1", "r1"));
        assertThat(frame.currentIndex()).isEqualTo(5);
    }

    @Test
    void aContextMenuKeepsItsOwnKeys() throws Exception {
        // A menu on the answer box leaves the keyboard in the text, so Escape
        // must close the menu instead of wiping the answer under it.
        goTo(4);
        JTextArea answer = all(JTextArea.class).get(0);
        focus(answer);
        digit(4);
        digit(2);
        JPopupMenu menu = new JPopupMenu();
        menu.add("Copy");
        SwingUtilities.invokeAndWait(() -> menu.show(answer, 8, 8));
        assertThat(menu.isVisible()).isTrue();

        key(KeyEvent.VK_ESCAPE);

        assertThat(menu.isVisible()).isFalse();
        assertThat(answer.getText()).isEqualTo("42");
        assertThat(frame.currentIndex()).isEqualTo(4);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Opens the list under a dropdown, as a click on its arrow does. */
    private static void openList(JComboBox<?> combo) throws Exception {
        SwingUtilities.invokeAndWait(() -> combo.setPopupVisible(true));
    }

    private QuestionNavigator.State stateOf(int index) {
        return all(QuestionNavigator.class).get(0).stateOf(index);
    }

    private static JFrame show(JFrame window, JComponent content) throws Exception {
        window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        window.add(content, BorderLayout.CENTER);
        window.setSize(320, 480);
        window.setLocationRelativeTo(null);
        SwingUtilities.invokeAndWait(() -> window.setVisible(true));
        assumeTrue(await(window::isActive, 5000), "the test window must hold the keyboard");
        return window;
    }

    /** Sends a key the way the operating system does: pressed, typed, released. */
    private static void key(int keyCode, char keyChar) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            Component focus = manager.getFocusOwner();
            assumeTrue(focus != null, "a component must hold the keyboard");
            long now = System.currentTimeMillis();
            manager.dispatchEvent(new KeyEvent(focus, KeyEvent.KEY_PRESSED, now, 0, keyCode, keyChar));
            if (keyChar != KeyEvent.CHAR_UNDEFINED) {
                manager.dispatchEvent(new KeyEvent(focus, KeyEvent.KEY_TYPED, now, 0,
                        KeyEvent.VK_UNDEFINED, keyChar));
            }
            manager.dispatchEvent(new KeyEvent(focus, KeyEvent.KEY_RELEASED, now, 0, keyCode, keyChar));
        });
    }

    /** Sends a key that types no character, such as an arrow or Escape. */
    private static void key(int keyCode) throws Exception {
        key(keyCode, NONE);
    }

    private static void digit(int digit) throws Exception {
        key(KeyEvent.VK_0 + digit, (char) ('0' + digit));
    }

    private static void enter() throws Exception {
        key(KeyEvent.VK_ENTER, '\n');
    }

    /** Hands the keyboard to a component, or skips the test saying why it could not. */
    private static void focus(Component component) throws Exception {
        assertThat(component).as("component to give the keyboard to").isNotNull();
        boolean given = await(() -> holdsKeyboardOrRequestsIt(component), 3000)
                && await(component::isFocusOwner, 3000);
        if (!given) {
            Window window = SwingUtilities.getWindowAncestor(component);
            KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            System.out.println("Skipped: the keyboard could not be given to the "
                    + component.getClass().getSimpleName() + ": showing=" + component.isShowing()
                    + ", windowActive=" + (window != null && window.isActive())
                    + ", focusOwner=" + manager.getFocusOwner());
        }
        assumeTrue(given, "the component must be able to hold the keyboard");
    }

    /**
     * Asking again for a component that already holds the keyboard is
     * refused, so the request is only made where it is needed.
     */
    private static boolean holdsKeyboardOrRequestsIt(Component component) {
        return component.isFocusOwner() || component.requestFocusInWindow();
    }

    private static boolean await(BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean[] value = {false};
            SwingUtilities.invokeAndWait(() -> value[0] = condition.getAsBoolean());
            if (value[0]) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    private <T extends Component> List<T> all(Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(frame.getContentPane(), type, found);
        return found;
    }

    private static <T extends Component> void collect(Container root, Class<T> type, List<T> found) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) {
                found.add(type.cast(component));
            }
            if (component instanceof Container container) {
                collect(container, type, found);
            }
        }
    }

    private List<JRadioButton> radios() {
        return all(JRadioButton.class);
    }

    private List<JCheckBox> checkBoxes() {
        return all(JCheckBox.class);
    }

    private Component questionText() {
        return all(JEditorPane.class).get(0);
    }

    private void click(String buttonText) throws Exception {
        AbstractButton button = all(AbstractButton.class).stream()
                .filter(candidate -> buttonText.equals(candidate.getText()))
                .findFirst().orElse(null);
        assertThat(button).as("button '%s'", buttonText).isNotNull();
        SwingUtilities.invokeAndWait(button::doClick);
    }

    private void goTo(int index) throws Exception {
        QuestionNavigator navigator = all(QuestionNavigator.class).get(0);
        SwingUtilities.invokeAndWait(() -> navigator.questionList().setSelectedIndex(index));
    }

    /**
     * Clicks a menu item. Menu items sit in a popup that is not part of the
     * window's component tree until it opens, so the menu is asked for them.
     */
    private void clickMenuItem(String text) throws Exception {
        JMenuItem wanted = null;
        JMenuBar bar = frame.getJMenuBar();
        for (int i = 0; i < bar.getMenuCount() && wanted == null; i++) {
            for (Component component : bar.getMenu(i).getMenuComponents()) {
                if (component instanceof JMenuItem item && text.equals(item.getText())) {
                    wanted = item;
                }
            }
        }
        assertThat(wanted).as("menu item '%s'", text).isNotNull();
        SwingUtilities.invokeAndWait(wanted::doClick);
    }

    /** Presses and releases the mouse on a row of the list, as a click does. */
    private static void clickRow(JList<?> list, int index) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Rectangle row = list.getCellBounds(index, index);
            Point where = new Point(row.x + 4, row.y + row.height / 2);
            long now = System.currentTimeMillis();
            list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_PRESSED, now, 0,
                    where.x, where.y, 1, false, MouseEvent.BUTTON1));
            list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_RELEASED, now, 0,
                    where.x, where.y, 1, false, MouseEvent.BUTTON1));
            list.dispatchEvent(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, now, 0,
                    where.x, where.y, 1, false, MouseEvent.BUTTON1));
        });
    }

    private static void dispose(JFrame window) throws Exception {
        SwingUtilities.invokeAndWait(window::dispose);
    }

    private static void closeEveryWindow() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window window : Window.getWindows()) {
                window.dispose();
            }
        });
    }
}
