package com.kayde.quizrenderer.core.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.api.Api;
import com.kayde.quizrenderer.core.api.ApiException;
import com.kayde.quizrenderer.core.api.SessionStore;
import com.kayde.quizrenderer.core.i18n.I18n;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Sign-in for the desktop app. Every step is a call to the web app, which
 * alone checks passwords and issues sessions; this class never sees a
 * password hash, a database row or any secret.
 *
 * <ul>
 *   <li>Password: the web app's sign-in route, which returns a session
 *       token.</li>
 *   <li>Google: the system browser signs in and hands back a one-time code
 *       (see {@link DesktopOAuth}), exchanged for a token.</li>
 *   <li>Between runs: the token is kept encrypted by
 *       {@link com.kayde.quizrenderer.core.api.SessionStore}.</li>
 * </ul>
 */
public final class AuthService {

    /**
     * How the current session was started. Stored next to the session token so
     * the account page can still answer "how did I sign in?" after a restart.
     */
    public static final String METHOD_PASSWORD = "Email and password";
    public static final String METHOD_GOOGLE = "Google";
    public static final String METHOD_REMEMBERED = "Remembered session";

    private static final Preferences PREFS = Preferences.userNodeForPackage(AuthService.class);

    private volatile SessionUser current;

    public record LoginResult(SessionUser user, String error) {
        public boolean success() {
            return user != null;
        }
    }

    /** What the account page shows about the session; times come from the server. */
    public record SessionInfo(Instant createdAt, Instant expiresAt) {
        public boolean fromDesktopClient() {
            return true;
        }
    }

    public SessionUser currentUser() {
        return current;
    }

    /** Tries the remembered session token (app start). */
    public LoginResult tryRestoreSession() {
        // Versions before 0.2.0 kept the session in plain text here; drop it.
        PREFS.remove("sessionToken");
        String token = SessionStore.token();
        if (token == null) return new LoginResult(null, null);
        SessionUser user = validateSession(token);
        if (user == null) {
            SessionStore.clear();
            return new LoginResult(null, null);
        }
        current = user;
        return new LoginResult(user, null);
    }

    public LoginResult login(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            return new LoginResult(null, I18n.tr("auth.emailPasswordRequired"));
        }
        try {
            JsonNode body = Api.post("/api/auth/sign-in/email", Map.of(
                    "email", email.trim().toLowerCase(Locale.ROOT), "password", password));
            // With the bearer plugin enabled the server puts the session
            // token in the reply body.
            String token = Api.text(body, "token");
            JsonNode userNode = body == null ? null : body.get("user");
            if (token == null || userNode == null || !userNode.isObject()) {
                return new LoginResult(null, I18n.tr("auth.invalidCredentials"));
            }
            SessionUser user = user(userNode);
            SessionStore.save(token);
            Api.forget();
            rememberSignInMethod(METHOD_PASSWORD);
            current = user;
            return new LoginResult(user, null);
        } catch (ApiException e) {
            // 401 is the server's "wrong email or password"; anything else
            // (offline, 429, 5xx) is reported as a connection problem.
            if (e.status() == 400 || e.status() == 401 || e.status() == 403) {
                return new LoginResult(null, I18n.tr("auth.invalidCredentials"));
            }
            return new LoginResult(null, I18n.tr("auth.connectionFailed", e.getMessage()));
        }
    }

    /** Adopts a session the pairing flow already obtained (Google). */
    public LoginResult adoptSession(String token, JsonNode userNode, String method) {
        if (token == null || userNode == null || !userNode.isObject()) {
            return new LoginResult(null, I18n.tr("auth.sessionFailed", "no session"));
        }
        SessionUser user = user(userNode);
        SessionStore.save(token);
        Api.forget();
        rememberSignInMethod(method);
        current = user;
        return new LoginResult(user, null);
    }

    public void logout() {
        try {
            Api.post("/api/auth/sign-out", Map.of());
        } catch (Exception ignored) {
            // The token is dropped locally either way; the server drops the
            // session when it next sees it is gone, or when it expires.
        }
        SessionStore.clear();
        Api.forget();
        current = null;
    }

    /** Asks the server who the stored token belongs to; null when it is no longer valid. */
    public SessionUser validateSession(String token) {
        try {
            JsonNode body = Api.get("/api/auth/get-session");
            JsonNode userNode = body == null ? null : body.get("user");
            return userNode != null && userNode.isObject() ? user(userNode) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Session times for the account page; null when the server cannot be reached. */
    public SessionInfo sessionInfo() {
        try {
            JsonNode body = Api.get("/api/auth/get-session");
            JsonNode session = body == null ? null : body.get("session");
            if (session == null || !session.isObject()) return null;
            return new SessionInfo(Api.instant(session, "createdAt"), Api.instant(session, "expiresAt"));
        } catch (Exception e) {
            return null;
        }
    }

    /** How the current session was started, e.g. "Google". */
    public String signInMethod() {
        return PREFS.get("signInMethod", METHOD_REMEMBERED);
    }

    private static SessionUser user(JsonNode node) {
        return new SessionUser(Api.text(node, "id"), Api.text(node, "name"),
                Api.text(node, "email"), Api.text(node, "role"));
    }

    private static void rememberSignInMethod(String method) {
        PREFS.put("signInMethod", method == null || method.isBlank() ? METHOD_REMEMBERED : method);
    }
}
