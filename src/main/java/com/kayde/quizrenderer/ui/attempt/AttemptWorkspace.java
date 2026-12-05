package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.UiMetrics;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.FillWidthPanel;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.shell.Actions;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;

/**
 * The working screen of an attempt: the question list, the question or
 * questions on show, the status row, the footer and the menu bar.
 *
 * <p>It is a view over {@link AttemptSession} and reports two things to its
 * owner: an answer changed (so a draft is saved) and the learner asked to
 * submit. The screen is built once per attempt and only the question panel is
 * replaced during navigation, so focus and scroll position stay stable.

 * <p>Stock components only: colours, borders and fonts come from the
 * look-and-feel, so there is no branch for the native Windows theme. The bare
 * keys (1–9, Enter, arrows, Esc) belong to {@link QuizShortcuts} and are not
 * menu accelerators, because an accelerator without a modifier also fires
 * while a text box has the keyboard and would take the digits typed into an
 * answer.
 */
final class AttemptWorkspace extends JPanel {

    private final AttemptSession session;
    private final Runnable onAnswersChanged;
    private final boolean immediateFeedback;

    private final List<JPanel> allSlots = new ArrayList<>();
    private JPanel questionHolder;
    private JPanel allHolder;
    private JScrollPane contentScroll;
    private QuestionNavigator questionNavigator;
    private JLabel answeredLabel;
    private JLabel timerLabel;
    private JButton previous;
    private JButton next;
    private JButton submit;

    private final Action previousAction;
    private final Action nextAction;
    private final Action submitAction;
    private final Action checkAction;
    private final Action clearAction;
    private final Action checkAllAction;
    private final Action allAction;

    private int index;
    private boolean allMode;
    private boolean busy;

    /** Check and Clear follow the question that holds the keyboard. */
    private static final String FOCUS_OWNER = "focusOwner";
    /** Space kept above a question that was jumped to in the all-questions view. */
    private static final int AIR_ABOVE = 16;
    /**
     * Space between questions shown together. They have no boxes, so this gap
     * is what keeps one question's last line apart from the next one's first.
     */
    private static final int QUESTION_GAP = 2 * UiMetrics.SECTION_GAP;
    private final PropertyChangeListener focusTracker = event -> {
        if (allMode) {
            refreshControls();
        }
    };

    /**
     * @param onAnswersChanged an answer changed and should be saved as a draft
     * @param onSubmit         the learner asked to submit the attempt
     */
    AttemptWorkspace(AttemptSession session, Runnable onAnswersChanged, Runnable onSubmit) {
        super(new BorderLayout(0, 10));
        this.session = session;
        this.onAnswersChanged = onAnswersChanged;
        this.immediateFeedback = session.immediateFeedback();

        previousAction = Actions.of(I18n.tr("attempt.previous"), I18n.tr("attempt.previous.tip"), () -> move(-1));
        nextAction = Actions.of(I18n.tr("attempt.next"), I18n.tr("attempt.next.tip"), () -> move(1));
        submitAction = Actions.of(I18n.tr("attempt.submit"), KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK,
                I18n.tr("attempt.submit.tip"), onSubmit::run);
        checkAction = Actions.of(I18n.tr("question.check"), I18n.tr("question.check.tip"),
                () -> checkTarget());
        clearAction = Actions.of(I18n.tr("question.clear"), I18n.tr("question.clear.tip"),
                () -> clearTarget());
        checkAllAction = Actions.of(I18n.tr("question.checkAll"), I18n.tr("question.checkAll.tip"),
                this::checkAll);
        allAction = Actions.toggle(I18n.tr("question.all"), false, this::setAllMode);

        setBorder(BorderFactory.createEmptyBorder(0, 14, 12, 14));
        add(buildCenter(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        showQuestion(index);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        KeyboardFocusManager.getCurrentKeyboardFocusManager()
                .addPropertyChangeListener(FOCUS_OWNER, focusTracker);
    }

    @Override
    public void removeNotify() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager()
                .removePropertyChangeListener(FOCUS_OWNER, focusTracker);
        super.removeNotify();
    }

    /** The window menu, built from the same actions as the footer buttons. */
    JMenuBar menuBar() {
        JMenu quiz = new JMenu(I18n.tr("attempt.menu"));
        quiz.setMnemonic(KeyEvent.VK_Q);
        quiz.add(new JMenuItem(submitAction));
        quiz.addSeparator();
        quiz.add(new JMenuItem(Actions.of(I18n.tr("common.close"), this::requestClose)));

        JMenu question = new JMenu(I18n.tr("question.menu"));
        question.setMnemonic(KeyEvent.VK_N);
        question.add(new JMenuItem(previousAction));
        question.add(new JMenuItem(nextAction));
        question.addSeparator();
        question.add(new JMenuItem(checkAction));
        question.add(new JMenuItem(clearAction));
        if (immediateFeedback) {
            question.addSeparator();
            question.add(new JMenuItem(checkAllAction));
        }
        question.addSeparator();
        question.add(Actions.checkBox(allAction));

        JMenu help = new JMenu(I18n.tr("attempt.menu.help"));
        help.setMnemonic(KeyEvent.VK_H);
        help.add(new JMenuItem(Actions.of(I18n.tr("shortcuts.open"), this::showShortcuts)));

        JMenuBar bar = new JMenuBar();
        bar.add(quiz);
        bar.add(question);
        bar.add(help);
        return bar;
    }

    // ── layout ──────────────────────────────────────────────────────────────

    private JComponent buildCenter() {
        questionHolder = new FillWidthPanel(new MigLayout("fillx, wrap 1, insets 10", "[grow]"));
        allHolder = new FillWidthPanel(
                new MigLayout("fillx, wrap 1, insets 10, gapy " + QUESTION_GAP, "[grow]"));
        allSlots.clear();
        for (int i = 0; i < session.questionCount(); i++) {
            JPanel slot = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            allHolder.add(slot, "growx");
            allSlots.add(slot);
        }

        contentScroll = Panels.scroll(allMode ? allHolder : questionHolder);
        contentScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        questionNavigator = new QuestionNavigator(session, this::showQuestion);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                sidePane(), contentScroll);
        split.setResizeWeight(0.18);
        split.setDividerLocation(236);
        split.setContinuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());
        return split;
    }

    /** The question list, in a tab beside the notes when the quiz has notes. */
    private JComponent sidePane() {
        List<String> notes = session.quiz().coverNotes();
        if (notes == null || notes.isEmpty()) {
            return questionNavigator;
        }
        // The notes sit straight in a scroll pane, so they wrap at the tab's width.
        MarkdownPane pane = new MarkdownPane(true);
        pane.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        pane.setMarkdown(CoverPanel.numberedList(notes));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(I18n.tr("question.listName"), questionNavigator);
        tabs.addTab(I18n.tr("cover.notes"), Panels.pageScroll(pane));
        return tabs;
    }

    private JComponent buildFooter() {
        answeredLabel = Labels.body(" ");
        timerLabel = new JLabel(" ");
        timerLabel.setFont(Typography.mono());
        timerLabel.setVisible(false);

        previous = new JButton(previousAction);
        previous.setText(I18n.tr("attempt.previous.button"));
        next = new JButton(nextAction);
        next.setText(I18n.tr("attempt.next.button"));
        submit = new JButton(submitAction);

        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.add(Panels.row(answeredLabel, timerLabel), BorderLayout.WEST);
        bar.add(Panels.actions(previous, next, submit), BorderLayout.EAST);
        return bar;
    }

    // ── moving between questions ────────────────────────────────────────────

    /** Goes {@code delta} questions on from the current one. */
    void move(int delta) {
        showQuestion(index + delta);
    }

    void showQuestion(int target) {
        if (target < 0 || target >= session.questionCount()) {
            return;
        }
        index = target;
        if (allMode) {
            bringIntoView(allSlots.get(target));
            questionNavigator.setSelectedIndex(target);
            refreshControls();
            return;
        }
        renderCurrent();
        refresh();
    }

    int currentIndex() {
        return index;
    }

    /** Brings the current question's row, or the question itself, into view. */
    void ensureCurrentQuestionVisible() {
        questionNavigator.ensureSelectedVisible();
        if (allMode && index >= 0 && index < allSlots.size()) {
            bringIntoView(allSlots.get(index));
        }
    }

    /** Scrolls to a question with some air above it, so its first line is not clipped. */
    private static void bringIntoView(JPanel slot) {
        SwingUtilities.invokeLater(() -> {
            Rectangle bounds = slot.getBounds();
            bounds.y -= AIR_ABOVE;
            bounds.height += AIR_ABOVE;
            slot.scrollRectToVisible(bounds);
        });
    }

    private void renderCurrent() {
        if (allMode) {
            return;
        }
        questionHolder.removeAll();
        questionHolder.add(question(index), "growx");
        questionHolder.revalidate();
        questionHolder.repaint();
        contentScroll.getVerticalScrollBar().setValue(0);
        questionNavigator.setSelectedIndex(index);
    }

    private void renderAll() {
        for (int i = 0; i < allSlots.size(); i++) {
            JPanel slot = allSlots.get(i);
            slot.removeAll();
            slot.add(question(i), "growx");
            slot.revalidate();
        }
        allHolder.revalidate();
    }

    /** Replaces one question's panel, keeping the others as they are. */
    private void renderQuestion(int questionIndex) {
        if (allMode) {
            JPanel slot = allSlots.get(questionIndex);
            slot.removeAll();
            slot.add(question(questionIndex), "growx");
            slot.revalidate();
            slot.repaint();
        } else {
            renderCurrent();
        }
    }

    private QuestionPanel question(int questionIndex) {
        return new QuestionPanel(questionIndex + 1, session.question(questionIndex), session,
                this::answersChanged, () -> renderQuestion(questionIndex));
    }

    void setAllMode(boolean value) {
        if (allMode == value) {
            return;
        }
        allMode = value;
        Actions.setSelected(allAction, value);
        contentScroll.setViewportView(allMode ? allHolder : questionHolder);
        if (allMode) {
            renderAll();
        }
        showQuestion(index);
    }

    boolean isAllMode() {
        return allMode;
    }

    // ── answering, checking, clearing ───────────────────────────────────────

    /** An answer changed: reread the marks and the counts, then tell the owner. */
    void answersChanged() {
        refresh();
        onAnswersChanged.run();
    }

    private void checkAll() {
        session.checkAllAnswered();
        if (allMode) {
            renderAll();
        } else {
            renderCurrent();
        }
        answersChanged();
    }

    // ── keys ────────────────────────────────────────────────────────────────

    /** A number key: pick or toggle that option in the question under the keys. */
    void applyDigit(int digit) {
        int target = targetQuestion();
        if (target < 0) {
            return;
        }
        Question question = session.question(target);
        if (session.isGraded(question)) {
            return;
        }
        Object value = QuizShortcuts.responseForDigit(question,
                session.response(question.id()), digit);
        if (value == null) {
            return;
        }
        session.answer(question, value);
        index = target;
        // The question follows its new answer in place. Rebuilding it, as a
        // check or a clear does, made it flicker and change its height at
        // every key press.
        QuestionPanel shown = shownQuestion(target);
        if (shown == null) {
            renderQuestion(target);
        } else {
            shown.followAnswer();
        }
        answersChanged();
    }

    /** The question panel on show for a question, or null when none is on show. */
    private QuestionPanel shownQuestion(int target) {
        Container holder = allMode ? allSlots.get(target) : questionHolder;
        return holder.getComponentCount() > 0 && holder.getComponent(0) instanceof QuestionPanel panel
                ? panel : null;
    }

    /**
     * Enter checks the answer under the cursor. With nothing left to check it
     * moves on instead, which is what the web client does.
     */
    void checkFromKeyboard() {
        if (!checkTarget() && index < session.questionCount() - 1) {
            move(1);
        }
    }

    /** Esc: clear the answer under the cursor. */
    void clearFromKeyboard() {
        clearTarget();
    }

    /** Checks the answer under the cursor; false when there was nothing to check. */
    private boolean checkTarget() {
        int target = targetQuestion();
        if (target < 0 || !canCheck(target)) {
            return false;
        }
        session.markGraded(session.question(target));
        afterEdit(target);
        return true;
    }

    private void clearTarget() {
        int target = targetQuestion();
        if (target < 0 || !canClear(target)) {
            return;
        }
        session.clear(session.question(target));
        afterEdit(target);
    }

    private void afterEdit(int target) {
        index = target;
        renderQuestion(target);
        answersChanged();
    }

    private boolean canCheck(int target) {
        Question question = session.question(target);
        return immediateFeedback && !session.isGraded(question) && session.hasResponse(question);
    }

    private boolean canClear(int target) {
        Question question = session.question(target);
        return !session.isGraded(question) && session.hasResponse(question);
    }

    /**
     * The question a key applies to: the panel holding the keyboard when every
     * question is shown at once, otherwise the current question.
     */
    private int targetQuestion() {
        if (session.questionCount() == 0) {
            return -1;
        }
        if (!allMode) {
            return index;
        }
        Component focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        for (Component candidate = focused; candidate != null; candidate = candidate.getParent()) {
            if (candidate instanceof QuestionPanel panel) {
                return panel.questionIndex();
            }
        }
        return index;
    }

    // ── state of the controls ───────────────────────────────────────────────

    private void refresh() {
        answeredLabel.setText(I18n.tr("attempt.progress",
                session.answeredCount(), session.questionCount()));
        questionNavigator.refreshStates();
        refreshControls();
    }

    /** Feeds the session's state into the actions the menu and the footer share. */
    private void refreshControls() {
        boolean paginated = !allMode;
        boolean last = index >= session.questionCount() - 1;
        boolean showSubmitInRow = paginated && (last || session.allAnswered());
        previous.setVisible(paginated);
        previousAction.setEnabled(!busy && paginated && index > 0);
        next.setVisible(paginated && !showSubmitInRow);
        nextAction.setEnabled(!busy && paginated && !last);
        submit.setVisible(!paginated || showSubmitInRow);
        submitAction.setEnabled(!busy);

        int target = targetQuestion();
        checkAction.setEnabled(!busy && canCheck(target));
        clearAction.setEnabled(!busy && canClear(target));
        checkAllAction.setEnabled(!busy && immediateFeedback && session.hasUncheckedAnswers());
        allAction.setEnabled(!busy);

        JButton defaultButton = !paginated || showSubmitInRow ? submit : next;
        Buttons.makeDefault(SwingUtilities.getRootPane(this), defaultButton);
    }

    /** Disables every command while the attempt is being submitted. */
    void setBusy(boolean value) {
        busy = value;
        refreshControls();
    }

    /** The countdown, hidden until the owner's timer has something to show. */
    JLabel timerLabel() {
        return timerLabel;
    }

    // ── menu items that lead elsewhere ──────────────────────────────────────

    private void requestClose() {
        Window window = SwingUtilities.getWindowAncestor(this);
        if (window != null) {
            window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
        }
    }

    private void showShortcuts() {
        Object[][] keys = {
                {"1–9", I18n.tr("shortcuts.row.digit")},
                {"Enter", I18n.tr("shortcuts.row.enter")},
                {"←  →", I18n.tr("shortcuts.row.arrows")},
                {"Esc", I18n.tr("shortcuts.row.escape")},
                {"Shift+Enter", I18n.tr("shortcuts.row.shiftEnter")},
                {"Ctrl+Enter", I18n.tr("shortcuts.row.ctrlEnter")}
        };
        JTable table = new JTable(keys, new Object[]{I18n.tr("shortcuts.col.key"), I18n.tr("shortcuts.col.effect")}) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.getColumnModel().getColumn(0).setPreferredWidth(96);
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this),
                new JScrollPane(table), I18n.tr("shortcuts.title"), JOptionPane.INFORMATION_MESSAGE);
    }
}
