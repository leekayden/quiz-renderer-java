package com.kayde.quizrenderer.ui.attempt;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.core.api.AttemptDao;
import com.kayde.quizrenderer.core.api.ApiException;
import com.kayde.quizrenderer.core.api.QuizDao;
import com.kayde.quizrenderer.core.quiz.Expiry;
import com.kayde.quizrenderer.core.quiz.Question;
import com.kayde.quizrenderer.ui.AppContext;
import com.kayde.quizrenderer.ui.components.Buttons;
import com.kayde.quizrenderer.ui.components.Dialogs;
import com.kayde.quizrenderer.ui.components.Labels;
import com.kayde.quizrenderer.ui.components.Panels;
import com.kayde.quizrenderer.ui.components.Tasks;
import com.kayde.quizrenderer.ui.shell.Navigator;
import com.kayde.quizrenderer.ui.shell.View;
import com.kayde.quizrenderer.ui.theme.Palette;
import com.kayde.quizrenderer.ui.views.ResultsPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Quiz-taking window: loading and access guards, cover notes, the workspace
 * with its menu, submission and results.
 *
 * <p>The window is a view over {@link AttemptSession}. Draft writes are
 * debounced and run off the event dispatch thread. The working screen itself
 * is {@link AttemptWorkspace}; this class owns what happens around it.
 */
public final class AttemptFrame extends JFrame {

    private static final String CARD_LOADING = "loading";
    private static final String CARD_MESSAGE = "message";
    private static final String CARD_COVER = "cover";
    private static final String CARD_MAIN = "main";
    private static final String CARD_RESULTS = "results";

    private final Navigator navigator;
    private final AppContext ctx;
    private final QuizDao quizzes = new QuizDao();
    private final AttemptDao attempts = new AttemptDao();
    private final int startIndex;
    private final String quizId;
    private final String requestedAttemptId;

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    private AttemptSession session;
    private DraftSaver drafts;
    private QuizDao.QuizDetail detail;
    private AttemptWorkspace workspace;
    /** Question to open at when the workspace is next built; after that, the first. */
    private int index;

    private boolean submitting;
    private Integer remaining;
    private Timer timer;

    private final QuizShortcuts shortcuts;
    private boolean workspaceShown;

    private AttemptFrame(Window owner, Navigator navigator, AppContext ctx, String quizId,
                         String attemptId, int startIndex) {
        super(I18n.tr("attempt.title"));
        this.navigator = navigator;
        this.ctx = ctx;
        this.quizId = quizId;
        this.requestedAttemptId = attemptId;
        this.startIndex = startIndex;

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1040, 800);
        setMinimumSize(new Dimension(820, 600));
        setLocationRelativeTo(owner);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeRequested();
            }
        });

        shortcuts = new QuizShortcuts(new ShortcutActions());
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(shortcuts);
    }

    public static void open(Window owner, Navigator navigator, AppContext ctx,
                            String quizId, String attemptId) {
        open(owner, navigator, ctx, quizId, attemptId, 0);
    }

    /** {@code startIndex} opens directly at a question; used by the dev harness. */
    public static void open(Window owner, Navigator navigator, AppContext ctx,
                            String quizId, String attemptId, int startIndex) {
        AttemptFrame frame = new AttemptFrame(owner, navigator, ctx, quizId, attemptId, startIndex);
        frame.boot();
        frame.setVisible(true);
    }

    /**
     * Opens the workspace on a session that already exists. Tests drive the
     * window this way without a database, and nothing is saved because the
     * draft saver is left out.
     */
    static AttemptFrame openForTest(AttemptSession ready) {
        AttemptFrame frame = new AttemptFrame(null, null, null, null, null, 0);
        frame.session = ready;
        frame.buildWorkspace();
        frame.setVisible(true);
        return frame;
    }

    // ── loading and guards ──────────────────────────────────────────────────

    private void boot() {
        swap(loadingCard(I18n.tr("attempt.loading")), CARD_LOADING);
        Tasks.run("Load quiz", () -> quizzes.findDetail(quizId), loaded -> {
            detail = loaded;
            if (detail == null) {
                showMessage(I18n.tr("attempt.notFound"), null, null);
                return;
            }
            if (Expiry.isExpired(detail.row().expiresAt())) {
                showArchived();
                return;
            }
            if (requiresAccessCode() && !askAccessCode()) {
                dispose();
                return;
            }
            start();
        }, error -> showMessage(I18n.tr("attempt.loadFailed", Dialogs.describe(error)),
                I18n.tr("common.close"), this::dispose));
    }

    private boolean requiresAccessCode() {
        // The server says whether this caller may see the questions; the
        // access code itself is never sent to anyone but an administrator.
        return !detail.unlocked();
    }

    /**
     * Whether the attempt must stop for an access code.
     *
     * <p>Nobody is exempt — not even an administrator. The web app waves admins
     * through, and that is what made a protected quiz start with no check here.
     */
    static boolean needsAccessCode(String accessCode, boolean unlocked) {
        if (accessCode == null || accessCode.isBlank()) {
            return false;
        }
        return !unlocked;
    }

    /**
     * Asks for the access code in one dialog that stays open. A wrong code shows
     * its message inside the dialog instead of stacking a second dialog over
     * the prompt.
     */
    private boolean askAccessCode() {
        JPasswordField field = new JPasswordField(20);
        String problem = null;
        while (true) {
            JPanel panel = new JPanel(new MigLayout("insets 8, wrap 1", "[grow]"));
            panel.add(Labels.body(I18n.tr("attempt.access.protected", detail.row().title())), "growx");
            panel.add(problem == null
                    ? Labels.small(I18n.tr("attempt.access.prompt"))
                    : Dialogs.inlineError(problem), "growx");
            panel.add(field, "growx, gaptop 6");
            field.selectAll();

            int choice = JOptionPane.showConfirmDialog(this, panel, I18n.tr("attempt.access.title"),
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                return false;
            }
            String entered = new String(field.getPassword()).trim();
            try {
                if (new QuizDao().unlock(detail.row().id(), entered)) {
                    // Unlocked: load the questions the server held back.
                    detail = new QuizDao().findDetail(detail.row().id());
                    return true;
                }
            } catch (ApiException e) {
                problem = I18n.tr("auth.connectionFailed", e.getMessage());
                field.setText("");
                continue;
            }
            problem = I18n.tr("attempt.access.wrong");
            field.setText("");
        }
    }

    private void showArchived() {
        JPanel panel = Panels.column();
        panel.add(Labels.title(I18n.tr("attempt.archived.title")), "alignx center");
        panel.add(Labels.description(detail.row().title()), "alignx center");
        panel.add(Labels.muted(I18n.tr("attempt.archived.note",
                Expiry.formatDate(detail.row().expiresAt()))), "alignx center");
        JPanel wrap = Panels.page();
        wrap.add(panel, "alignx center, aligny center");
        JButton back = Buttons.secondary(I18n.tr("attempt.backToQuiz"), () -> {
            dispose();
            navigator.openQuizDetail(detail.row().id());
        });
        wrap.add(back, "alignx center");
        swap(wrap, CARD_MESSAGE);
    }

    private JPanel loadingCard(String message) {
        JPanel wrap = Panels.page();
        wrap.add(Labels.muted(message), "alignx center, aligny center");
        return wrap;
    }

    private void showMessage(String message, String actionLabel, Runnable action) {
        JPanel wrap = Panels.page();
        JPanel column = Panels.column();
        JLabel text = Labels.muted(toHtml(message));
        text.setHorizontalAlignment(SwingConstants.CENTER);
        column.add(text, "alignx center, wmax 620");
        if (actionLabel != null && action != null) {
            column.add(Buttons.secondary(actionLabel, action), "alignx center, gaptop 10");
        }
        wrap.add(column, "alignx center, aligny center");
        swap(wrap, CARD_MESSAGE);
    }

    /**
     * A JLabel drops "\n", which ran a two-line message together ("…attempt.Cannot
     * invoke…"). HTML keeps the author's breaks and lets a long exception wrap.
     */
    static String toHtml(String message) {
        String escaped = message
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\r\n", "\n");
        return "<html><div style='text-align:center'>"
                + escaped.replace("\n", "<br>") + "</div></html>";
    }

    private void start() {
        boolean guest = !ctx.isLoggedIn();
        Tasks.run("Start attempt", () -> resolveAttempt(guest),
                attempt -> startWith(AttemptSession.of(ctx, detail, attempt, guest)),
                error -> showMessage(I18n.tr("attempt.startFailed", Dialogs.describe(error)),
                        I18n.tr("common.close"), this::dispose));
    }

    /** Puts a session on screen: the cover notes for a fresh attempt, the workspace otherwise. */
    private void startWith(AttemptSession ready) {
        session = ready;
        drafts = new DraftSaver(session);
        setTitle(I18n.tr("attempt.windowTitle", ready.detail().row().title()));
        index = Math.max(0, Math.min(startIndex, session.questionCount() - 1));
        boolean showCover = !session.quiz().coverNotes().isEmpty()
                && !session.resumed()
                && startIndex == 0;
        if (showCover) {
            buildCover();
        } else {
            buildWorkspace();
        }
    }

    interface AttemptStore {
        AttemptDao.AttemptRow find(String attemptId) throws Exception;

        AttemptDao.AttemptRow findInProgress(String userId, String quizId) throws Exception;

        AttemptDao.AttemptRow create(String userId, String quizId) throws Exception;
    }

    private AttemptDao.AttemptRow resolveAttempt(boolean guest) throws Exception {
        String userId = ctx.user() != null ? ctx.user().id() : null;
        return resolveAttempt(guest, userId, detail.row().id(), requestedAttemptId, new AttemptStore() {
            @Override
            public AttemptDao.AttemptRow find(String attemptId) throws Exception {
                return attempts.find(attemptId);
            }

            @Override
            public AttemptDao.AttemptRow findInProgress(String uId, String qId) throws Exception {
                return attempts.findInProgress(uId, qId);
            }

            @Override
            public AttemptDao.AttemptRow create(String uId, String qId) throws Exception {
                return attempts.create(uId, qId);
            }
        });
    }

    /**
     * Resolves which attempt row to open:
     * <ul>
     *   <li>{@code requestedAttemptId != null}: resumes that open attempt (or falls
     *       back to the latest {@code IN_PROGRESS} attempt if it is no longer open).</li>
     *   <li>{@code requestedAttemptId == null}: starts a fresh attempt, abandoning
     *       any older open attempt so previous answers/state never leak across.</li>
     * </ul>
     */
    static AttemptDao.AttemptRow resolveAttempt(boolean guest, String userId, String quizId,
                                                String requestedAttemptId,
                                                AttemptStore store) throws Exception {
        if (guest) {
            return new AttemptDao.AttemptRow(
                    "guest-" + quizId + "-" + System.currentTimeMillis(),
                    null, quizId, "IN_PROGRESS", null, Map.of(), Instant.now(), null);
        }
        if (requestedAttemptId != null) {
            AttemptDao.AttemptRow requested = store.find(requestedAttemptId);
            if (isResumableFor(requested, userId, quizId)) {
                return requested;
            }
            AttemptDao.AttemptRow open = store.findInProgress(userId, quizId);
            if (isResumableFor(open, userId, quizId)) {
                return open;
            }
        }
        return store.create(userId, quizId);
    }

    private static boolean isResumableFor(AttemptDao.AttemptRow row, String userId, String quizId) {
        return row != null
                && "IN_PROGRESS".equals(row.status())
                && java.util.Objects.equals(userId, row.userId())
                && java.util.Objects.equals(quizId, row.quizId());
    }

    // ── cover and workspace ─────────────────────────────────────────────────

    private void buildCover() {
        setJMenuBar(null);
        CoverPanel cover = new CoverPanel(session, this::buildWorkspace);
        swap(Panels.pageScroll(cover), CARD_COVER);
        JButton begin = cover.startButton();
        getRootPane().setDefaultButton(begin);
        begin.requestFocusInWindow();
    }

    private void buildWorkspace() {
        workspace = new AttemptWorkspace(session,
                () -> {
                    if (drafts != null) {
                        drafts.requestSave();
                    }
                },
                () -> requestSubmit(true));
        setJMenuBar(workspace.menuBar());
        swap(workspace, CARD_MAIN);
        workspace.showQuestion(index);
        index = 0;
        startTimer();
        // The list has its rows only once the window has laid the screen out.
        SwingUtilities.invokeLater(() -> {
            workspace.revalidate();
            workspace.ensureCurrentQuestionVisible();
        });
    }

    // ── keyboard shortcuts ──────────────────────────────────────────────────

    /** Wires the shared key map to this window; see {@link QuizShortcuts}. */
    private final class ShortcutActions implements QuizShortcuts.Actions {

        @Override
        public void digit(int digit) {
            if (workspace != null) {
                workspace.applyDigit(digit);
            }
        }

        @Override
        public void check() {
            if (workspace != null) {
                workspace.checkFromKeyboard();
            }
        }

        @Override
        public void previous() {
            if (workspace != null) {
                workspace.move(-1);
            }
        }

        @Override
        public void next() {
            if (workspace != null) {
                workspace.move(1);
            }
        }

        @Override
        public void clear() {
            if (workspace != null) {
                workspace.clearFromKeyboard();
            }
        }

        @Override
        public boolean active() {
            return isWorking() && !submitting && isActive();
        }
    }

    // ── timer ───────────────────────────────────────────────────────────────

    private void startTimer() {
        stopTimer();
        Integer initial = session.remainingSeconds();
        if (initial == null || session.submitted() || workspace == null) {
            return;
        }
        remaining = initial;
        workspace.timerLabel().setVisible(true);
        if (remaining <= 0) {
            remaining = 0;
            updateTimerLabel();
            requestSubmit(false);
            return;
        }
        updateTimerLabel();
        timer = new Timer(1000, e -> {
            remaining--;
            session.setRemainingSeconds(Math.max(0, remaining));
            if (remaining <= 0) {
                stopTimer();
                remaining = 0;
                updateTimerLabel();
                if (drafts != null) {
                    drafts.requestSave();
                }
                requestSubmit(false);
                return;
            }
            updateTimerLabel();
            if (remaining % 15 == 0 && drafts != null) {
                drafts.requestSave();
            }
        });
        timer.start();
    }

    private void updateTimerLabel() {
        if (remaining == null || workspace == null) {
            return;
        }
        JLabel label = workspace.timerLabel();
        label.setText(String.format("%02d:%02d", remaining / 60, remaining % 60));
        // Red under a minute; before that the look-and-feel's own text colour.
        label.setForeground(remaining < 60 ? Palette.danger() : null);
    }

    private void stopTimer() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
    }

    // ── submit and results ──────────────────────────────────────────────────

    private void requestSubmit(boolean confirmUnanswered) {
        if (submitting || session == null || session.submitted()) {
            return;
        }
        if (confirmUnanswered && session.unansweredCount() > 0) {
            boolean go = Dialogs.confirm(this, I18n.tr("attempt.submit"),
                    I18n.plural("attempt.submit.unanswered", session.unansweredCount()),
                    I18n.tr("attempt.submit.confirm"));
            if (!go) {
                return;
            }
        }
        submitting = true;
        stopTimer();
        if (drafts != null) {
            drafts.flush();
        }
        if (workspace != null) {
            workspace.setBusy(true);
        }

        Tasks.run("Submit quiz", session::submit, outcome -> {
            submitting = false;
            if (drafts != null) {
                drafts.close();
            }
            showResults(outcome);
        }, error -> {
            submitting = false;
            if (workspace != null) {
                workspace.setBusy(false);
            }
            Dialogs.error(this, I18n.tr("attempt.submit"), I18n.tr("attempt.submit.failed",
                    Dialogs.describe(error)));
            startTimer();
        });
    }

    private void showResults(AttemptSession.Outcome outcome) {
        ResultsPanel results = new ResultsPanel(session.quiz(), session.responses(),
                outcome.score(), outcome.correctCount(), session.guest(), outcome.offline(),
                outcome.delivery(), null, I18n.tr("quizzes.detail.retake"),
                this::retake,
                () -> {
                    dispose();
                    navigator.show(session.guest() ? View.QUIZZES : View.DASHBOARD);
                },
                () -> {
                    dispose();
                    navigator.openQuizDetail(detail.row().id());
                });
        JPanel wrap = Panels.page();
        wrap.add(Panels.pageScroll(results), "grow, pushy");
        // The menu belongs to the workspace, and Enter must not start a retake
        // by habit here.
        setJMenuBar(null);
        getRootPane().setDefaultButton(null);
        swap(wrap, CARD_RESULTS);
        stopTimer();
    }

    private void retake() {
        if (session == null) {
            return;
        }
        Tasks.run("Start retake", () -> session.guest()
                        ? "guest-" + detail.row().id() + "-" + System.currentTimeMillis()
                        : attempts.create(ctx.user().id(), detail.row().id()).id(),
                newAttemptId -> {
                    session = session.retake(newAttemptId);
                    if (drafts != null) {
                        drafts.close();
                    }
                    drafts = new DraftSaver(session);
                    buildWorkspace();
                },
                error -> Dialogs.error(this, I18n.tr("quizzes.detail.retake"),
                        I18n.tr("attempt.retakeFailed", Dialogs.describe(error))));
    }

    private void closeRequested() {
        if (session != null && !session.submitted() && session.answeredCount() > 0) {
            boolean leave = Dialogs.confirmDestructive(this, I18n.tr("attempt.leave.title"),
                    I18n.tr("attempt.leave.message"), I18n.tr("attempt.leave.confirm"));
            if (!leave) {
                return;
            }
        }
        closeDrafts();
        dispose();
        if (navigator != null) {
            SwingUtilities.invokeLater(navigator::refresh);
        }
    }

    @Override
    public void dispose() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(shortcuts);
        closeDrafts();
        stopTimer();
        super.dispose();
    }

    private void closeDrafts() {
        if (drafts != null) {
            drafts.close();
            drafts = null;
        }
    }

    private void swap(javax.swing.JComponent panel, String name) {
        root.removeAll();
        root.add(panel, name);
        cards.show(root, name);
        workspaceShown = CARD_MAIN.equals(name);
        root.revalidate();
        root.repaint();
    }

    /** Current answers, for tests and the screenshot harness. */
    Map<String, Object> responses() {
        return session == null ? Map.of() : session.responses();
    }

    /** Current question index, for tests. */
    int currentIndex() {
        return workspace == null ? 0 : workspace.currentIndex();
    }

    /** Question count, for tests. */
    int questionCount() {
        return session == null ? 0 : session.questionCount();
    }

    /** True while the workspace is on show, for tests. */
    boolean isWorking() {
        return session != null && !session.submitted() && workspaceShown
                && workspace != null && workspace.getParent() != null;
    }

    /** Question list, for tests. */
    List<Question> questions() {
        return session == null ? List.of() : session.questions();
    }
}
