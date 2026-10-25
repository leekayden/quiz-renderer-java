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
 * The quiz-taking window (web QuizShell + attempt page parity): access-code
 * guard, archived guard, cover screen with notes, countdown timer that only
 * starts after the cover is dismissed, paginated / all-questions modes,
 * progress pills, per-question Check Answer with feedback lock, notes
 * recall, submit with re-scoring, results + review, retake.
 *
 * <p>Layout is a stable skeleton: the header, progress bar and question
 * sidebar are built once per attempt and updated in place; only the question
 * card(s) swap underneath. Nothing above the question area is ever
 * re-created during navigation, so it cannot flicker or vanish.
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

    // Stable skeleton — created once per attempt, updated in place afterwards.
    private JLabel headerTitle;
    private final JLabel timerLabel = new JLabel(" ");
    private JPanel notesPanel;
    private final JLabel progressLabel = new JLabel(" ");
    private final JProgressBar progressBar = new JProgressBar();
    private final JLabel sidebarTitle = new JLabel(" ");
    private final JPanel sidebarList = new JPanel();
    private JPanel questionHolder;
    private final List<JPanel> allHolders = new ArrayList<>();
    private JPanel allHolder;
    private JScrollPane centerScroll;
    private final JButton prevBtn = new JButton("< Previous");
    private final JButton nextBtn = new JButton("Next >");
    private final JButton checkAllBtn = new JButton("Check All Answers");

    private AttemptFrame(MainFrame owner, AppContext ctx) {
        this.owner = owner;
        this.ctx = ctx;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(980, 780);
        setLocationRelativeTo(owner);
        setContentPane(root);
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

    // ── stable main skeleton ─────────────────────────────────────────────

    private void buildMain() {
        headerTitle = Tasks.heading(quiz.title(), 16f);

        // mode + submit buttons
        JToggleButton paginatedBtn = new JToggleButton("Paginated");
        JToggleButton allBtn = new JToggleButton("All questions");
        ButtonGroup modes = new ButtonGroup();
        modes.add(paginatedBtn);
        modes.add(allBtn);
        (allMode ? allBtn : paginatedBtn).setSelected(true);
        paginatedBtn.addActionListener(e -> setAllMode(false));
        allBtn.addActionListener(e -> setAllMode(true));
        JButton submitBtn = new JButton("Submit");
        submitBtn.addActionListener(e -> handleSubmit());

        JPanel topBtns = new JPanel(new MigLayout("insets 0, hidemode 3", "[][][][]"));
        if (quiz.coverNotes() != null && !quiz.coverNotes().isEmpty()) {
            JToggleButton notesBtn = new JToggleButton("Notes");
            notesBtn.setSelected(notesOpen);
            notesBtn.addActionListener(e -> {
                notesOpen = notesBtn.isSelected();
                notesPanel.setVisible(notesOpen);
                notesPanel.revalidate();
            });
            topBtns.add(notesBtn);
        }
        topBtns.add(paginatedBtn);
        topBtns.add(allBtn);
        topBtns.add(submitBtn);

        JPanel headerRow = new JPanel(new MigLayout("fillx, wrap 2, insets 0", "[grow][]"));
        headerRow.add(headerTitle, "growx");
        timerLabel.setVisible(timeRemaining != null);
        headerRow.add(timerLabel, "alignx right, wrap 8");
        headerRow.add(topBtns, "span 2");

        // notes recall panel (hidden unless toggled)
        notesPanel = new JPanel(new MigLayout("fillx, wrap 1, insets 8", "[grow]"));
        notesPanel.setBorder(BorderFactory.createLineBorder(
                UIManager.getColor("Component.borderColor")));
        if (quiz.coverNotes() != null) {
            notesPanel.add(Tasks.heading("Important points", 12f));
            int noteNo = 1;
            for (String note : quiz.coverNotes()) {
                MarkdownPane p = new MarkdownPane();
                p.setFont(p.getFont().deriveFont(11f));
                p.setMarkdown(noteNo + ". " + note);
                notesPanel.add(p, "growx");
                noteNo++;
            }
        }
        notesPanel.setVisible(notesOpen);

        // progress row
        JPanel progressRow = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 2", "[grow]"));
        progressRow.add(progressLabel, "growx");
        progressRow.add(progressBar, "growx, h 6!");

        // question containers
        questionHolder = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        allHolder = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 14", "[grow]"));
        allHolders.clear();
        for (int i = 0; i < quiz.questions().size(); i++) {
            JPanel h = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            allHolder.add(h, "growx");
            allHolders.add(h);
        }

        centerScroll = new JScrollPane(allMode ? allHolder : questionHolder);
        centerScroll.setBorder(BorderFactory.createEmptyBorder());
        centerScroll.getVerticalScrollBar().setUnitIncrement(24);

        // footer navigation
        prevBtn.addActionListener(e -> {
            if (index > 0) {
                index--;
                showQuestion();
            }
        });
        nextBtn.addActionListener(e -> {
            if (index < quiz.questions().size() - 1) {
                index++;
                showQuestion();
            }
        });
        checkAllBtn.addActionListener(e -> checkAll());
        JPanel footBtns = new JPanel(new MigLayout("insets 0, hidemode 3", "[][][]"));
        footBtns.add(checkAllBtn);
        footBtns.add(prevBtn);
        footBtns.add(nextBtn);
        JPanel footerRow = new JPanel(new MigLayout("fillx, insets 0", "[grow][]"));
        footerRow.add(new JLabel(" "), "growx");
        footerRow.add(footBtns, "alignx right");

        // right sidebar: question progress
        sidebarList.setLayout(new FlowLayout(FlowLayout.LEFT, 4, 4));
        JScrollPane sidebarScroll = new JScrollPane(sidebarList);
        sidebarScroll.setBorder(BorderFactory.createEmptyBorder());
        sidebarScroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel sidebar = new JPanel(new MigLayout("fill, wrap 1, insets 12 10", "[grow]", "[][][grow]"));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0,
                UIManager.getColor("Component.borderColor")));
        sidebar.add(Tasks.heading("Questions", 12f), "growx, wrap 4");
        sidebar.add(sidebarTitle, "growx, wrap 6");
        sidebar.add(sidebarScroll, "grow, pushy");

        // assemble
        JPanel left = new JPanel(new MigLayout(
                "fill, insets 14 16 10 16, wrap 1, hidemode 3", "[grow]",
                "[][][][grow][]"));
        left.add(headerRow, "growx");
        left.add(notesPanel, "growx, hidemode 3");
        left.add(progressRow, "growx, gaptop 10");
        left.add(centerScroll, "grow, pushy, gaptop 10");
        left.add(footerRow, "growx, gaptop 8");

        JPanel main = new JPanel(new MigLayout("fill, insets 0", "[grow][200!]", "[grow]"));
        main.add(left, "grow");
        main.add(sidebar, "growy");
        swap(main, "main");

        showQuestion();
        startTimer();
    }

    private void setAllMode(boolean value) {
        if (allMode == value) return;
        allMode = value;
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
        updatePills();
        updateSidebar();
    }

    /** Navigation: re-render the current card and refresh all state bars. */
    private void showQuestion() {
        if (!allMode) {
            renderInto(questionHolder, index);
        }
        updatePills();
        updateSidebar();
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
        head.add(Badges.muted(q.displayType()));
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
        text.setMarkdown(q.text());
        card.add(text, "growx, wrap 8");

        // hint
        if (q.hint() != null && !q.hint().isBlank() && !showFeedback) {
            JToggleButton hintBtn = new JToggleButton("Hint");
            hintBtn.putClientProperty("JButton.buttonType", "flat");
            JPanel hintArea = new JPanel(new MigLayout("fillx, insets 4 8", "[grow]"));
            hintArea.setVisible(false);
            hintArea.setBorder(BorderFactory.createDashedBorder(
                    UIManager.getColor("Component.borderColor")));
            MarkdownPane hintPane = new MarkdownPane();
            hintPane.setFont(hintPane.getFont().deriveFont(11f));
            hintPane.setMarkdown(q.hint());
            hintArea.add(hintPane, "growx");
            hintBtn.addActionListener(e -> {
                hintArea.setVisible(hintBtn.isSelected());
                card.revalidate();
            });
            card.add(hintBtn, "growx, alignx left, wrap 2");
            card.add(hintArea, "growx, hidemode 3, wrap 6");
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
            updatePills();
            updateSidebar();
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
            updatePills();
            updateSidebar();
            saveDraft();
        });
        checkBtn.setVisible(canCheckBase && hasResponse);
        checkBtn.addActionListener(e -> {
            graded.add(q.id());
            renderInto(holder, qIndex);
            updatePills();
            updateSidebar();
        });
        card.add(checkBtn, "gaptop 8");

        // feedback panel
        if (showFeedback) {
            JPanel feedback = new JPanel(new MigLayout("insets 6 10", "[]10[grow]"));
            Color tone = correct ? ThemeManager.success() : ThemeManager.danger();
            feedback.setBackground(ThemeManager.isDark() ? tone.darker().darker() : tone.brighter().brighter());
            feedback.setOpaque(true);
            feedback.add(new JLabel(correct ? "Correct" : "Incorrect") {{
                setForeground(tone);
                setFont(getFont().deriveFont(Font.BOLD, 12f));
            }});
            if (!correct && q.explanation() != null && !q.explanation().isBlank()) {
                MarkdownPane expl = new MarkdownPane();
                expl.setFont(expl.getFont().deriveFont(11f));
                expl.setMarkdown(q.explanation());
                feedback.add(expl, "growx");
            } else {
                feedback.add(new JPanel(), "growx");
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

    // ── progress + sidebar + footer state ────────────────────────────────

    private void updatePills() {
        List<Question> qs = quiz.questions();
        long answered = qs.stream()
                .filter(q -> Answers.hasResponse(q, responses.get(q.id()))).count();
        int pct = qs.isEmpty() ? 0 : (int) (answered * 100 / qs.size());
        progressBar.setValue(pct);
        progressLabel.setText((allMode ? qs.size() + " questions"
                : "Question " + (index + 1) + " of " + qs.size())
                + " · " + pct + "% completed");
    }

    /** Right sidebar: numbered chips colored by state; click to jump. */
    private void updateSidebar() {
        List<Question> qs = quiz.questions();
        long answered = qs.stream()
                .filter(q -> Answers.hasResponse(q, responses.get(q.id()))).count();
        sidebarTitle.setText(answered + " of " + qs.size() + " answered");
        sidebarList.removeAll();
        for (int i = 0; i < qs.size(); i++) {
            Question q = qs.get(i);
            boolean answeredQ = Answers.hasResponse(q, responses.get(q.id()));
            boolean isGraded = graded.contains(q.id());

            JButton chip = new JButton(String.valueOf(i + 1));
            chip.setMargin(new Insets(0, 0, 0, 0));
            chip.setPreferredSize(new Dimension(30, 30));
            chip.setFont(chip.getFont().deriveFont(11f));
            chip.putClientProperty("JButton.buttonType", "flat");
            Color fg = ThemeManager.mutedFg();
            if (isGraded) {
                fg = Answers.isCorrect(q, responses.get(q.id()))
                        ? ThemeManager.success() : ThemeManager.danger();
            } else if (answeredQ) {
                fg = ThemeManager.accent();
            }
            chip.setForeground(fg);
            chip.setToolTipText((i + 1) + ". " + MarkdownPane.plainText(q.text()));
            if (i == index) {
                chip.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ThemeManager.accent(), 1),
                        BorderFactory.createEmptyBorder(2, 6, 2, 6)));
            } else {
                chip.setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 7));
            }
            final int target = i;
            chip.addActionListener(e -> {
                if (allMode) {
                    centerScroll.setViewportView(allHolder);
                    SwingUtilities.invokeLater(() ->
                            allHolders.get(target).scrollRectToVisible(new Rectangle(0, 0, 10, 10)));
                } else {
                    index = target;
                    showQuestion();
                }
            });
            sidebarList.add(chip);
        }
        sidebarList.revalidate();
        sidebarList.repaint();
    }

    private void updateFooter() {
        boolean immediate = QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault());
        prevBtn.setVisible(!allMode);
        nextBtn.setVisible(!allMode);
        prevBtn.setEnabled(index > 0);
        nextBtn.setEnabled(index < quiz.questions().size() - 1);
        checkAllBtn.setVisible(allMode && immediate);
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
        JPanel cover = new JPanel(new MigLayout("fill, insets 24, wrap 1", "[grow]"));
        JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 20", "[grow]"));
        card.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));

        card.add(Tasks.muted("BEFORE YOU START"), "wrap 4");
        card.add(Tasks.heading(quiz.title(), 18f), "wrap 4");
        if (quiz.description() != null && !quiz.description().isBlank()) {
            MarkdownPane d = new MarkdownPane();
            d.setMarkdown(quiz.description());
            card.add(d, "growx, wrap 6");
        }
        card.add(Tasks.heading("Important points", 13f), "wrap 6");
        int i = 1;
        for (String note : quiz.coverNotes()) {
            JPanel row = new JPanel(new MigLayout("insets 4 8", "[]10[grow]"));
            row.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")));
            row.add(Tasks.muted(String.valueOf(i)));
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
        card.add(Tasks.muted(meta), "wrap 10");
        JButton start = new JButton("Start Quiz");
        start.addActionListener(e -> {
            coverVisible = false;
            buildMain();
        });
        card.add(start, "alignx right");
        cover.add(card, "growx, aligny top");
        swap(cover, "cover");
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
