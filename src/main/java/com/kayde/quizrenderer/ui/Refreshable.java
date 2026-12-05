package com.kayde.quizrenderer.ui;

/**
 * A screen that reloads when the user navigates to it (or presses F5).
 *
 * <p>Navigation is not a constructor side effect: the shell builds a screen
 * once, then calls {@link #refresh()} every time it becomes visible.
 */
public interface Refreshable {

    void refresh();
}
