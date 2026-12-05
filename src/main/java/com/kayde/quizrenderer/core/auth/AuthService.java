package com.kayde.quizrenderer.core.auth;

import com.kayde.quizrenderer.core.i18n.I18n;

import com.kayde.quizrenderer.core.db.Database;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * Email/password auth against the same Better Auth tables the web app uses,
 * plus session rows in the shared Session table — a session created here is a
 * first-class session the web app also honours.
 *
 * <p>Login: User (by email) → Account(providerId='credential', accountId=
 * userId) → scrypt verify. Register: insert User + credential Account with a
 * Better Auth-compatible hash. Session tokens are 32 random bytes; the token
 * is remembered in java.util.prefs so the app stays signed in across
 * restarts.
 */
public final class AuthService {

    public static final long SESSION_TTL_SECONDS = 30L * 24 * 60 * 60;  // 30 days
    public static final long SESSION_UPDATE_AGE_SECONDS = 24L * 60 * 60; // refresh if older than 1 day

    /**
     * How the current session was started. Stored next to the session token so
     * the account page can still answer "how did I sign in?" after a restart.
     */
    public static final String METHOD_PASSWORD = "Email and password";
    public static final String METHOD_GOOGLE = "Google";
    public static final String METHOD_HANDOFF = "Handoff link";
    public static final String METHOD_NEW_ACCOUNT = "New account, created here";
    public static final String METHOD_REMEMBERED = "Remembered session";
    public static final String METHOD_OTHER = "Signed in elsewhere";

    /**
     * The {@code Session.userAgent} value for sessions this client creates.
     * The web app stores a real browser user agent in that column, so the
     * account page can tell a desktop sign-in from a web one.
     */
    public static final String CLIENT_USER_AGENT = "quiz-renderer-java";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Preferences PREFS = Preferences.userNodeForPackage(AuthService.class);

    private volatile SessionUser current;

    public record LoginResult(SessionUser user, String error) {
        public boolean success() {
            return user != null;
        }
    }

    public SessionUser currentUser() {
        return current;
    }

    /** Tries the remembered session token (app start). */
    public LoginResult tryRestoreSession() {
        String token = PREFS.get("sessionToken", null);
        if (token == null) return new LoginResult(null, null);
        SessionUser user = validateSession(token);
        if (user == null) {
            PREFS.remove("sessionToken");
            return new LoginResult(null, null);
        }
        current = user;
        return new LoginResult(user, null);
    }

    public LoginResult login(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isEmpty()) {
            return new LoginResult(null, I18n.tr("auth.emailPasswordRequired"));
        }
        String sql = """
                SELECT u.id, u.name, u.email, u.role, a.password
                FROM User u
                LEFT JOIN Account a ON a.userId = u.id AND a.providerId = 'credential'
                WHERE u.email = ?
                """;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, email.trim().toLowerCase());
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) {
                    return new LoginResult(null, I18n.tr("auth.invalidCredentials"));
                }
                String hash = rs.getString("password");
                if (hash == null || hash.isBlank()) {
                    return new LoginResult(null,
                            I18n.tr("auth.noPassword"));
                }
                if (!PasswordHasher.verify(hash, password)) {
                    return new LoginResult(null, I18n.tr("auth.invalidCredentials"));
                }
                SessionUser user = new SessionUser(
                        rs.getString("id"), rs.getString("name"),
                        rs.getString("email"), rs.getString("role"));
                String token = createSessionRow(c, user.id());
                rememberSignInMethod(METHOD_PASSWORD);
                current = user;
                return new LoginResult(user, null);
            }
        } catch (Exception e) {
            return new LoginResult(null, I18n.tr("auth.connectionFailed", e.getMessage()));
        }
    }

    public LoginResult register(String name, String email, String password) {
        if (name == null || name.isBlank()) return new LoginResult(null, I18n.tr("auth.nameRequired"));
        if (email == null || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            return new LoginResult(null, I18n.tr("auth.invalidEmail"));
        }
        if (password == null || password.length() < 8) {
            return new LoginResult(null, I18n.tr("auth.passwordLength"));
        }
        String emailNorm = email.trim().toLowerCase();
        String userId = Cuid2.next();
        String hash = PasswordHasher.hash(password);

        try (Connection c = Database.connection()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement exists = c.prepareStatement(
                        "SELECT id FROM User WHERE email = ? FOR UPDATE")) {
                    exists.setString(1, emailNorm);
                    try (ResultSet rs = exists.executeQuery()) {
                        if (rs.next()) {
                            c.rollback();
                            return new LoginResult(null, I18n.tr("auth.accountExists"));
                        }
                    }
                }
                Instant now = Instant.now();
                try (PreparedStatement u = c.prepareStatement("""
                        INSERT INTO User (id, name, email, emailVerified, image, role, createdAt, updatedAt)
                        VALUES (?, ?, ?, false, NULL, 'USER', ?, ?)""")) {
                    u.setString(1, userId);
                    u.setString(2, name.trim());
                    u.setString(3, emailNorm);
                    u.setTimestamp(4, Timestamp.from(now));
                    u.setTimestamp(5, Timestamp.from(now));
                    u.executeUpdate();
                }
                try (PreparedStatement a = c.prepareStatement("""
                        INSERT INTO Account (id, userId, accountId, providerId, issuer,
                            accessToken, refreshToken, accessTokenExpiresAt, refreshTokenExpiresAt,
                            scope, idToken, password, createdAt, updatedAt)
                        VALUES (?, ?, ?, 'credential', NULL, NULL, NULL, NULL, NULL, NULL, NULL, ?, ?, ?)""")) {
                    a.setString(1, Cuid2.next());
                    a.setString(2, userId);
                    a.setString(3, userId); // credential accounts key on the user id
                    a.setString(4, hash);
                    a.setTimestamp(5, Timestamp.from(now));
                    a.setTimestamp(6, Timestamp.from(now));
                    a.executeUpdate();
                }
                c.commit();
            } catch (Exception e) {
                c.rollback();
                throw e;
            }
        } catch (Exception e) {
            return new LoginResult(null, I18n.tr("auth.registrationFailed", e.getMessage()));
        }

        SessionUser user = new SessionUser(userId, name.trim(), emailNorm, "USER");
        try (Connection c = Database.connection()) {
            String token = createSessionRow(c, userId);
            rememberSignInMethod(METHOD_NEW_ACCOUNT);
            current = user;
            return new LoginResult(user, null);
        } catch (Exception e) {
            current = user; // registered, but session creation failed — treat as logged in for the run
            rememberSignInMethod(METHOD_NEW_ACCOUNT);
            return new LoginResult(user, null);
        }
    }

    public void logout() {
        String token = PREFS.get("sessionToken", null);
        if (token != null) {
            try (Connection c = Database.connection();
                 PreparedStatement st = c.prepareStatement("DELETE FROM Session WHERE token = ?")) {
                st.setString(1, token);
                st.executeUpdate();
            } catch (Exception ignored) {
            }
            PREFS.remove("sessionToken");
        }
        current = null;
    }

    /** Validates a token and refreshes it when older than one day (updateAge parity). */
    public SessionUser validateSession(String token) {
        String sql = """
                SELECT s.id, s.expiresAt, s.updatedAt, u.id, u.name, u.email, u.role
                FROM Session s JOIN User u ON u.id = s.userId
                WHERE s.token = ?
                """;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, token);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                Timestamp expiresAt = rs.getTimestamp("expiresAt");
                if (expiresAt == null || expiresAt.toInstant().isBefore(Instant.now())) return null;
                SessionUser user = new SessionUser(
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7));
                Timestamp updatedAt = rs.getTimestamp("updatedAt");
                if (updatedAt != null
                        && updatedAt.toInstant().isBefore(Instant.now().minusSeconds(SESSION_UPDATE_AGE_SECONDS))) {
                    try (PreparedStatement up = c.prepareStatement(
                            "UPDATE Session SET expiresAt = ?, updatedAt = ? WHERE id = ?")) {
                        up.setTimestamp(1, Timestamp.from(Instant.now().plusSeconds(SESSION_TTL_SECONDS)));
                        up.setTimestamp(2, Timestamp.from(Instant.now()));
                        up.setString(3, rs.getString(1));
                        up.executeUpdate();
                    }
                }
                return user;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Inserts a Session row and remembers the token. */
    public String createSessionRow(Connection c, String userId) throws Exception {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant now = Instant.now();
        try (PreparedStatement st = c.prepareStatement("""
                INSERT INTO Session (id, userId, token, expiresAt, ipAddress, userAgent, createdAt, updatedAt)
                VALUES (?, ?, ?, ?, NULL, ?, ?, ?)""")) {
            st.setString(1, Cuid2.next());
            st.setString(2, userId);
            st.setString(3, token);
            st.setTimestamp(4, Timestamp.from(now.plusSeconds(SESSION_TTL_SECONDS)));
            st.setString(5, "quiz-renderer-java");
            st.setTimestamp(6, Timestamp.from(now));
            st.setTimestamp(7, Timestamp.from(now));
            st.executeUpdate();
        }
        PREFS.put("sessionToken", token);
        return token;
    }

    /** Session for an already-authenticated user id (handoff / OAuth bridge). */
    public LoginResult loginAs(String userId) {
        return loginAs(userId, METHOD_OTHER);
    }

    /**
     * Session for an already-authenticated user id that records how the
     * identity proved itself (Google, a handoff link, …).
     */
    public LoginResult loginAs(String userId, String method) {
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT id, name, email, role FROM User WHERE id = ?")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return new LoginResult(null, I18n.tr("auth.userNotFound"));
                SessionUser user = new SessionUser(
                        rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4));
                createSessionRow(c, userId);
                rememberSignInMethod(method);
                current = user;
                return new LoginResult(user, null);
            }
        } catch (Exception e) {
            return new LoginResult(null, I18n.tr("auth.sessionFailed", e.getMessage()));
        }
    }

    /**
     * Consumes a one-time handoff token (the /handoff/&lt;token&gt; part of a
     * source-app URL) directly in the shared DB: hash it, atomically claim it,
     * then start a session for the linked shadow user.
     */
    public LoginResult loginWithHandoffToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new LoginResult(null, I18n.tr("auth.tokenRequired"));
        }
        String tokenHash = sha256Hex(rawToken.trim());
        try (Connection c = Database.connection()) {
            String identityUserId;
            try (PreparedStatement find = c.prepareStatement("""
                    SELECT h.id, h.userId, h.expiresAt, h.usedAt, i.userId AS identityUserId
                    FROM HandoffToken h JOIN ExternalIdentity i ON i.id = h.identityId
                    WHERE h.tokenHash = ?""")) {
                find.setString(1, tokenHash);
                try (ResultSet rs = find.executeQuery()) {
                    if (!rs.next()) return new LoginResult(null, I18n.tr("auth.handoffNotFound"));
                    if (rs.getTimestamp("expiresAt").toInstant().isBefore(Instant.now())) {
                        return new LoginResult(null, I18n.tr("auth.handoffExpired"));
                    }
                    if (rs.getTimestamp("usedAt") != null) {
                        return new LoginResult(null, I18n.tr("auth.handoffUsed"));
                    }
                    identityUserId = rs.getString("identityUserId");
                }
            }
            // Atomic claim — exactly one caller flips usedAt.
            try (PreparedStatement claim = c.prepareStatement(
                    "UPDATE HandoffToken SET usedAt = ? WHERE tokenHash = ? AND usedAt IS NULL")) {
                claim.setTimestamp(1, Timestamp.from(Instant.now()));
                claim.setString(2, tokenHash);
                if (claim.executeUpdate() != 1) {
                    return new LoginResult(null, I18n.tr("auth.handoffUsed"));
                }
            }
            return loginAs(identityUserId, METHOD_HANDOFF);
        } catch (Exception e) {
            return new LoginResult(null, I18n.tr("auth.handoffFailed", e.getMessage()));
        }
    }

    /**
     * The session row behind the remembered token, for the account page.
     *
     * @return null when there is no remembered session or the database cannot
     *         be reached — the caller shows what it can and says so
     */
    public SessionInfo sessionInfo() {
        String token = PREFS.get("sessionToken", null);
        if (token == null) {
            return null;
        }
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT id, createdAt, expiresAt, userAgent FROM Session WHERE `token` = ?")) {
            st.setString(1, token);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Timestamp created = rs.getTimestamp("createdAt");
                Timestamp expires = rs.getTimestamp("expiresAt");
                return new SessionInfo(rs.getString("id"),
                        created == null ? null : created.toInstant(),
                        expires == null ? null : expires.toInstant(),
                        rs.getString("userAgent"));
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** How the current session was started, e.g. "Google" or "Handoff link". */
    public String signInMethod() {
        return PREFS.get("signInMethod", METHOD_REMEMBERED);
    }

    /**
     * Sign-in methods linked to the signed-in account, read from the shared
     * {@code Account} rows (Better Auth's provider list).
     *
     * @return null when the database cannot be reached
     */
    public List<String> linkedSignInMethods(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        List<String> methods = new ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT DISTINCT providerId FROM Account WHERE userId = ?")) {
            st.setString(1, userId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    methods.add(describeProvider(rs.getString(1)));
                }
            }
            return methods;
        } catch (Exception e) {
            return null;
        }
    }

    /** Better Auth's providerId in plain words. */
    private static String describeProvider(String providerId) {
        if (providerId == null) {
            return "Unknown";
        }
        return switch (providerId) {
            case "credential" -> METHOD_PASSWORD;
            case "google" -> METHOD_GOOGLE;
            default -> providerId;
        };
    }

    private static void rememberSignInMethod(String method) {
        PREFS.put("signInMethod", method == null || method.isBlank() ? METHOD_OTHER : method);
    }

    /** Session facts the account page shows; timings may be null. */
    public record SessionInfo(String id, Instant createdAt, Instant expiresAt, String userAgent) {

        /** True when this client created the session (not the web app). */
        public boolean fromDesktopClient() {
            return CLIENT_USER_AGENT.equals(userAgent);
        }
    }

    private static String sha256Hex(String value) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(md.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
