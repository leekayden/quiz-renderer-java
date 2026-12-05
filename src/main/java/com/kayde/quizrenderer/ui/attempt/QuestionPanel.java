package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.answer.AnswerEditors;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.theme.Typography;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.Color;

/**
 * One question: its prompt, an optional hint, the answer editor, the check
 * and clear buttons, and once checked the verdict.
 *
 * <p>Stock components at look-and-feel defaults, with no border of their own,
 * so a question sits straight on the window background. The editor stays in
 * place while the learner types, so focus never jumps; it is replaced only
 * after a check or a clear.
 */
final class QuestionPanel extends JPanel {

    private final JButton check = new JButton(I18n.tr("question.check"));
    private final JButton clear = new JButton(I18n.tr("question.clearButton"));
    private final JPanel actions = Panels.row(check, clear);
    private final JComponent editor;
    private final int questionIndex;

    private final AttemptSession session;
    private final Question question;
    private final Runnable onDirty;
    private final Runnable onRerender;

    QuestionPanel(int index, Question question, AttemptSession session,
                  Runnable onDirty, Runnable onRerender) {
        super(new MigLayout("fillx, wrap 1, insets 0, hidemode 3", "[grow]"));
        this.session = session;
        this.question = question;
        this.questionIndex = index - 1;
        this.onDirty = onDirty;
        this.onRerender = onRerender;

        boolean graded = session.isGraded(question);
        boolean showFeedback = session.immediateFeedback() && graded
                && session.responses().containsKey(question.id());
        boolean correct = showFeedback && Answers.isCorrect(question, session.response(question.id()));

        // Points only matter where they are not the default.
        if (question.pointsOrDefault() != 1) {
            add(Labels.muted(points()), "gapbottom 4");
        }

        MarkdownPane text = new MarkdownPane(true);
        text.setMarkdown(question.text() == null ? ""
                : question.text().replace("{{blank}}", "______"));
        add(text, "growx");

        if (question.hint() != null && !question.hint().isBlank() && !showFeedback) {
            add(hint(), "growx, gaptop 10");
        }

        editor = AnswerEditors.create(question, session.response(question.id()), this::answerChanged);
        if (graded || showFeedback) {
            disableDeep(editor);
        }
        add(editor, "growx, gaptop 10");

        check.addActionListener(e -> checkAnswer());
        clear.addActionListener(e -> clearAnswer());
        add(actions, "gaptop 10");
        showActions();

        if (showFeedback) {
            add(feedback(correct), "growx, gaptop 10");
        }
    }

    private String points() {
        double points = question.pointsOrDefault();
        String number = java.text.NumberFormat.getInstance(I18n.locale()).format(points);
        return points == Math.rint(points)
                ? I18n.plural("question.points", (long) points)
                : I18n.tr("question.points.other", number);
    }

    private JPanel hint() {
        JPanel panel = Panels.group(I18n.tr("question.hint"));
        MarkdownPane pane = new MarkdownPane(true);
        pane.setMarkdown(question.hint());
        panel.add(pane, "span, growx");
        return panel;
    }

    private JPanel feedback(boolean correct) {
        Color tone = correct ? Palette.success() : Palette.danger();
        JPanel panel = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 2", "[grow]"));
        panel.add(Labels.of(correct ? I18n.tr("question.correct") : I18n.tr("question.incorrect"), Typography.bold(), tone), "growx");
        if (!correct && question.explanation() != null && !question.explanation().isBlank()) {
            MarkdownPane explanation = new MarkdownPane(true);
            explanation.setMarkdown(question.explanation());
            panel.add(explanation, "growx");
        }
        return panel;
    }

    /** Each button is enabled, and on show, only while it has something to do. */
    private void showActions() {
        boolean graded = session.isGraded(question);
        boolean hasResponse = session.hasResponse(question);
        boolean canCheck = session.immediateFeedback() && !graded && hasResponse;
        check.setEnabled(canCheck);
        check.setVisible(canCheck);
        clear.setEnabled(hasResponse && !graded);
        clear.setVisible(hasResponse && !graded);
        actions.setVisible(canCheck || clear.isVisible());
    }

    private void answerChanged(Object value) {
        if (session.isGraded(question)) {
            return;
        }
        session.answer(question, value);
        refresh();
        onDirty.run();
    }

    /**
     * The answer changed somewhere else, as with a number key: the editor
     * follows it in place. Nothing is rebuilt, so the question keeps its size
     * and does not flicker while the learner changes their mind.
     */
    void followAnswer() {
        AnswerEditors.show(editor, session.response(question.id()));
        refresh();
    }

    /** The buttons follow the answer, and the panel lays itself out again. */
    private void refresh() {
        showActions();
        revalidate();
        repaint();
    }

    private void clearAnswer() {
        if (session.isGraded(question)) {
            return;
        }
        session.clear(question);
        onDirty.run();
        onRerender.run();
    }

    private void checkAnswer() {
        if (session.isGraded(question) || !session.hasResponse(question)) {
            return;
        }
        check.setEnabled(false);
        session.markGraded(question);
        onDirty.run();
        onRerender.run();
    }

    /** Zero-based position of this panel's question in the attempt. */
    int questionIndex() {
        return questionIndex;
    }

    static void disableDeep(JComponent component) {
        component.setEnabled(false);
        for (int i = 0; i < component.getComponentCount(); i++) {
            if (component.getComponent(i) instanceof JComponent child) {
                disableDeep(child);
            }
        }
    }
}
