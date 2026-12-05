package com.kayde.quizrenderer.ui.attempt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Debounced draft persistence.
 *
 * <p>Every keystroke in an answer editor used to trigger a database write on
 * the event dispatch thread, so a slow connection froze typing. Drafts are now
 * coalesced into one write per pause and written on a background thread.
 */
final class DraftSaver {

    private static final Logger LOG = LoggerFactory.getLogger(DraftSaver.class);
    private static final long DEBOUNCE_MS = 700;

    private final AttemptSession session;
    private final ScheduledExecutorService executor =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "quiz-draft-saver");
                thread.setDaemon(true);
                return thread;
            });

    private ScheduledFuture<?> pending;
    private boolean closed;

    DraftSaver(AttemptSession session) {
        this.session = session;
    }

    /** Schedules a write; repeated calls within the debounce window coalesce. */
    synchronized void requestSave() {
        if (closed) {
            return;
        }
        if (pending != null) {
            pending.cancel(false);
        }
        Map<String, Object> snapshot = session.draftSnapshot();
        pending = executor.schedule(() -> write(snapshot), DEBOUNCE_MS, TimeUnit.MILLISECONDS);
    }

    /** Writes immediately (leaving the screen, submitting). */
    synchronized void flush() {
        if (pending != null) {
            pending.cancel(false);
            pending = null;
        }
        if (closed) {
            return;
        }
        write(session.draftSnapshot());
    }

    void close() {
        flush();
        synchronized (this) {
            closed = true;
        }
        executor.shutdownNow();
    }

    private void write(Map<String, Object> snapshot) {
        try {
            session.saveDraft(snapshot);
        } catch (Exception error) {
            // Drafts are a convenience: the answers stay in the open window and
            // a later save or the submit call will persist them.
            LOG.warn("Draft save failed: {}", error.getMessage());
        }
    }
}
