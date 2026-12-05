package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shortcut map copied from the web client's {@code use-quiz-shortcuts}:
 * number keys answer, Enter checks, the arrow keys move between questions.
 * The rules that matter are which key does what, and when a shortcut must keep
 * its hands off the learner's typing.
 */
class QuizShortcutsTest {

    private static final List<QOption> THREE_OPTIONS = List.of(
            new QOption("a", "Alpha"), new QOption("b", "Beta"), new QOption("c", "Gamma"));

    private static Question question(String type, List<QOption> options) {
        return new Question("q1", type, "Prompt", null, null, null, options,
                null, null, null, null, null, null, null, null, null);
    }

    // ── number keys ─────────────────────────────────────────────────────────

    @Test
    void aNumberKeyPicksThatOption() {
        Question single = question(Question.TYPE_SINGLE, THREE_OPTIONS);

        assertThat(QuizShortcuts.responseForDigit(single, null, 1)).isEqualTo("a");
        assertThat(QuizShortcuts.responseForDigit(single, null, 3)).isEqualTo("c");
    }

    @Test
    void aNumberPastTheLastOptionDoesNothing() {
        Question single = question(Question.TYPE_SINGLE, THREE_OPTIONS);

        assertThat(QuizShortcuts.responseForDigit(single, null, 4)).isNull();
        assertThat(QuizShortcuts.responseForDigit(single, "a", 9)).isNull();
    }

    @Test
    void numberKeysToggleEachMultipleChoiceOption() {
        Question multiple = question(Question.TYPE_MULTIPLE, THREE_OPTIONS);

        Object first = QuizShortcuts.responseForDigit(multiple, null, 1);
        assertThat(first).isEqualTo(List.of("a"));

        Object second = QuizShortcuts.responseForDigit(multiple, first, 2);
        assertThat(second).isEqualTo(List.of("a", "b"));

        Object again = QuizShortcuts.responseForDigit(multiple, second, 1);
        assertThat(again).isEqualTo(List.of("b"));
    }

    @Test
    void trueFalseMapsOneAndTwo() {
        Question trueFalse = question(Question.TYPE_TRUE_FALSE, null);

        assertThat(QuizShortcuts.responseForDigit(trueFalse, null, 1)).isEqualTo(Boolean.TRUE);
        assertThat(QuizShortcuts.responseForDigit(trueFalse, null, 2)).isEqualTo(Boolean.FALSE);
        assertThat(QuizShortcuts.responseForDigit(trueFalse, null, 3)).isNull();
    }

    @Test
    void typedAnswerQuestionTypesIgnoreNumberKeys() {
        assertThat(QuizShortcuts.responseForDigit(
                question(Question.TYPE_SHORT_ANSWER, null), null, 1)).isNull();
        assertThat(QuizShortcuts.responseForDigit(
                question(Question.TYPE_FILL_BLANK, null), null, 1)).isNull();
        assertThat(QuizShortcuts.responseForDigit(
                question(Question.TYPE_ORDERING, null), null, 1)).isNull();
        assertThat(QuizShortcuts.responseForDigit(
                question(Question.TYPE_MATCHING, null), null, 1)).isNull();
    }

    // ── which key means what ────────────────────────────────────────────────

    @Test
    void theNumbersAndArrowsMapToTheirActions() {
        Component page = new JPanel();

        assertThat(QuizShortcuts.intent(KeyEvent.VK_2, false, page))
                .isEqualTo(new QuizShortcuts.Intent(QuizShortcuts.Kind.DIGIT, 2));
        assertThat(QuizShortcuts.intent(KeyEvent.VK_NUMPAD3, false, page))
                .isEqualTo(new QuizShortcuts.Intent(QuizShortcuts.Kind.DIGIT, 3));
        assertThat(QuizShortcuts.intent(KeyEvent.VK_LEFT, false, page).kind())
                .isEqualTo(QuizShortcuts.Kind.PREVIOUS);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_RIGHT, false, page).kind())
                .isEqualTo(QuizShortcuts.Kind.NEXT);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ESCAPE, false, page).kind())
                .isEqualTo(QuizShortcuts.Kind.CLEAR);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_0, false, page).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
    }

    @Test
    void enterChecksTheAnswer() {
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ENTER, false, new JPanel()).kind())
                .isEqualTo(QuizShortcuts.Kind.CHECK);
        // In the answer box too: the check button is a long way from the text.
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ENTER, false, new JTextArea()).kind())
                .isEqualTo(QuizShortcuts.Kind.CHECK);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ENTER, false, new JTextField()).kind())
                .isEqualTo(QuizShortcuts.Kind.CHECK);
    }

    @Test
    void shiftEnterIsLeftToTheTextArea() {
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ENTER, true, new JTextArea()).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
    }

    @Test
    void typingKeepsItsDigitsArrowsAndEscape() {
        Component typing = new JTextArea();

        assertThat(QuizShortcuts.intent(KeyEvent.VK_1, false, typing).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_LEFT, false, typing).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_RIGHT, false, typing).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_ESCAPE, false, typing).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
        assertThat(QuizShortcuts.intent(KeyEvent.VK_2, false, new JTextField()).kind())
                .isEqualTo(QuizShortcuts.Kind.IGNORE);
    }

    @Test
    void aReadOnlyTextComponentIsNotTyping() {
        JTextArea readOnly = new JTextArea();
        readOnly.setEditable(false);

        assertThat(QuizShortcuts.intent(KeyEvent.VK_3, false, readOnly).kind())
                .isEqualTo(QuizShortcuts.Kind.DIGIT);
    }

    @Test
    void anOpenMenuKeepsItsOwnKeys() {
        JMenuItem item = new JMenuItem("First choice");
        JPopupMenu menu = new JPopupMenu();
        menu.add(item);

        assertThat(QuizShortcuts.popupOwnsKeys(item)).isTrue();
        assertThat(QuizShortcuts.popupOwnsKeys(new JButton("Next"))).isFalse();
        assertThat(QuizShortcuts.popupOwnsKeys(new JComboBox<String>())).isFalse();
        assertThat(QuizShortcuts.popupOwnsKeys(null)).isFalse();

        for (int key : new int[] {KeyEvent.VK_ENTER, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT,
                KeyEvent.VK_ESCAPE, KeyEvent.VK_2}) {
            assertThat(QuizShortcuts.intent(key, false, item).kind())
                    .as("key %s inside an open menu", key)
                    .isEqualTo(QuizShortcuts.Kind.IGNORE);
        }
    }

    // ── the dispatcher ──────────────────────────────────────────────────────

    private static final class Recorder implements QuizShortcuts.Actions {
        final List<String> calls = new ArrayList<>();
        boolean active = true;

        @Override
        public void digit(int digit) {
            calls.add("digit:" + digit);
        }

        @Override
        public void check() {
            calls.add("check");
        }

        @Override
        public void previous() {
            calls.add("previous");
        }

        @Override
        public void next() {
            calls.add("next");
        }

        @Override
        public void clear() {
            calls.add("clear");
        }

        @Override
        public boolean active() {
            return active;
        }
    }

    private static KeyEvent press(Component source, int keyCode) {
        return press(source, keyCode, 0);
    }

    private static KeyEvent press(Component source, int keyCode, int modifiers) {
        return new KeyEvent(source, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                modifiers, keyCode, KeyEvent.CHAR_UNDEFINED);
    }

    @Test
    void theDispatcherRunsTheActionAndConsumesTheKey() {
        Recorder recorder = new Recorder();
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);

        assertThat(shortcuts.dispatchKeyEvent(press(new JPanel(), KeyEvent.VK_3))).isTrue();

        assertThat(recorder.calls).containsExactly("digit:3");
    }

    @Test
    void theDispatcherLeavesATypedDigitAlone() {
        Recorder recorder = new Recorder();
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);

        assertThat(shortcuts.dispatchKeyEvent(press(new JTextArea(), KeyEvent.VK_3))).isFalse();

        assertThat(recorder.calls).isEmpty();
    }

    @Test
    void theDispatcherDoesNothingWhileTheWorkspaceIsHidden() {
        Recorder recorder = new Recorder();
        recorder.active = false;
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);

        assertThat(shortcuts.dispatchKeyEvent(press(new JPanel(), KeyEvent.VK_ENTER))).isFalse();

        assertThat(recorder.calls).isEmpty();
    }

    @Test
    void modifierCombinationsBelongToTheSystem() {
        Recorder recorder = new Recorder();
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);

        assertThat(shortcuts.dispatchKeyEvent(
                press(new JPanel(), KeyEvent.VK_1, InputEvent.CTRL_DOWN_MASK))).isFalse();

        assertThat(recorder.calls).isEmpty();
    }

    @Test
    void keyReleasedIsIgnored() {
        Recorder recorder = new Recorder();
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);
        JPanel page = new JPanel();
        KeyEvent released = new KeyEvent(page, KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(), 0, KeyEvent.VK_ENTER, KeyEvent.CHAR_UNDEFINED);

        assertThat(shortcuts.dispatchKeyEvent(released)).isFalse();

        assertThat(recorder.calls).isEmpty();
    }

    @Test
    void pairedKeyTypedAfterHandledDigitIsConsumedSoListsDoNotTypeaheadJump() {
        Recorder recorder = new Recorder();
        QuizShortcuts shortcuts = new QuizShortcuts(recorder);
        JPanel page = new JPanel();

        KeyEvent pressed4 = new KeyEvent(page, KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, KeyEvent.VK_4, '4');
        KeyEvent typed4 = new KeyEvent(page, KeyEvent.KEY_TYPED,
                System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, '4');
        KeyEvent typedLater = new KeyEvent(new JTextField(), KeyEvent.KEY_TYPED,
                System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, 'a');

        assertThat(shortcuts.dispatchKeyEvent(pressed4)).isTrue();
        assertThat(shortcuts.dispatchKeyEvent(typed4)).isTrue();
        assertThat(shortcuts.dispatchKeyEvent(typedLater)).isFalse();
        assertThat(recorder.calls).containsExactly("digit:4");
    }
}
