package com.kayde.quizrenderer.core.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.kayde.quizrenderer.core.auth.Cuid2;
import com.kayde.quizrenderer.core.config.AppConfig;
import com.kayde.quizrenderer.core.db.Database;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Result webhook delivery (lib/external/webhooks.ts parity): when a
 * submitted attempt belongs to a source-app quiz, POST a signed payload to
 * that app's callback URL. One ResultDelivery row per attempt (idempotent),
 * first attempt inline, retries with 1.5s×n backoff on a scheduler, FAILED
 * at 10 attempts, plus a batch retry entry point (retryPendingDeliveries).
 *
 * <p>Signature scheme (identical to the web app):
 * X-QR-Timestamp = unix seconds; X-QR-Signature = HMAC-SHA256(secret,
 * "timestamp.body") hex; 10s request timeout.
 */
public final class DeliveryService {

    private static final int MAX_DELIVERY_ATTEMPTS_PER_RUN = 3;
    private static final int RETRY_CAP = 10;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "qrj-delivery-retry");
                t.setDaemon(true);
                return t;
            });

    private final AppConfig config;

    public DeliveryService(AppConfig config) {
        this.config = config;
    }

    /** App config from the externalApps JSON property. */
    public record ExternalApp(String name, String apiKey, String secret, String callbackUrl) {}

    public java.util.Map<String, ExternalApp> externalApps() {
        java.util.Map<String, ExternalApp> out = new java.util.LinkedHashMap<>();
        try {
            JsonNode parsed = com.kayde.quizrenderer.core.util.Json.mapper()
                    .readTree(config.externalAppsJson());
            parsed.fields().forEachRemaining(e -> {
                JsonNode v = e.getValue();
                if (v.hasNonNull("apiKey") && v.hasNonNull("secret") && v.hasNonNull("callbackUrl")) {
                    out.put(e.getKey(), new ExternalApp(e.getKey(),
                            v.get("apiKey").asText(), v.get("secret").asText(),
                            v.get("callbackUrl").asText()));
                }
            });
        } catch (Exception ignored) {
        }
        return out;
    }

    public static String signPayload(String secret, String timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public record Outcome(String status, String app) {}

    /**
     * Queue + attempt delivery for a submitted attempt. Returns null when the
     * quiz is native, the user has no matching external identity, a delivery
     * is already queued, or the app is not configured.
     */
    public Outcome queueResultDelivery(String attemptId) throws Exception {
        String sourceApp;
        String externalQuizId;
        String externalUserId;
        double score;
        String responses;
        Instant startedAt;
        Instant submittedAt;
        String quizId;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT a.id, a.status, a.score, a.responses, a.startedAt, a.submittedAt,
                            q.id AS quizId, q.sourceApp, q.externalId
                     FROM QuizAttempt a JOIN Quiz q ON q.id = a.quizId
                     WHERE a.id = ?""")) {
            st.setString(1, attemptId);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                if (rs.getString("sourceApp") == null || rs.getString("externalId") == null
                        || rs.getObject("score") == null) {
                    return null;
                }
                sourceApp = rs.getString("sourceApp");
                externalQuizId = rs.getString("externalId");
                score = rs.getDouble("score");
                responses = rs.getString("responses");
                startedAt = rs.getTimestamp("startedAt").toInstant();
                submittedAt = rs.getTimestamp("submittedAt").toInstant();
                quizId = rs.getString("quizId");
            }
        }

        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT externalUserId FROM ExternalIdentity
                     WHERE sourceApp = ? AND userId = (SELECT userId FROM QuizAttempt WHERE id = ?)""")) {
            st.setString(1, sourceApp);
            st.setString(2, attemptId);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                externalUserId = rs.getString(1);
            }
        }

        ExternalApp app = externalApps().get(sourceApp);
        if (app == null) return null;

        String payload = com.kayde.quizrenderer.core.util.Json.write(java.util.Map.of(
                "event", "attempt.submitted",
                "attemptId", attemptId,
                "sourceApp", sourceApp,
                "externalUserId", externalUserId,
                "externalQuizId", externalQuizId,
                "quizId", quizId,
                "score", score,
                "responses", com.kayde.quizrenderer.core.util.Json.mapper().readTree(responses),
                "startedAt", startedAt.toString(),
                "submittedAt", submittedAt == null ? "" : submittedAt.toString()));

        String deliveryId;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     INSERT INTO ResultDelivery (id, attemptId, sourceApp, targetUrl, payload, status,
                                                 attempts, createdAt, updatedAt)
                     VALUES (?, ?, ?, ?, CAST(? AS JSON), 'PENDING', 0, ?, ?)""")) {
            String id = Cuid2.next();
            st.setString(1, id);
            st.setString(2, attemptId);
            st.setString(3, sourceApp);
            st.setString(4, app.callbackUrl());
            st.setString(5, payload);
            st.setTimestamp(6, Timestamp.from(Instant.now()));
            st.setTimestamp(7, Timestamp.from(Instant.now()));
            st.executeUpdate();
            deliveryId = id;
        } catch (Exception duplicateAttemptId) {
            return null; // already queued
        }

        // First attempt inline; retries scheduled with backoff (web: after()).
        boolean delivered = attemptOnce(deliveryId, app.secret());
        if (!delivered) {
            for (int n = 2; n <= MAX_DELIVERY_ATTEMPTS_PER_RUN; n++) {
                final long delayMs = (long) (n * 1500L);
                final String id = deliveryId;
                final String secret = app.secret();
                scheduler.schedule(() -> {
                    try {
                        attemptOnce(id, secret);
                    } catch (Exception ignored) {
                    }
                }, delayMs, TimeUnit.MILLISECONDS);
            }
        }

        String status;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT status FROM ResultDelivery WHERE id = ?")) {
            st.setString(1, deliveryId);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                status = rs.getString(1);
            }
        }
        return new Outcome(status, sourceApp);
    }

    private boolean attemptOnce(String deliveryId, String secret) throws Exception {
        String targetUrl;
        String payload;
        int attempts;
        String status;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement(
                     "SELECT targetUrl, payload, attempts, status FROM ResultDelivery WHERE id = ?")) {
            st.setString(1, deliveryId);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return true;
                targetUrl = rs.getString("targetUrl");
                payload = rs.getString("payload");
                attempts = rs.getInt("attempts");
                status = rs.getString("status");
            }
        }
        if ("DELIVERED".equals(status)) return true;

        String body = payload;
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String error = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(targetUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-QR-Timestamp", timestamp)
                    .header("X-QR-Signature", signPayload(secret, timestamp, body))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                error = "HTTP " + response.statusCode();
            }
        } catch (Exception e) {
            error = e.getMessage();
        }

        int newAttempts = attempts + 1;
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     UPDATE ResultDelivery
                     SET attempts = ?, lastError = ?,
                         status = ?, deliveredAt = ?, updatedAt = ?
                     WHERE id = ?""")) {
            st.setInt(1, newAttempts);
            st.setString(2, error);
            st.setString(3, error == null ? "DELIVERED"
                    : (newAttempts >= RETRY_CAP ? "FAILED" : "PENDING"));
            st.setTimestamp(4, error == null ? Timestamp.from(Instant.now()) : null);
            st.setTimestamp(5, Timestamp.from(Instant.now()));
            st.setString(6, deliveryId);
            st.executeUpdate();
        }
        return error == null;
    }

    /** Batch retry of stuck deliveries (web /api/external/retry-deliveries parity). */
    public int retryPendingDeliveries(String sourceApp) throws Exception {
        ExternalApp app = externalApps().get(sourceApp);
        if (app == null) return 0;
        java.util.List<String> stuck = new java.util.ArrayList<>();
        try (Connection c = Database.connection();
             PreparedStatement st = c.prepareStatement("""
                     SELECT id FROM ResultDelivery
                     WHERE sourceApp = ? AND status IN ('PENDING', 'FAILED') AND attempts < ?
                     ORDER BY createdAt ASC LIMIT 25""")) {
            st.setString(1, sourceApp);
            st.setInt(2, RETRY_CAP);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) stuck.add(rs.getString(1));
            }
        }
        for (String id : stuck) {
            for (int n = 1; n <= MAX_DELIVERY_ATTEMPTS_PER_RUN; n++) {
                if (attemptOnce(id, app.secret())) break;
                Thread.sleep(n * 1500L);
            }
        }
        return stuck.size();
    }

    public void shutdown() {
        scheduler.shutdownNow();
    }
}
