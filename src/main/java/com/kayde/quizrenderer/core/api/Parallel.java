package com.kayde.quizrenderer.core.api;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * Runs server calls side by side. Each request to the site costs a round
 * trip, so a screen that needs three answers waits three times over if it
 * asks one after the other; asked together it waits once.
 */
public final class Parallel {

    private Parallel() {}

    /** Starts a call on a background thread. */
    public static <T> CompletableFuture<T> async(Callable<T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return call.call();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    /** Waits for a call and re-throws its own error, not a wrapper. */
    public static <T> T await(CompletableFuture<T> future) throws Exception {
        try {
            return future.join();
        } catch (java.util.concurrent.CompletionException e) {
            if (e.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw e;
        }
    }
}
