package com.kayde.quizrenderer.ui.views;

import com.kayde.quizrenderer.core.db.AttemptDao;
import com.kayde.quizrenderer.core.db.QuizDao;
import com.kayde.quizrenderer.core.quiz.Answers;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.core.quiz.QuizJson;
import com.kayde.quizrenderer.core.quiz.Scoring;
import com.kayde.quizrenderer.core.quiz.Shuffle;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.MainFrame;
import com.kayde.quizrenderer.ui.answer.AnswerEditors;
import com.kayde.quizrenderer.ui.components.Badges;
import com.kayde.quizrenderer.ui.components.MarkdownPane;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.theme.ThemeManager;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;

/**
 * Quiz-taking window with access guards, a persistent question navigator,
 * draft saving, timed attempts, grading, submission, review, and retakes.
 */
public final class AttemptFrame extends JFrame {

    private final MainFrame owner;
    private final AppContext ctx;
    private final QuizDao quizDao = new QuizDao();
    private final AttemptDao attemptDao = new AttemptDao();

    private QuizDao.QuizDetail detail;
    private QuizJson quiz;
    private String attemptId;          // "guest-…" for guests
    private boolean guest;
    private int startIndex;            // open directly at a question (harness)

    private final Map<String, Object> responses = new LinkedHashMap<>();
    private final Set<String> graded = new HashSet<>();
    private int index = 0;
    private boolean allMode = false;
    private boolean submitted = false;
    private Integer timeRemaining;     // null = no limit
    private javax.swing.Timer timer;
    private boolean coverVisible = false;
    private boolean notesOpen = false;
    private boolean submitting;

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    // Stable attempt layout; only question content is replaced during navigation.
    private JLabel headerTitle;
    private final JLabel timerLabel = new JLabel(" ");
    private JPanel notesPanel;
    private final JLabel progressLabel = new JLabel(" ");
    private final JLabel pctLabel = new JLabel(" ");
    private final JProgressBar progressBar = new JProgressBar();
    private final DefaultListModel<Integer> questionListModel = new DefaultListModel<>();
    private final JList<Integer> questionList = new JList<>(questionListModel);
    private boolean adjustingQuestionSelection;
    private JPanel questionHolder;
    private final List<JPanel> allHolders = new ArrayList<>();
    private JPanel allHolder;
    private JScrollPane centerScroll;
    private JCheckBox allQuestionsToggle;
    private JButton notesToggle;
    private final JButton prevBtn = new JButton("Previous");
    private final JButton nextBtn = new JButton("Next");
    private final JButton submitBtn = new JButton("Submit");
    private final JButton checkAllBtn = new JButton("Check All Answers");

    private AttemptFrame(MainFrame owner, AppContext ctx) {
        this.owner = owner;
        this.ctx = ctx;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(980, 780);
        setMinimumSize(new Dimension(760, 580));
        setLocationRelativeTo(owner);
        setContentPane(root);

        configureQuestionNavigation();
        submitBtn.addActionListener(e -> handleSubmit());
        checkAllBtn.addActionListener(e -> checkAll());
        prevBtn.addActionListener(e -> {
            if (index > 0) {
                index--;
                showQuestion();
            }
        });
        nextBtn.addActionListener(e -> {
            if (quiz != null && index < quiz.questions().size() - 1) {
                index++;
                showQuestion();
            }
        });
    }

    private void configureQuestionNavigation() {
        questionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        questionList.setFixedCellHeight(56);
        questionList.getAccessibleContext().setAccessibleName("Question navigator");
        questionList.getAccessibleContext().setAccessibleDescription(
                "Choose a question to navigate directly to it.");
        questionList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                                                          int row, boolean selected,
                                                          boolean hasFocus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, value, row, selected, hasFocus);
                if (quiz == null || !(value instanceof Integer number)
                        || number < 1 || number > quiz.questions().size()) {
                    return label;
                }
                Question question = quiz.questions().get(number - 1);
                String prompt = MarkdownPane.plainText(question.text());
                if (prompt.length() > 42) prompt = prompt.substring(0, 42) + "…";
                String state = questionStatus(question);
                label.setText("<html><b>" + number + ". " + escapeHtml(prompt)
                        + "</b><br>" + state + "</html>");
                label.setToolTipText(MarkdownPane.plainText(question.text()) + " · " + state);
                label.setBorder(BorderFactory.createEmptyBorder(5, 9, 5, 7));
                return label;
            }
        });
        questionList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || adjustingQuestionSelection || quiz == null) return;
            Integer selected = questionList.getSelectedValue();
            if (selected == null) return;
            int target = selected - 1;
            if (allMode) {
                if (target >= 0 && target < allHolders.size()) {
                    SwingUtilities.invokeLater(() ->
                            allHolders.get(target).scrollRectToVisible(
                                    allHolders.get(target).getBounds()));
                }
            } else if (target != index) {
                index = target;
                showQuestion();
            }
        });
    }

    private String questionStatus(Question question) {
        if (graded.contains(question.id())) {
            return Answers.isCorrect(question, responses.get(question.id()))
                    ? "Checked · correct" : "Checked · incorrect";
        }
        return Answers.hasResponse(question, responses.get(question.id()))
                ? "Answered" : "Needs answer";
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static void open(MainFrame frame, AppContext ctx, String quizId, String attemptId) {
        open(frame, ctx, quizId, attemptId, 0);
    }

    public static void open(MainFrame frame, AppContext ctx, String quizId,
                            String attemptId, int startIndex) {
        AttemptFrame f = new AttemptFrame(frame, ctx);
        f.startIndex = startIndex;
        f.boot(quizId, attemptId);
    }

    // ── boot: guards then load ───────────────────────────────────────────

    private void boot(String quizId, String requestedAttemptId) {
        root.removeAll();
        root.add(loading("Loading quiz…"), "loading");
        cards.show(root, "loading");
        setVisible(true);

        guest = !ctx.isLoggedIn();
        Tasks.run("Load quiz", () -> quizDao.findDetail(quizId), d -> {
            detail = d;
            if (detail == null) {
                showInfo("Quiz not found.");
                return;
            }
            if (Expiry.isExpired(detail.row().expiresAt())) {
                showArchived();
                return;
            }
            if (!accessAllowed()) {
                askAccessCode();
                return;
            }
            start(requestedAttemptId);
        }, err -> showInfo("Could not load quiz: " + err.getMessage()));
    }

    private boolean accessAllowed() {
        if (detail.row().accessCode() == null) return true;
        if (ctx.isLoggedIn() && ctx.user().isAdmin()) return true;
        return ctx.isUnlocked(detail.row().id());
    }

    private void askAccessCode() {
        JPanel panel = new JPanel(new MigLayout("wrap 1", "300!"));
        panel.add(new JLabel("<html><b>" + detail.row().title() + "</b> is protected by an access code.</html>"));
        JPasswordField field = new JPasswordField();
        panel.add(field, "growx");
        int ok = JOptionPane.showConfirmDialog(this, panel, "Access code required",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) {
            dispose();
            return;
        }
        String code = new String(field.getPassword());
        if (code.trim().equals(detail.row().accessCode().trim())) {
            ctx.markUnlocked(detail.row().id());
            start(null);
        } else {
            JOptionPane.showMessageDialog(this, "Incorrect access code.", "Access code",
                    JOptionPane.ERROR_MESSAGE);
            askAccessCode();
        }
    }

    private void showArchived() {
        JPanel p = new JPanel(new MigLayout("fill, insets 30, wrap 1", "[grow]"));
        p.add(Tasks.heading("Quiz archived", 16f), "alignx center, wrap 6");
        p.add(Tasks.muted(detail.row().title()), "alignx center, wrap 4");
        p.add(Tasks.muted("This quiz expired on " + Expiry.formatDate(detail.row().expiresAt())
                + ". New attempts are disabled."), "alignx center, wrap 10");
        JButton back = new JButton("Back to quiz");
        back.addActionListener(e -> {
            dispose();
            owner.openQuizDetail(detail.row().id());
        });
        p.add(back, "alignx center");
        swap(p, "archived");
    }

    private void showInfo(String message) {
        JPanel p = new JPanel(new MigLayout("fill, insets 30"));
        p.add(Tasks.muted(message), "alignx center, aligny center");
        swap(p, "info");
    }

    private JPanel loading(String message) {
        JPanel p = new JPanel(new MigLayout("fill, insets 30"));
        p.add(Tasks.muted(message), "alignx center, aligny center");
        return p;
    }

    // ── start: resolve/create attempt, shuffle, build UI ─────────────────

    private void start(String requestedAttemptId) {
        Tasks.run("Start attempt", () -> {
            if (guest) {
                return new AttemptDao.AttemptRow("guest-" + detail.row().id() + "-" + System.currentTimeMillis(),
                        null, detail.row().id(), "IN_PROGRESS", null, Map.of(),
                        java.time.Instant.now(), null);
            }
            if (requestedAttemptId != null) {
                AttemptDao.AttemptRow row = attemptDao.find(requestedAttemptId);
                if (row != null && "IN_PROGRESS".equals(row.status())) return row;
            }
            AttemptDao.AttemptRow open = attemptDao.findInProgress(ctx.user().id(), detail.row().id());
            if (open != null) return open;
            return attemptDao.create(ctx.user().id(), detail.row().id());
        }, attempt -> {
            attemptId = attempt.id();
            boolean resuming = !guest && !attempt.responses().isEmpty();
            responses.putAll(attempt.responses());

            QuizJson raw = detail.quizJson();
            String seed = guest ? "guest-" + detail.row().id() : attemptId;
            List<Question> questions = raw.shuffleQuestionsOrDefault()
                    ? Shuffle.shuffleQuestions(raw.questions(), seed)
                    : raw.questions();
            String mode = detail.row().feedbackMode() == null
                    ? raw.feedbackModeOrDefault()
                    : detail.row().feedbackMode().toLowerCase();
            quiz = new QuizJson(raw.id(), detail.row().title(), detail.row().description(),
                    raw.coverNotes(), mode, raw.timeLimit(), raw.shuffleQuestions(),
                    raw.shuffleOptions(), questions);
            setTitle(quiz.title() + " · Attempt");
            timeRemaining = (quiz.timeLimit() != null && quiz.timeLimit() > 0)
                    ? quiz.timeLimit().intValue() : null;
            index = Math.max(0, Math.min(startIndex, questions.size() - 1));

            coverVisible = quiz.coverNotes() != null && !quiz.coverNotes().isEmpty()
                    && !(resuming && !responses.isEmpty())
                    && startIndex == 0;
            if (coverVisible) {
                buildCover();
            } else {
                buildMain();
            }
        }, err -> showInfo("Could not start attempt: " + err.getMessage()));
    }

    // ── stable main attempt layout ───────────────────────────────────────

    private void buildMain() {
        headerTitle = Tasks.heading(quiz.title(), 15f);

        // ── header row: title · timer · notes · submit (border-b) ────────
        timerLabel.setFont(ThemeManager.mono(timerLabel.getFont(), 13f));
        timerLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(
                        timeRemaining != null && timeRemaining < 60
                                ? ThemeManager.danger() : UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(3, 10, 3, 10)));
        timerLabel.setVisible(timeRemaining != null);

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerRight.setOpaque(false);
        headerRight.add(timerLabel);
        JPanel headerRow = new JPanel(new MigLayout("fillx, wrap 2, insets 0", "[grow][]"));
        headerRow.add(headerTitle, "growx");
        headerRow.add(headerRight, "aligny center, wrap 8");
        headerRow.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                UIManager.getColor("Component.borderColor")));

        // Quiz notes stay available throughout the attempt.
        notesPanel = new JPanel(new MigLayout("fillx, wrap 1, insets 10, gapy 4", "[grow]"));
        notesPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder()));
        notesPanel.setBackground(UIManager.getColor("Panel.background"));
        if (quiz.coverNotes() != null) {
            JLabel notesHead = Tasks.heading("Quiz notes", 12f);
            notesHead.setFont(notesHead.getFont().deriveFont(Font.PLAIN, 10.5f));
            notesPanel.add(notesHead, "growx, gapbottom 2");
            int noteNo = 1;
            for (String note : quiz.coverNotes()) {
                MarkdownPane p = new MarkdownPane();
                p.setFont(p.getFont().deriveFont(11.5f));
                p.setMarkdown(noteNo + ". " + note);
                notesPanel.add(p, "growx");
                noteNo++;
            }
        }
        notesPanel.setVisible(notesOpen);

        JPanel viewOptions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        viewOptions.setOpaque(false);
        allQuestionsToggle = new JCheckBox("Show all questions");
        allQuestionsToggle.setSelected(allMode);
        allQuestionsToggle.addActionListener(e -> setAllMode(allQuestionsToggle.isSelected()));
        viewOptions.add(allQuestionsToggle);
        if (quiz.coverNotes() != null && !quiz.coverNotes().isEmpty()) {
            notesToggle = new JButton(notesOpen ? "Hide quiz notes" : "Show quiz notes");
            notesToggle.putClientProperty("JButton.buttonType", "flat");
            notesToggle.addActionListener(e -> {
                notesOpen = !notesOpen;
                notesPanel.setVisible(notesOpen);
                notesToggle.setText(notesOpen ? "Hide quiz notes" : "Show quiz notes");
                if (notesPanel.getParent() != null) notesPanel.getParent().revalidate();
                notesPanel.repaint();
            });
            viewOptions.add(notesToggle);
        } else {
            notesToggle = null;
        }

        // ── progress row ────────────────────────────────────────────────
        progressBar.setBorderPainted(false);
        progressLabel.setFont(progressLabel.getFont().deriveFont(Font.PLAIN, 11.5f));
        progressLabel.setForeground(ThemeManager.mutedFg());
        pctLabel.setFont(pctLabel.getFont().deriveFont(Font.PLAIN, 11.5f));
        pctLabel.setForeground(ThemeManager.mutedFg());
        JPanel progressHead = new JPanel(new BorderLayout());
        progressHead.setOpaque(false);
        progressHead.add(progressLabel, BorderLayout.WEST);
        JPanel pctRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        pctRight.setOpaque(false);
        pctRight.add(pctLabel);
        progressHead.add(pctRight, BorderLayout.EAST);
        JPanel progressRow = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 2", "[grow]"));
        progressRow.add(progressHead, "growx");
        progressRow.add(progressBar, "growx, h 6!");

        // ── question containers (track viewport width — never h-scroll) ──
        questionHolder = new FillWidthPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        allHolder = new FillWidthPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 14", "[grow]"));
        allHolders.clear();
        for (int i = 0; i < quiz.questions().size(); i++) {
            JPanel h = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            allHolder.add(h, "growx");
            allHolders.add(h);
        }

        centerScroll = new JScrollPane(allMode ? allHolder : questionHolder);
        centerScroll.setBorder(BorderFactory.createEmptyBorder());
        centerScroll.getVerticalScrollBar().setUnitIncrement(24);

        questionListModel.clear();
        for (int i = 1; i <= quiz.questions().size(); i++) {
            questionListModel.addElement(i);
        }
        JPanel navigationHeader = new JPanel(new BorderLayout());
        navigationHeader.setOpaque(false);
        navigationHeader.add(Tasks.heading("Questions", 12f), BorderLayout.WEST);
        navigationHeader.add(Tasks.muted(quiz.questions().size() + " total"),
                BorderLayout.EAST);
        JPanel questionNavigation = new JPanel(new BorderLayout(0, 6));
        questionNavigation.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1,
                        UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(0, 0, 0, 10)));
        questionNavigation.add(navigationHeader, BorderLayout.NORTH);
        JScrollPane questionListScroll = new JScrollPane(questionList);
        questionListScroll.setBorder(BorderFactory.createEmptyBorder());
        questionListScroll.getVerticalScrollBar().setUnitIncrement(20);
        questionNavigation.add(questionListScroll, BorderLayout.CENTER);

        // ── footer: Previous / Next / Submit ─────────────────────────────
        JPanel footBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footBtns.setOpaque(false);
        footBtns.add(prevBtn);
        footBtns.add(nextBtn);
        footBtns.add(submitBtn);
        JPanel footerRow = new JPanel(new BorderLayout());
        footerRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(8, 0, 0, 0)));
        footerRow.add(checkAllBtn, BorderLayout.WEST);
        footerRow.add(footBtns, BorderLayout.EAST);

        // ── assemble: fixed controls, question navigator, scrolling content ─
        JPanel northStack = new JPanel(new MigLayout("fillx, wrap 1, insets 12 0 6 0, hidemode 3",
                "[grow]"));
        northStack.add(headerRow, "growx");
        northStack.add(notesPanel, "growx, hidemode 3, gaptop 8");
        northStack.add(viewOptions, "alignx left, gaptop 6");
        northStack.add(progressRow, "growx, gaptop 8");

        JPanel main = new JPanel(new BorderLayout(0, 8));
        main.setBorder(BorderFactory.createEmptyBorder(0, 12, 10, 12));
        main.add(northStack, BorderLayout.NORTH);
        JSplitPane questionSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT, questionNavigation, centerScroll);
        questionSplit.setResizeWeight(0.22);
        questionSplit.setDividerLocation(205);
        questionSplit.setContinuousLayout(true);
        questionSplit.setBorder(BorderFactory.createEmptyBorder());
        main.add(questionSplit, BorderLayout.CENTER);
        main.add(footerRow, BorderLayout.SOUTH);
        swap(main, "main");

        getRootPane().setDefaultButton(submitBtn);
        showQuestion();
        startTimer();
        SwingUtilities.invokeLater(main::revalidate);
    }

    /** Panel that always fills its scroll-pane viewport width (no h-scroll). */
    private static final class FillWidthPanel extends JPanel implements Scrollable {
        FillWidthPanel(MigLayout layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 100;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private void setAllMode(boolean value) {
        if (allMode == value) return;
        allMode = value;
        if (allQuestionsToggle != null && allQuestionsToggle.isSelected() != value) {
            allQuestionsToggle.setSelected(value);
        }
        if (allMode) renderAllQuestions();
        centerScroll.setViewportView(allMode ? allHolder : questionHolder);
        showQuestion();
    }

    private void renderAllQuestions() {
        for (int i = 0; i < quiz.questions().size(); i++) {
            renderInto(allHolders.get(i), i);
        }
    }

    private void checkAll() {
        for (Question q : quiz.questions()) {
            if (Answers.hasResponse(q, responses.get(q.id()))) {
                graded.add(q.id());
            }
        }
        if (allMode) {
            renderAllQuestions();
        } else {
            renderInto(questionHolder, index);
        }
        updateQuestionProgress();
    }

    /** Navigation: re-render the current card and refresh all state bars. */
    private void showQuestion() {
        if (!allMode) {
            renderInto(questionHolder, index);
        }
        updateQuestionProgress();
        updateFooter();
        centerScroll.getVerticalScrollBar().setValue(0);
    }

    // ── question card ────────────────────────────────────────────────────

    private void renderInto(JPanel holder, int qIndex) {
        holder.removeAll();
        Question q = quiz.questions().get(qIndex);
        boolean isGraded = graded.contains(q.id());
        boolean showFeedback = QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault())
                && isGraded && responses.containsKey(q.id());
        boolean correct = showFeedback && Answers.isCorrect(q, responses.get(q.id()));

        holder.setBorder(BorderFactory.createLineBorder(
                showFeedback ? (correct ? ThemeManager.success() : ThemeManager.danger())
                        : UIManager.getColor("Component.borderColor")));

        JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 14, hidemode 3", "[grow]"));

        // header row
        JPanel head = new JPanel(new MigLayout("insets 0", "[]8[][][grow][]"));
        head.setOpaque(false);
        head.add(new JLabel("Q" + (qIndex + 1)) {{
            setFont(getFont().deriveFont(Font.BOLD, 12f));
            setForeground(ThemeManager.mutedFg());
        }});
        head.add(Badges.muted(q.displayType().toUpperCase()));
        if (q.pointsOrDefault() != 1) {
            head.add(Badges.muted(q.pointsOrDefault() + " pts"));
        }
        head.add(new JPanel(), "growx");
        JButton clearBtn = new JButton("Clear");
        clearBtn.putClientProperty("JButton.buttonType", "flat");
        clearBtn.setToolTipText("Clear draft response");
        head.add(clearBtn);
        card.add(head, "growx, gapbottom 6");

        // question text
        MarkdownPane text = new MarkdownPane();
        text.setFont(text.getFont().deriveFont(13f));
        text.setMarkdown(q.text() == null ? ""
                : q.text().replace("{{blank}}", "______"));
        card.add(text, "growx, wrap 8");

        // Keep hints visible until immediate feedback is revealed.
        if (q.hint() != null && !q.hint().isBlank() && !showFeedback) {
            JPanel hintArea = new JPanel(new MigLayout("fillx, insets 6 10", "[][grow]"));
            hintArea.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            JLabel hintLabel = new JLabel("Hint:");
            hintLabel.setFont(hintLabel.getFont().deriveFont(Font.BOLD, 11.5f));
            hintLabel.setForeground(ThemeManager.mutedFg());
            hintArea.add(hintLabel);
            MarkdownPane hintPane = new MarkdownPane();
            hintPane.setFont(hintPane.getFont().deriveFont(11.5f));
            hintPane.setMarkdown(q.hint());
            hintArea.add(hintPane, "growx");
            card.add(hintArea, "growx, wrap 8");
        }

        // answer editor — responses update state in place, never re-render the card
        boolean canCheckBase = QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault())
                && !isGraded;
        JButton checkBtn = new JButton("Check Answer");
        checkBtn.setVisible(false);
        JComponent editor = AnswerEditors.create(q, responses.get(q.id()), resp -> {
            if (isGraded) return;
            responses.put(q.id(), resp);
            boolean has = Answers.hasResponse(q, responses.get(q.id()));
            clearBtn.setEnabled(has);
            checkBtn.setVisible(canCheckBase && has);
            holder.revalidate();
            holder.repaint();
            updateQuestionProgress();
            saveDraft();
        });
        if (showFeedback) {
            disableDeep(editor);
        }
        card.add(editor, "growx, gaptop 4");

        // dynamic button state
        boolean hasResponse = Answers.hasResponse(q, responses.get(q.id()));
        clearBtn.setEnabled(hasResponse && !isGraded);
        clearBtn.addActionListener(e -> {
            if (isGraded) return;
            responses.remove(q.id());
            clearBtn.setEnabled(false);
            checkBtn.setVisible(false);
            holder.revalidate();
            holder.repaint();
            updateQuestionProgress();
            saveDraft();
        });
        checkBtn.setVisible(canCheckBase && hasResponse);
        checkBtn.addActionListener(e -> {
            graded.add(q.id());
            renderInto(holder, qIndex);
            updateQuestionProgress();
        });
        card.add(checkBtn, "gaptop 8");

        // feedback panel — tinted box: Correct/Incorrect + explanation below
        if (showFeedback) {
            JPanel feedback = new JPanel(new MigLayout("fillx, wrap 1, insets 8 12", "[grow]"));
            Color tone = correct ? ThemeManager.success() : ThemeManager.danger();
            feedback.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(tone),
                    BorderFactory.createEmptyBorder(6, 8, 6, 8)));
            feedback.setOpaque(false);
            JLabel verdict = new JLabel(correct ? "Correct" : "Incorrect") {{
                setForeground(tone);
                setFont(getFont().deriveFont(Font.BOLD, 12f));
            }};
            feedback.add(verdict, "growx");
            if (!correct && q.explanation() != null && !q.explanation().isBlank()) {
                MarkdownPane expl = new MarkdownPane();
                expl.setFont(expl.getFont().deriveFont(11.5f));
                expl.setMarkdown(q.explanation());
                expl.setForeground(UIManager.getColor("Label.foreground"));
                feedback.add(expl, "growx, gaptop 2");
            }
            card.add(feedback, "growx, gaptop 8");
        }

        holder.add(card, "growx");
        holder.revalidate();
        holder.repaint();
    }

    private static void disableDeep(JComponent c) {
        c.setEnabled(false);
        for (int i = 0; i < c.getComponentCount(); i++) {
            if (c.getComponent(i) instanceof JComponent child) disableDeep(child);
        }
    }

    // ── progress, question navigation, and footer state ──────────────────

    private void updateQuestionProgress() {
        List<Question> qs = quiz.questions();
        long answered = qs.stream()
                .filter(q -> Answers.hasResponse(q, responses.get(q.id()))).count();
        int pct = qs.isEmpty() ? 0 : (int) (answered * 100 / qs.size());
        progressBar.setValue(pct);
        progressLabel.setText((allMode ? qs.size() + " questions"
                : "Question " + (index + 1) + " of " + qs.size()));
        pctLabel.setText(answered + " of " + qs.size() + " answered");
        questionList.repaint();
        if (index >= 0 && index < questionListModel.size()
                && questionList.getSelectedIndex() != index) {
            adjustingQuestionSelection = true;
            questionList.setSelectedIndex(index);
            questionList.ensureIndexIsVisible(index);
            adjustingQuestionSelection = false;
        }
    }

    private void updateFooter() {
        boolean immediate = QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault());
        boolean paginated = !allMode;
        prevBtn.setVisible(paginated);
        nextBtn.setVisible(paginated);
        prevBtn.setEnabled(index > 0);
        boolean last = index >= quiz.questions().size() - 1;
        // Once every question has an answer — or we're on the last question —
        // "Next" makes way for Submit so the user can finish right away.
        boolean allAttempted = quiz.questions().stream()
                .allMatch(q -> Answers.hasResponse(q, responses.get(q.id())));
        boolean showFooterSubmit = paginated && (last || allAttempted);
        nextBtn.setVisible(paginated && !showFooterSubmit);
        submitBtn.setVisible(!paginated || showFooterSubmit);
        submitBtn.setText("Submit quiz");
        checkAllBtn.setVisible(!paginated && immediate);
        getRootPane().setDefaultButton(
                !paginated || showFooterSubmit ? submitBtn : nextBtn);
    }

    private void startTimer() {
        stopTimer();
        if (timeRemaining == null || submitted || coverVisible) return;
        int m = timeRemaining / 60;
        int s = timeRemaining % 60;
        timerLabel.setText(String.format("%02d:%02d", m, s));
        timer = new javax.swing.Timer(1000, e -> {
            timeRemaining--;
            if (timeRemaining <= 0) {
                timerLabel.setText("00:00");
                stopTimer();
                if (!submitted) handleSubmit();
                return;
            }
            int mm = timeRemaining / 60;
            int ss = timeRemaining % 60;
            timerLabel.setText(String.format("%02d:%02d", mm, ss));
            if (timeRemaining < 60) {
                timerLabel.setForeground(ThemeManager.danger());
            }
        });
        timer.start();
    }

    private void stopTimer() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
    }

    private void saveDraft() {
        if (guest || submitted) return;
        attemptDao.saveDraft(attemptId, responses);
    }

    // ── cover screen ─────────────────────────────────────────────────────

    private void buildCover() {
        JPanel cover = new FillWidthPanel(new MigLayout("fillx, insets 24, wrap 1", "[grow]"));
        JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 20", "[grow]"));
        card.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));

        card.add(Tasks.muted("BEFORE YOU START"), "wrap 4");
        card.add(Tasks.heading(quiz.title(), 18f), "wrap 4");
        if (quiz.description() != null && !quiz.description().isBlank()) {
            MarkdownPane d = new MarkdownPane();
            d.setMarkdown(quiz.description());
            card.add(d, "growx, wrap 6");
        }
        card.add(Tasks.heading("Important points", 13f), "wrap 8");
        int i = 1;
        for (String note : quiz.coverNotes()) {
            JPanel row = new JPanel(new MigLayout("insets 8 10", "[][grow]"));
            row.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
            JLabel no = Tasks.muted(String.valueOf(i));
            no.setFont(no.getFont().deriveFont(Font.BOLD, 11f));
            no.setVerticalAlignment(SwingConstants.TOP);
            row.add(no, "w 18!");
            MarkdownPane p = new MarkdownPane();
            p.setMarkdown(note);
            row.add(p, "growx");
            card.add(row, "growx, gapbottom 4");
            i++;
        }
        String meta = quiz.questions().size() + " questions"
                + (timeRemaining != null ? " · " + (timeRemaining / 60)
                + " min time limit (starts when you begin)" : "")
                + " · Notes stay available via the Notes button";
        JButton start = new JButton("Start Quiz");
        start.addActionListener(e -> {
            coverVisible = false;
            buildMain();
        });
        getRootPane().setDefaultButton(start);
        JPanel bottom = new JPanel(new BorderLayout(12, 0));
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(10, 0, 0, 0)));
        JLabel metaLabel = Tasks.muted(meta);
        bottom.add(metaLabel, BorderLayout.CENTER);
        bottom.add(start, BorderLayout.EAST);
        card.add(bottom, "growx, gaptop 8");
        cover.add(card, "growx, aligny top");
        // Long cover-note lists overflow the window; make the whole cover scroll.
        JScrollPane coverScroll = new JScrollPane(cover);
        coverScroll.setBorder(BorderFactory.createEmptyBorder());
        coverScroll.getVerticalScrollBar().setUnitIncrement(24);
        swap(coverScroll, "cover");
    }

    // ── submit + results ────────────────────────────────────────────────

    private void handleSubmit() {
        if (submitting || submitted) return;
        submitting = true;
        int unanswered = (int) quiz.questions().stream()
                .filter(q -> !Answers.hasResponse(q, responses.get(q.id()))).count();
        if (unanswered > 0) {
            int ok = JOptionPane.showConfirmDialog(this,
                    unanswered + " question(s) have no answer. Submit anyway?",
                    "Submit", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) {
                submitting = false;
                return;
            }
        }
        doSubmit();
    }

    private void doSubmit() {
        stopTimer();
        submitted = true;
        Scoring.Score local = Scoring.scoreAttempt(quiz, responses);

        Tasks.run("Submit", () -> {
            if (guest) {
                return new Object[]{local.score(), local.correctCount(), null, null};
            }
            try {
                AttemptDao.SubmitResult result = attemptDao.submit(
                        ctx.user().id(), attemptId, quiz, responses);
                // External quizzes: queue the signed result webhook.
                com.kayde.quizrenderer.core.external.DeliveryService.Outcome delivery = null;
                if (detail.row().sourceApp() != null) {
                    try {
                        delivery = new com.kayde.quizrenderer.core.external.DeliveryService(ctx.config)
                                .queueResultDelivery(attemptId);
                    } catch (Exception ignored) {
                    }
                }
                ResultsPanel.Delivery panelDelivery = delivery == null ? null
                        : new ResultsPanel.Delivery(delivery.status(), delivery.app());
                return new Object[]{result.score(), result.correctCount(), null, panelDelivery};
            } catch (IllegalStateException alreadySubmitted) {
                throw alreadySubmitted;
            } catch (Exception dbError) {
                // Connection lost: queue the attempt offline like the web app's
                // IndexedDB fallback; it syncs as SYNCED_FROM_OFFLINE later.
                try {
                    new com.kayde.quizrenderer.core.offline.UplinkService()
                            .saveOfflineAttempt(detail.row().id(), responses, quiz,
                                    java.time.Instant.now());
                    return new Object[]{local.score(), local.correctCount(), "offline", null};
                } catch (Exception localError) {
                    throw dbError;
                }
            }
        }, data -> {
            double score = (Double) data[0];
            int correct = (Integer) data[1];
            String mode = (String) data[2];
            ResultsPanel.Delivery delivery = (ResultsPanel.Delivery) data[3];
            showResults(score, correct, delivery, null, "offline".equals(mode));
        }, err -> {
            JOptionPane.showMessageDialog(this,
                    "Submission failed: " + err.getMessage()
                            + "\n\nYour answers are kept in this window.",
                    "Submit", JOptionPane.ERROR_MESSAGE);
            submitted = false;
            submitting = false;
            startTimer();
        });
    }

    private void showResults(double score, int correctCount,
                             ResultsPanel.Delivery delivery, String returnHref, boolean offline) {
        JPanel wrap = new JPanel(new MigLayout("fill, insets 16", "[grow]"));
        JScrollPane scroll = new JScrollPane(new ResultsPanel(
                quiz, detail.row().id(), responses, score, correctCount, guest, offline,
                delivery, returnHref, "Retake Quiz",
                this::retake,
                () -> {
                    dispose();
                    owner.showView(guest ? MainFrame.View.QUIZZES : MainFrame.View.DASHBOARD);
                },
                () -> {
                    dispose();
                    owner.openQuizDetail(detail.row().id());
                }));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        wrap.add(scroll, "grow");
        swap(wrap, "results");
    }

    private void retake() {
        responses.clear();
        graded.clear();
        index = 0;
        submitted = false;
        submitting = false;
        timeRemaining = (quiz.timeLimit() != null && quiz.timeLimit() > 0)
                ? quiz.timeLimit().intValue() : null;
        Tasks.run("Retake", () -> {
            if (guest) {
                return "guest-" + detail.row().id() + "-" + System.currentTimeMillis();
            }
            return attemptDao.create(ctx.user().id(), detail.row().id()).id();
        }, newAttemptId -> {
            attemptId = newAttemptId;
            // Reshuffle with the new attempt seed.
            QuizJson raw = detail.quizJson();
            List<Question> questions = raw.shuffleQuestionsOrDefault()
                    ? Shuffle.shuffleQuestions(raw.questions(), attemptId)
                    : raw.questions();
            quiz = new QuizJson(raw.id(), quiz.title(), quiz.description(), raw.coverNotes(),
                    quiz.feedbackMode(), raw.timeLimit(), raw.shuffleQuestions(),
                    raw.shuffleOptions(), questions);
            buildMain();
        }, err -> showInfo("Could not start retake: " + err.getMessage()));
    }

    // ── plumbing ─────────────────────────────────────────────────────────

    private void swap(JComponent panel, String name) {
        root.removeAll();
        root.add(panel, name);
        cards.show(root, name);
        root.revalidate();
        root.repaint();
    }
}
