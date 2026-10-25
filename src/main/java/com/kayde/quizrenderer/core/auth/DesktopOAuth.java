package com.kayde.quizrenderer.core.auth;

import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;
import com.kayde.quizrenderer.core.util.Json;
import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.HexFormat;

/**
 * Google OAuth desktop bridge (RFC 8252 loopback-redirect style):
 *
 * <ol>
 *   <li>Start a loopback HTTP listener on 127.0.0.1 (config port).</li>
 *   <li>Ask the web app's Better Auth endpoint for the Google sign-in URL,
 *       with a callbackURL pointing at the companion route
 *       /desktop/oauth-callback (web repo) which knows our loopback port +
 *       state.</li>
 *   <li>Open the system browser; the user signs in with Google there.</li>
 *   <li>The companion route stores a one-time code in the shared
 *       Verification table and redirects the browser to
 *       http://127.0.0.1:port/callback?code=…&state=….</li>
 *   <li>We claim the code atomically in the DB and create a session for the
 *       linked user.</li>
 * </ol>
 */
public final class DesktopOAuth {

    public record Result(String userId, String error) {
        public boolean success() {
            return userId != null;
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private DesktopOAuth() {}

    public static Result run(AppConfig config, AuthService auth) {
        String state = randomToken(24);
        int port = config.loopbackPort();

        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (Exception e) {
            return new Result(null, "Could not listen on 127.0.0.1:" + port + " — " + e.getMessage());
        }

        CountDownLatch done = new CountDownLatch(1);
        final String[] codeOut = {null};
        final String[] stateOut = {null};

        server.createContext("/callback", exchange -> {
            Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
            codeOut[0] = params.get("code");
            stateOut[0] = params.get("state");
            done.countDown();
            byte[] body = ("<html><body style=\"font-family:sans-serif;text-align:center;padding:40px\">"
                    + "<h2>Sign-in complete</h2><p>You can return to the Quiz Renderer app.</p></body></html>")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();

        try {
            // Ask the web app where to send the browser.
            String callbackPath = "/desktop/oauth-callback?port=" + port + "&state=" + state;
            String body = Json.write(Map.of("provider", "google", "callbackURL", callbackPath));
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(config.webBaseUrl() + "/api/auth/sign-in/social"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response;
            try {
                response = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .build()
                        .send(request, HttpResponse.BodyHandlers.ofString());
            } catch (java.net.ConnectException | java.net.http.HttpConnectTimeoutException
                     | java.net.UnknownHostException unreachable) {
                return new Result(null, "Could not reach the web app at "
                        + config.webBaseUrl() + ".\n\nGoogle sign-in needs the deployed Quiz "
                        + "Renderer web app:\n"
                        + "  1. Start it locally (cd quiz-renderer && yarn dev), or set web.baseUrl "
                        + "in ~/.quiz-renderer-java/config.properties to its deployed URL\n"
                        + "  2. Deploy the web repo's desktop-oauth-bridge branch\n\n"
                        + "Email/password sign-in works regardless.");
            }
            if (response.statusCode() >= 300) {
                return new Result(null, "The web app rejected the sign-in request (HTTP "
                        + response.statusCode() + "). Is the companion route deployed?");
            }
            var json = Json.mapper().readTree(response.body());
            String url = json.path("url").asText(null);
            if (url == null) {
                return new Result(null, "Unexpected response from the web app.");
            }

            if (!java.awt.Desktop.isDesktopSupported()
                    || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                return new Result(null, "Cannot open a browser on this system.");
            }
            java.awt.Desktop.getDesktop().browse(URI.create(url));

            // Wait up to 5 minutes for the browser round-trip.
            if (!done.await(5, TimeUnit.MINUTES)) {
                return new Result(null, "Sign-in timed out — no browser callback arrived.");
            }
            if (codeOut[0] == null) {
                return new Result(null, "The browser callback was missing its code.");
            }
            if (!state.equals(stateOut[0])) {
                return new Result(null, "State mismatch — possible CSRF, aborting.");
            }
            String userId = claimCode(codeOut[0]);
            if (userId == null) {
                return new Result(null, "The one-time sign-in code was invalid, expired or already used.");
            }
            var login = auth.loginAs(userId);
            return login.success() ? new Result(userId, null) : new Result(null, login.error());
        } catch (Exception e) {
            return new Result(null, e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            server.stop(1);
        }
    }

    /**
     * One-time code claim against the shared Verification table: atomic
     * DELETE gated on expiry returns the stored userId exactly once.
     */
    private static String claimCode(String code) throws Exception {
        String identifier = "desktop-oauth:" + code;
        String userId;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT value, expiresAt FROM Verification
                     WHERE identifier = ? AND expiresAt > ?""")) {
            st.setString(1, identifier);
            st.setTimestamp(2, Timestamp.from(Instant.now()));
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                userId = rs.getString("value");
            }
        }
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "DELETE FROM Verification WHERE identifier = ?")) {
            st.setString(1, identifier);
            st.executeUpdate();
        }
        return userId;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    private static String randomToken(int bytes) {
        byte[] raw = new byte[bytes];
        RANDOM.nextBytes(raw);
        return HexFormat.of().formatHex(raw);
    }
}
