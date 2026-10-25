package com.kayde.quizrenderer.ui;

import com.kayde.quizrenderer.core.auth.AuthService;
import com.kayde.quizrenderer.core.auth.SessionUser;
import com.kayde.quizrenderer.core.config.AppConfig;

/**
 * Shared UI-side application state: config, auth service, the current user
 * (null = guest), and the unlocked-quiz memory (access-code parity).
 */
public final class AppContext {

    private static AppContext instance;

    public final AppConfig config;
    public final AuthService auth = new AuthService();

    private SessionUser user;   // null while browsing as guest
    private boolean guest;

    private final java.util.Map<String, Long> unlockedQuizzes = new java.util.concurrent.ConcurrentHashMap<>();

    private AppContext(AppConfig config) {
        this.config = config;
    }

    public static AppContext init(AppConfig config) {
        instance = new AppContext(config);
        return instance;
    }

    public static AppContext get() {
        return instance;
    }

    public SessionUser user() {
        return user;
    }

    public boolean isGuest() {
        return guest;
    }

    public boolean isLoggedIn() {
        return user != null;
    }

    public void setUser(SessionUser user) {
        this.user = user;
        this.guest = user == null;
    }

    public void setGuest(boolean guest) {
        this.guest = guest;
        if (guest) this.user = null;
    }

    /** Access-code unlock memory with a 24h TTL (web: quiz_unlocked_ cookie). */
    public void markUnlocked(String quizId) {
        unlockedQuizzes.put(quizId, System.currentTimeMillis() + 24L * 60 * 60 * 1000);
    }

    public boolean isUnlocked(String quizId) {
        Long until = unlockedQuizzes.get(quizId);
        return until != null && until > System.currentTimeMillis();
    }
}
