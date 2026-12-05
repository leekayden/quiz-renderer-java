package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.ui.attempt.AttemptFrame;
import com.kayde.quizrenderer.ui.shell.Navigator;

/**
 * Opens the attempt window. The frame itself resolves access codes, resumes an
 * open attempt, or creates a new one.
 */
public final class AttemptFlow {

    private AttemptFlow() {
    }

    public static void open(Navigator navigator, AppContext ctx, String quizId,
                            String attemptId) {
        AttemptFrame.open(navigator.window(), navigator, ctx, quizId, attemptId);
    }
}
