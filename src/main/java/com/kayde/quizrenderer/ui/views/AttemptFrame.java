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
import java.awt.event.*;
import java.util.*;
import java.util.List;

/**
 * The quiz-taking window (web QuizShell + attempt page parity): access-code
 * guard, archived guard, cover screen with notes, countdown timer that only
 * starts after the cover is dismissed, paginated / all-questions modes,
 * progress pills, per-question Check Answer with feedback lock, notes
 * recall, submit with re-scoring, results + review, retake.
 */
public final class AttemptFrame extends JFrame {

    private final MainFrame owner;
    private final AppContext ctx;
    private final QuizDao quizDao = new QuizDao();
    private final AttemptDao attemptDao = new AttemptDao();

    private QuizDao.QuizDetail detail;
    private QuizJson quiz;             // processed: shuffled, title, feedbackMode
    private String attemptId;          // "guest-…" for guests
    private boolean guest;
    private boolean resuming;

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
    private final JLabel timerLabel = new JLabel(" ");
    private final JPanel pillsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
    private final JProgressBar progress = new JProgressBar();
    private final JLabel progressLabel = new JLabel(" ");
    private final JPanel questionHolder = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));

    private AttemptFrame(MainFrame owner, AppContext ctx) {
        this.owner = owner;
        this.ctx = ctx;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(920, 760);
        setLocationRelativeTo(owner);
        setContentPane(root);
    }

    public static void open(MainFrame frame, AppContext ctx, String quizId, String attemptId) {
        AttemptFrame f = new AttemptFrame(frame, ctx);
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
            resuming = !guest && !attempt.responses().isEmpty();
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

            coverVisible = quiz.coverNotes() != null && !quiz.coverNotes().isEmpty()
                    && !(resuming && !responses.isEmpty());
            buildMain();
        }, err -> showInfo("Could not start attempt: " + err.getMessage()));
    }

    // ── main UI ──────────────────────────────────────────────────────────

    private void buildMain() {
        if (coverVisible) {
            buildCover();
            return;
        }
        JPanel main = new JPanel(new MigLayout("fill, insets 16, wrap 1", "[grow]", "[][][grow][]"));
        main.add(buildHeader(), "growx");
        main.add(buildPills(), "growx, gaptop 8");

        JScrollPane scroll = new JScrollPane(allMode ? buildAllQuestions() : buildPaginated());
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        main.add(scroll, "grow, pushy, gaptop 8");
        main.add(buildFooter(), "growx");
        swap(main, "main");
        renderQuestion();
        startTimer();
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new MigLayout("fillx, insets 0", "[grow][]"));
        header.add(Tasks.heading(quiz.title(), 16f), "growx, wrap");

        JPanel right = new JPanel(new MigLayout("insets 0, wrap", "[]"));
        timerLabel.setFont(ThemeManager.mono(timerLabel.getFont(), 14f));
        timerLabel.setVisible(timeRemaining != null);
        right.add(timerLabel, "alignx right");

        JPanel buttons = new JPanel(new MigLayout("insets 0", "[][]"));
        if (quiz.coverNotes() != null && !quiz.coverNotes().isEmpty()) {
            JToggleButton notes = new JToggleButton("Notes");
            notes.addActionListener(e -> {
                notesOpen = notes.isSelected();
                buildMain();
            });
            if (notesOpen) notes.setSelected(true);
            buttons.add(notes);
        }
        JToggleButton paginated = new JToggleButton("Paginated");
        JToggleButton all = new JToggleButton("All questions");
        ButtonGroup modes = new ButtonGroup();
        modes.add(paginated);
        modes.add(all);
        (allMode ? all : paginated).setSelected(true);
        paginated.addActionListener(e -> {
            allMode = false;
            buildMain();
        });
        all.addActionListener(e -> {
            allMode = true;
            buildMain();
        });
        buttons.add(paginated);
        buttons.add(all);
        JButton submit = new JButton("Submit");
        submit.addActionListener(e -> handleSubmit());
        buttons.add(submit);
        right.add(buttons, "alignx right");
        header.add(right, "flowy, aligny top");

        if (notesOpen && quiz.coverNotes() != null) {
            JPanel notesPanel = new JPanel(new MigLayout("fillx, wrap 1, insets 8", "[grow]"));
            notesPanel.setBorder(BorderFactory.createLineBorder(
                    UIManager.getColor("Component.borderColor")));
            notesPanel.add(Tasks.heading("Important points", 12f));
            int i = 1;
            for (String note : quiz.coverNotes()) {
                MarkdownPane p = new MarkdownPane();
                p.setFont(p.getFont().deriveFont(11f));
                p.setMarkdown(i + ". " + note);
                notesPanel.add(p, "growx");
                i++;
            }
            // Return both header and notes as a compound panel
            JPanel both = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            both.setOpaque(false);
            both.add(header);
            both.add(notesPanel, "growx, gaptop 6");
            return both;
        }
        return header;
    }

    private JComponent buildPills() {
        JPanel wrap = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        wrap.setOpaque(false);
        pillsPanel.setOpaque(false);
        pillsPanel.removeAll();
        progress.setStringPainted(false);
        progress.setPreferredSize(new Dimension(0, 6));
        wrap.add(progressLabel, "growx, wrap 2");
        wrap.add(progress, "growx, wrap 4");
        wrap.add(pillsPanel, "growx");
        return wrap;
    }

    private JComponent buildPaginated() {
        JPanel p = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
        p.add(questionHolder, "growx");
        return p;
    }

    private JComponent buildAllQuestions() {
        JPanel p = new JPanel(new MigLayout("fillx, wrap 1, insets 0, gapy 12", "[grow]"));
        for (int i = 0; i < quiz.questions().size(); i++) {
            JPanel holder = new JPanel(new MigLayout("fillx, wrap 1, insets 0", "[grow]"));
            holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            p.add(holder, "growx");
            holder.putClientProperty("qIndex", i);
        }
        return p;
    }

    private JComponent buildFooter() {
        JPanel footer = new JPanel(new MigLayout("fillx", "[grow][]"));
        footer.setOpaque(false);
        JLabel hint = Tasks.muted(" ");
        footer.add(hint, "growx");
        if (!allMode) {
            JButton prev = new JButton("‹ Previous");
            prev.setEnabled(index > 0);
            prev.addActionListener(e -> {
                index--;
                renderQuestion();
                buildMain();
            });
            JButton next = new JButton("Next ›");
            boolean allAnswered = quiz.questions().stream()
                    .allMatch(q -> Answers.hasResponse(q, responses.get(q.id())));
            boolean isLast = index == quiz.questions().size() - 1;
            JButton submit = new JButton("Submit");
            submit.addActionListener(e -> handleSubmit());
            if (isLast || allAnswered) {
                footer.add(submit, "gapright 6");
            } else {
                next.addActionListener(e -> {
                    index++;
                    renderQuestion();
                    buildMain();
                });
                footer.add(next, "gapright 6");
            }
            footer.add(prev);
        }
        return footer;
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
                + (timeRemaining != null ? " · " + (timeRemaining / 60) + " min time limit (starts when you begin)" : "")
                + " · Notes stay available via the Notes button";
        card.add(Tasks.muted(meta), "wrap 10");
        JButton start = new JButton("▶ Start Quiz");
        start.addActionListener(e -> {
            coverVisible = false;
            buildMain();
        });
        card.add(start, "alignx right");
        cover.add(card, "growx, aligny top");
        swap(cover, "cover");
    }

    // ── question rendering ───────────────────────────────────────────────

    private void renderQuestion() {
        renderInto(questionHolder, index);
    }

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

        JPanel card = new JPanel(new MigLayout("fillx, wrap 1, insets 14", "[grow]"));

        // header row
        JPanel head = new JPanel(new MigLayout("insets 0", "[]8[][][grow]"));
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
        if (!isGraded) {
            JButton clear = new JButton("Clear");
            clear.putClientProperty("JButton.buttonType", "flat");
            clear.setToolTipText("Clear draft response");
            clear.setEnabled(Answers.hasResponse(q, responses.get(q.id())));
            clear.addActionListener(e -> {
                responses.remove(q.id());
                renderInto(holder, qIndex);
                updatePills();
            });
            head.add(clear);
        }
        card.add(head, "growx, gaptop 0, gapbottom 6");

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

        // answer editor (locked after check)
        JComponent editor = AnswerEditors.create(q, responses.get(q.id()), resp -> {
            if (isGraded) return;
            responses.put(q.id(), resp);
            updatePills();
            if (!allMode) renderInto(holder, qIndex); // refresh Clear enabled state
            saveDraft();
        });
        if (showFeedback) {
            disableDeep(editor);
        }
        card.add(editor, "growx, gaptop 4");

        // check answer / feedback
        boolean canCheck = QuizJson.FEEDBACK_IMMEDIATE.equals(quiz.feedbackModeOrDefault())
                && !isGraded && Answers.hasResponse(q, responses.get(q.id()));
        if (canCheck) {
            JButton check = new JButton("Check Answer");
            check.addActionListener(e -> {
                graded.add(q.id());
                renderInto(holder, qIndex);
                updatePills();
            });
            card.add(check, "gaptop 8");
        }
        if (showFeedback) {
            JPanel feedback = new JPanel(new MigLayout("insets 6 10", "[]10[grow]"));
            Color tone = correct ? ThemeManager.success() : ThemeManager.danger();
            feedback.setBackground(ThemeManager.isDark() ? tone.darker().darker() : tone.brighter().brighter());
            feedback.setOpaque(true);
            feedback.add(new JLabel(correct ? "✓ Correct" : "✕ Incorrect") {{
                setForeground(tone);
                setFont(getFont().deriveFont(Font.BOLD, 12f));
            }});
            if (!correct && q.explanation() != null && !q.explanation().isBlank()) {
                MarkdownPane expl = new MarkdownPane();
                expl.setFont(expl.getFont().deriveFont(11f));
                expl.setMarkdown(q.explanation());
                feedback.add(expl, "growx");
            } else if (correct) {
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

    // ── pills + timer ────────────────────────────────────────────────────

    private void updatePills() {
        pillsPanel.removeAll();
        List<Question> qs = quiz.questions();
        for (int i = 0; i < qs.size(); i++) {
            Question q = qs.get(i);
            boolean answered = Answers.hasResponse(q, responses.get(q.id()));
            boolean isGraded = graded.contains(q.id());
            boolean isCurrent = i == index;
            JButton pill = new JButton(String.valueOf(i + 1));
            pill.setMargin(new Insets(0, 4, 0, 4));
            pill.setFont(pill.getFont().deriveFont(10f));
            pill.putClientProperty("JButton.buttonType", "flat");
            if (isGraded) {
                pill.setForeground(Answers.isCorrect(q, responses.get(q.id()))
                        ? ThemeManager.success() : ThemeManager.danger());
            } else if (answered) {
                pill.setForeground(ThemeManager.accent());
            } else {
                pill.setForeground(ThemeManager.mutedFg());
            }
            if (isCurrent) {
                pill.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ThemeManager.accent()),
                        BorderFactory.createEmptyBorder(0, 3, 0, 3)));
            }
            final int target = i;
            pill.addActionListener(e -> {
                if (allMode) {
                    JOptionPane.showMessageDialog(this, "Switch to Paginated mode to jump between questions.");
                } else {
                    index = target;
                    renderQuestion();
                    buildMain();
                }
            });
            pillsPanel.add(pill);
        }
        long answeredCount = qs.stream()
                .filter(q -> Answers.hasResponse(q, responses.get(q.id()))).count();
        int pct = qs.isEmpty() ? 0 : (int) (answeredCount * 100 / qs.size());
        progress.setValue(pct);
        progressLabel.setText((allMode ? qs.size() + " questions"
                : "Question " + (index + 1) + " of " + qs.size())
                + " · " + pct + "% completed");
        pillsPanel.revalidate();
        pillsPanel.repaint();
    }

    private void startTimer() {
        stopTimer();
        if (timeRemaining == null || submitted || coverVisible) return;
        timer = new javax.swing.Timer(1000, e -> {
            timeRemaining--;
            if (timeRemaining <= 0) {
                timerLabel.setText("00:00");
                stopTimer();
                if (!submitted) handleSubmit();
                return;
            }
            int m = timeRemaining / 60;
            int s = timeRemaining % 60;
            timerLabel.setText(String.format("%02d:%02d", m, s));
            if (timeRemaining < 60) {
                timerLabel.setForeground(ThemeManager.danger());
            }
        });
        timer.start();
        int m = timeRemaining / 60;
        int s = timeRemaining % 60;
        timerLabel.setText(String.format("%02d:%02d", m, s));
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
            // Offline fallback queue arrives in Phase 10; for now surface it.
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
