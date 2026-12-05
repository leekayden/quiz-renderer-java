package com.kayde.quizrenderer.core.auth;

import com.kayde.quizrenderer.core.api.Api;
import com.kayde.quizrenderer.core.api.ApiException;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.i18n.I18n;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Google sign-in for the desktop app (RFC 8252 loopback-redirect style):
 *
 * <ol>
 *   <li>Start a loopback HTTP listener on 127.0.0.1 (config port).</li>
 *   <li>Open the system browser at the web app's /desktop/oauth-start route
 *       with that port and a random state.</li>
 *   <li>The user signs in with Google in the browser. The site stores a
 *       one-time code and redirects the browser to
 *       http://127.0.0.1:port/callback?code=…&amp;state=….</li>
 *   <li>The app checks the state and exchanges the code for a session token
 *       at the web app's /api/desktop/session route.</li>
 * </ol>
 *
 * <p>The browser's own session never leaves the browser, and this app holds
 * nothing but the session token it was given.
 */
public final class DesktopOAuth {

    /** A finished pairing: the session token and the user it belongs to. */
    public record Result(String token, JsonNode user, String error) {
        public boolean success() {
            return token != null;
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private DesktopOAuth() {}

    public static Result run(AppConfig config) {
        String state = randomToken(24);
        int port = config.loopbackPort();

        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (Exception e) {
            return new Result(null, null, I18n.tr("auth.oauthPort", port, e.getMessage()));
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
            if (!java.awt.Desktop.isDesktopSupported()
                    || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                return new Result(null, null, I18n.tr("auth.oauthNoBrowser"));
            }
            URI startUrl = URI.create(Api.baseUrl() + "/desktop/oauth-start?port="
                    + port + "&state=" + state);
            java.awt.Desktop.getDesktop().browse(startUrl);

            // Wait up to 5 minutes for the browser round-trip.
            if (!done.await(5, TimeUnit.MINUTES)) {
                return new Result(null, null, "Sign-in timed out — no browser callback arrived.");
            }
            if (codeOut[0] == null) {
                return new Result(null, null, I18n.tr("auth.oauthNoCode"));
            }
            if (!state.equals(stateOut[0])) {
                return new Result(null, null, I18n.tr("auth.oauthStateMismatch"));
            }
            return exchange(codeOut[0], state);
        } catch (Exception e) {
            return new Result(null, null, e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            server.stop(1);
        }
    }

    /** Swaps the one-time code for a session; the server claims the code once. */
    private static Result exchange(String code, String state) {
        try {
            JsonNode body = Api.post("/api/desktop/session", Map.of("code", code, "state", state));
            String token = Api.text(body, "token");
            if (token == null || body.get("user") == null) {
                return new Result(null, null, I18n.tr("auth.oauthCodeInvalid"));
            }
            return new Result(token, body.get("user"), null);
        } catch (ApiException e) {
            return new Result(null, null, I18n.tr("auth.oauthCodeInvalid"));
        }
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
