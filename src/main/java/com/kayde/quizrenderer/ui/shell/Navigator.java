package com.kayde.quizrenderer.ui.shell;

import com.kayde.quizrenderer.core.i18n.I18n;
import com.kayde.quizrenderer.ui.theme.ThemeManager;

import java.util.List;

/**
 * What a screen is allowed to ask of the main window.
 *
 * <p>Views depend on this narrow interface instead of the concrete
 * {@code MainFrame}, which keeps them testable and makes the allowed
 * navigation explicit.
 */
public interface Navigator {

    void show(View view);

    void openQuizDetail(String quizId);

    void openAttemptReview(String attemptId);

    void openSettings();

    void showQuizzesFiltered(String subjectId, String groupId);

    /** Reloads the screen currently on show. */
    void refresh();

    /**
     * Shows a short confirmation in the status bar — "Copied!" — instead of a
     * dialog the user has to dismiss.
     */
    void status(String message);

    /** Opens the sign-in window, for a guest who wants an account. */
    void signIn();

    /** Views currently accessible to the active user. */
    List<View> availableViews();

    /** Applies a theme (Light, Dark, or Native Windows) and persists it. */
    void applyTheme(ThemeManager.Theme theme);

    /** Applies a UI language and reloads the window strings immediately. */
    void applyLanguage(I18n.Language language);

    /** Owning window, for dialogs and child windows. */
    java.awt.Window window();
}
