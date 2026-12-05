package com.kayde.quizrenderer.ui.components;

import javax.swing.SwingWorker;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Runs database and network work off the event dispatch thread and delivers
 * the result back on it.
 *
 * <p>Two behaviours matter here. Failures arrive as the original exception
 * (root cause extracted, not wrapped in {@code ExecutionException}), and the
 * number of running tasks is published, so the status bar can show activity
 * without every view inventing its own busy flag.
 */
public final class Tasks {

    /** Work executed on a worker thread. */
    public interface Body<T> {
        T run() throws Exception;
    }

    private static final AtomicInteger ACTIVE = new AtomicInteger();
    private static volatile Consumer<Integer> busyListener = count -> { };

    private Tasks() {
    }

    /** Receives the number of tasks currently running. */
    public static void setBusyListener(Consumer<Integer> listener) {
        busyListener = listener != null ? listener : count -> { };
    }

    public static boolean isBusy() {
        return ACTIVE.get() > 0;
    }

    public static <T> void run(String description, Body<T> body, Consumer<T> onSuccess) {
        run(description, body, onSuccess, error -> Dialogs.error(null, description, error));
    }

    public static <T> void run(String description, Body<T> body, Consumer<T> onSuccess,
                               Consumer<Throwable> onError) {
        begin();
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return body.run();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    onError.accept(interrupted);
                } catch (ExecutionException wrapper) {
                    Throwable cause = wrapper.getCause() != null
                            ? wrapper.getCause() : wrapper;
                    onError.accept(cause);
                } catch (RuntimeException unexpected) {
                    // A failure inside the success handler, not in the body.
                    onError.accept(unexpected);
                } finally {
                    end();
                }
            }
        }.execute();
    }

    /** Convenience for background work with no result. */
    public static void runVoid(String description, Runnable work, Runnable onDone) {
        run(description, () -> {
            work.run();
            return Boolean.TRUE;
        }, ok -> onDone.run());
    }

    private static void begin() {
        busyListener.accept(ACTIVE.incrementAndGet());
    }

    private static void end() {
        busyListener.accept(Math.max(0, ACTIVE.decrementAndGet()));
    }
}
