package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.quiz.QOption;
import com.kayde.quizrenderer.core.quiz.Question;

import javax.swing.JComboBox;
import javax.swing.JPopupMenu;
import javax.swing.MenuSelectionManager;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Keyboard shortcuts while a quiz is open, copied from the web client's
 * {@code use-quiz-shortcuts} hook:
 *
 * <ul>
 *   <li>1–9 pick the n-th option (multiple answer toggles it; true/false is
 *       1 = True, 2 = False)</li>
 *   <li>Enter checks the answer, or carries on to the next question when there
 *       is nothing left to check</li>
 *   <li>← and → go to the previous or next question</li>
 *   <li>Escape clears the answer</li>
 * </ul>
 *
 * <p>A dispatcher rather than an input-map binding, because the rules depend on
 * which component has focus and they have to beat the component's own keys:
 * while the learner types an answer, number keys and arrow keys belong to the
 * text, and Enter checks the answer instead of adding a line break.
 *
 * <p>An open dropdown or menu keeps its own keys, as a native popover does in
 * the web client. A matching question's dropdown sets a draft answer as the
 * highlight moves, so Enter there used to check and lock the whole question
 * while the learner was still choosing.
 */
final class QuizShortcuts implements KeyEventDispatcher {

    /** What a key press asks the attempt window to do. */
    enum Kind { DIGIT, CHECK, PREVIOUS, NEXT, CLEAR, IGNORE }

    record Intent(Kind kind, int digit) {
    }

    private static final Intent IGNORE = new Intent(Kind.IGNORE, 0);

    /** The attempt window side of the shortcuts. */
    interface Actions {
        void digit(int digit);

        void check();

        void previous();

        void next();

        void clear();

        /** False while the cover, a message or the results screen is showing. */
        boolean active();
    }

    private final Actions actions;
    private char suppressedTypedChar;

    QuizShortcuts(Actions actions) {
        this.actions = actions;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            if (suppressedTypedChar != 0 && event.getKeyChar() == suppressedTypedChar) {
                suppressedTypedChar = 0;
                event.consume();
                return true;
            }
            return false;
        }
        if (event.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }
        suppressedTypedChar = 0;
        if (event.isControlDown() || event.isAltDown() || event.isMetaDown()) {
            return false;
        }
        if (!actions.active()) {
            return false;
        }
        Intent intent = intent(event.getKeyCode(), event.isShiftDown(), event.getComponent());
        switch (intent.kind()) {
            case DIGIT:
                suppressTyped(event);
                actions.digit(intent.digit());
                return true;
            case CHECK:
                suppressTyped(event);
                actions.check();
                return true;
            case PREVIOUS:
                actions.previous();
                event.consume();
                return true;
            case NEXT:
                actions.next();
                event.consume();
                return true;
            case CLEAR:
                suppressTyped(event);
                actions.clear();
                return true;
            default:
                return false;
        }
    }

    private void suppressTyped(KeyEvent event) {
        if (!event.isActionKey() && event.getKeyChar() != KeyEvent.CHAR_UNDEFINED) {
            suppressedTypedChar = event.getKeyChar();
        }
        event.consume();
    }

    /**
     * Maps a key press to an action.
     *
     * @param focus the component the key went to; text entry keeps its own
     *              digits, arrows and Escape
     */
    static Intent intent(int keyCode, boolean shiftDown, Component focus) {
        boolean typing = isTextEntry(focus);
        if (popupOwnsKeys(focus)) {
            return IGNORE;
        }
        if (keyCode == KeyEvent.VK_ENTER) {
            // Shift+Enter is the only way to start a new line in a text area
            // once Enter means "check".
            return shiftDown ? IGNORE : new Intent(Kind.CHECK, 0);
        }
        if (keyCode == KeyEvent.VK_ESCAPE) {
            return typing ? IGNORE : new Intent(Kind.CLEAR, 0);
        }
        if (keyCode == KeyEvent.VK_LEFT) {
            return typing ? IGNORE : new Intent(Kind.PREVIOUS, 0);
        }
        if (keyCode == KeyEvent.VK_RIGHT) {
            return typing ? IGNORE : new Intent(Kind.NEXT, 0);
        }
        int digit = digitOf(keyCode);
        if (digit == 0 || typing) {
            return IGNORE;
        }
        return new Intent(Kind.DIGIT, digit);
    }

    /** True for the answer fields: what the learner types is theirs to keep. */
    static boolean isTextEntry(Component component) {
        return component instanceof JTextComponent text && text.isEditable();
    }

    /**
     * True while a dropdown or menu is open: its keys are its own. Enter
     * confirms the highlighted choice, Escape closes the list, and the arrow
     * keys move inside it.
     *
     * <p>Every open popup registers with Swing's menu selection manager, even
     * one on the answer box that leaves the keyboard in the text. A dropdown
     * is also recognised by the box that owns it.
     */
    static boolean popupOwnsKeys(Component component) {
        if (MenuSelectionManager.defaultManager().getSelectedPath().length > 0) {
            return true;
        }
        for (Component at = component; at != null; at = at.getParent()) {
            if (at instanceof JPopupMenu
                    || (at instanceof JComboBox<?> combo && combo.isPopupVisible())) {
                return true;
            }
        }
        return false;
    }

    private static int digitOf(int keyCode) {
        if (keyCode >= KeyEvent.VK_1 && keyCode <= KeyEvent.VK_9) {
            return keyCode - KeyEvent.VK_0;
        }
        if (keyCode >= KeyEvent.VK_NUMPAD1 && keyCode <= KeyEvent.VK_NUMPAD9) {
            return keyCode - KeyEvent.VK_NUMPAD0;
        }
        return 0;
    }

    /**
     * The answer a number key produces, or {@code null} when the key means
     * nothing for this question type (fill-blank, ordering, matching, a digit
     * past the last option).
     */
    static Object responseForDigit(Question question, Object current, int digit) {
        if (question == null || digit < 1 || digit > 9) {
            return null;
        }
        switch (question.type()) {
            case Question.TYPE_SINGLE: {
                List<QOption> options = options(question);
                return digit <= options.size() ? options.get(digit - 1).id() : null;
            }
            case Question.TYPE_MULTIPLE: {
                List<QOption> options = options(question);
                if (digit > options.size()) {
                    return null;
                }
                String id = options.get(digit - 1).id();
                List<String> selected = new ArrayList<>(selectedIds(current));
                if (selected.contains(id)) {
                    selected.remove(id);
                } else {
                    selected.add(id);
                }
                return selected;
            }
            case Question.TYPE_TRUE_FALSE:
                if (digit == 1) {
                    return Boolean.TRUE;
                }
                return digit == 2 ? Boolean.FALSE : null;
            default:
                return null;
        }
    }

    private static List<QOption> options(Question question) {
        return question.options() == null ? List.of() : question.options();
    }

    private static List<String> selectedIds(Object current) {
        if (current instanceof List<?> list) {
            List<String> ids = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof String id) {
                    ids.add(id);
                }
            }
            return ids;
        }
        return List.of();
    }
}
