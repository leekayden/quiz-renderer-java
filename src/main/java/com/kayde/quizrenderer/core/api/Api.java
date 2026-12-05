package com.kayde.quizrenderer.core.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.util.Json;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * The one way this app talks to the server. Every call goes to the web app
 * over HTTPS with the stored session as a bearer token; nothing here knows
 * about databases or holds a secret.
 *
 * <p>A failed call raises {@link ApiException} carrying the server's status
 * and message, so screens can show the same words the website would.
 */
public final class Api {

    /** The site every install talks to. */
    public static final String DEFAULT_SERVER = "https://quiz-renderer.vercel.app";

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Api.class);

    private static volatile String baseUrl = DEFAULT_SERVER;

    // One cookie jar for both clients. In-memory only: it holds the
    // short-lived "access code accepted" cookies the server sets, so this
    // app never needs the code itself.
    private static final CookieManager COOKIES = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);

    // Two clients, because HTTP/2 needs TLS. Without it a client can only ask
    // the server for an upgrade, and some servers (the Next.js dev server
    // among them) drop the connection instead of answering. Over TLS, HTTP/2
    // is negotiated up front and several requests share one connection.
    private static final HttpClient SECURE = newClient(HttpClient.Version.HTTP_2);
    private static final HttpClient PLAIN = newClient(HttpClient.Version.HTTP_1_1);

    private static HttpClient newClient(HttpClient.Version version) {
        return HttpClient.newBuilder()
                .version(version)
                .connectTimeout(Duration.ofSeconds(15))
                // Never follow a redirect: it would carry the session token to
                // whatever address the server named.
                .followRedirects(HttpClient.Redirect.NEVER)
                .cookieHandler(COOKIES)
                .build();
    }

    /** Recent GET answers, so a list that rarely changes is not re-fetched on every screen. */
    private static final java.util.concurrent.ConcurrentHashMap<String, JsonNode> CACHE
            = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> CACHE_TIME
            = new java.util.concurrent.ConcurrentHashMap<>();

    private static HttpClient client() {
        return baseUrl().regionMatches(true, 0, "https://", 0, 8) ? SECURE : PLAIN;
    }

    private Api() {}

    /**
     * A GET answer remembered for {@code ttlMillis}. Meant for lists that
     * change rarely (subjects, groups), which otherwise cost a full
     * round trip on every visit. Any write clears it.
     */
    public static JsonNode getCached(String path, long ttlMillis) throws ApiException {
        Long at = CACHE_TIME.get(path);
        JsonNode cached = at == null ? null : CACHE.get(path);
        if (cached != null && System.currentTimeMillis() - at < ttlMillis) {
            return cached;
        }
        JsonNode fresh = get(path);
        CACHE.put(path, fresh);
        CACHE_TIME.put(path, System.currentTimeMillis());
        return fresh;
    }

    private static void forgetCached() {
        CACHE.clear();
        CACHE_TIME.clear();
    }

    /** Where requests go; {@code server.url} in the config, or the live site. */
    public static String baseUrl() {
        String override = System.getenv("QUIZ_RENDERER_SERVER_URL");
        if (override != null && !override.isBlank()) {
            return override.replaceAll("/+$", "");
        }
        return baseUrl;
    }

    /** Sets the server address. Plain HTTP is allowed for this machine only. */
    public static void setBaseUrl(String url) {
        if (url == null || url.isBlank()) {
            baseUrl = DEFAULT_SERVER;
            return;
        }
        String trimmed = url.trim().replaceAll("/+$", "");
        URI uri = URI.create(trimmed);
        boolean localLoopback = "localhost".equalsIgnoreCase(uri.getHost())
                || "127.0.0.1".equals(uri.getHost()) || "::1".equals(uri.getHost());
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !localLoopback) {
            throw new IllegalArgumentException("Server address must use https.");
        }
        baseUrl = trimmed;
    }

    public static JsonNode get(String path) throws ApiException {
        return send("GET", path, null);
    }

    public static JsonNode post(String path, Object body) throws ApiException {
        return send("POST", path, body);
    }

    public static JsonNode patch(String path, Object body) throws ApiException {
        return send("PATCH", path, body);
    }

    public static JsonNode delete(String path) throws ApiException {
        return send("DELETE", path, null);
    }

    /** True when the server answers at all; used for the status bar. */
    public static boolean reachable() {
        try {
            getCached("/api/subjects", CACHE_TTL_MS);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** How long a remembered list is reused before asking the server again. */
    public static final long CACHE_TTL_MS = 60_000L;

    /** Drops every remembered answer; called when the account changes. */
    public static void forget() {
        forgetCached();
        COOKIES.getCookieStore().removeAll();
    }

    private static JsonNode send(String method, String path, Object body) throws ApiException {
        if (!"GET".equals(method)) {
            // A write may change any list, so nothing remembered is trusted.
            forgetCached();
        }
        String token = SessionStore.token();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", "quiz-renderer-java/" + com.kayde.quizrenderer.App.VERSION);
        if (token != null && !token.isBlank()) {
            request.header("Authorization", "Bearer " + token);
        }
        // The sign-in routes check that a request carrying cookies names its
        // origin; this app's origin is the site itself.
        if (path.startsWith("/api/auth/") && !"GET".equals(method)) {
            request.header("Origin", baseUrl());
        }
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.noBody();
        if (body != null) {
            request.header("Content-Type", "application/json");
            publisher = HttpRequest.BodyPublishers.ofString(Json.write(body));
        }
        request.method(method, publisher);

        HttpResponse<String> response;
        try {
            response = client().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // The user sees the plain sentence; the cause goes to the log for
            // anyone who has to work out why the server could not be reached.
            ApiException unreachable = new ApiException(0,
                    "Cannot reach the server. Check your connection and try again.");
            unreachable.initCause(e);
            LOG.warn("Cannot reach the server at {}", baseUrl(), e);
            throw unreachable;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(0, "The request was cancelled.");
        }

        int status = response.statusCode();
        String text = response.body();
        if (status < 200 || status >= 300) {
            throw new ApiException(status, messageIn(status, text));
        }
        if (text == null || text.isBlank()) {
            return Json.mapper().createObjectNode();
        }
        try {
            return Json.mapper().readTree(text);
        } catch (IOException e) {
            throw new ApiException(status, "The server sent a reply this app could not read.");
        }
    }

    /** The server puts its reason in {@code {"error": "..."}}; fall back to the status. */
    private static String messageIn(int status, String text) {
        if (text != null && !text.isBlank()) {
            try {
                JsonNode node = Json.mapper().readTree(text);
                JsonNode error = node == null ? null : node.get("error");
                if (error != null && error.isTextual() && !error.asText().isBlank()) {
                    return error.asText();
                }
                JsonNode message = node == null ? null : node.get("message");
                if (message != null && message.isTextual() && !message.asText().isBlank()) {
                    return message.asText();
                }
            } catch (IOException ignored) {
                // not JSON: use the generic line below
            }
        }
        if (status == 401) return "Your session has ended. Sign in again.";
        if (status == 403) return "You do not have permission to do that.";
        if (status == 404) return "Not found.";
        if (status == 429) return "Too many attempts. Wait a moment and try again.";
        return "The server could not complete the request (HTTP " + status + ").";
    }

    /** Small helpers for reading server JSON without null-check noise. */
    public static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    static boolean bool(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.asBoolean(false);
    }

    static long number(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? 0 : value.asLong(0);
    }

    static Double decimal(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asDouble();
    }

    /** ISO-8601 text from the server as an {@link java.time.Instant}, or null. */
    public static java.time.Instant instant(JsonNode node, String field) {
        String value = text(node, field);
        return value == null ? null : java.time.Instant.parse(value);
    }

    static Map<String, Object> map(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isObject()) return Map.of();
        return Json.mapper().convertValue(value, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
    }

    /**
     * Query parameters from key/value pairs. Unlike {@code Map.of}, a value
     * may be null: an unset filter is simply left out of the request.
     */
    public static Map<String, Object> params(String... keyAndValue) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < keyAndValue.length; i += 2) {
            out.put(keyAndValue[i], keyAndValue[i + 1]);
        }
        return out;
    }

    /** A query string built from the filters that are actually set. */
    static String query(Map<String, Object> parts) {
        StringJoiner joiner = new StringJoiner();
        parts.forEach((key, value) -> {
            if (value != null && !value.toString().isBlank()) {
                joiner.add(key, value.toString());
            }
        });
        return joiner.toString();
    }

    private static final class StringJoiner {
        private final StringBuilder sb = new StringBuilder();

        void add(String key, String value) {
            sb.append(sb.length() == 0 ? "?" : "&")
                    .append(encode(key)).append('=').append(encode(value));
        }

        private static String encode(String value) {
            return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
        }

        @Override
        public String toString() {
            return sb.toString();
        }
    }
}
