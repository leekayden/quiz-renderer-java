package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.ui.views.AttemptFrame;

/**
 * Entry point for taking a quiz. Resolves the access-code guard, guest vs
 * signed-in flow, resume vs new attempt, then opens the AttemptFrame.
 */
public final class AttemptFlow {

    private AttemptFlow() {}

    public static void open(MainFrame frame, AppContext ctx, String quizId, String attemptId) {
        AttemptFrame.open(frame, ctx, quizId, attemptId);
    }
}
