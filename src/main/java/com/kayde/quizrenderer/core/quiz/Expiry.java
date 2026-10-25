package com.kayde.quizrenderer.core.quiz;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Quiz lifetime rules (lib/quiz-expiry.ts): 7-day default TTL, lazy expiry
 * (nothing sweeps — every read filters), restore-by-date semantics and the
 * human labels shown on cards and detail screens.
 */
public final class Expiry {

    public static final int DEFAULT_TTL_DAYS = 7;

    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

    private Expiry() {}

    public static Instant defaultExpiresAt(Instant from) {
        return from.plusSeconds((long) DEFAULT_TTL_DAYS * 24 * 60 * 60);
    }

    public static boolean isExpired(Instant expiresAt, Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }

    public static boolean isExpired(Instant expiresAt) {
        return isExpired(expiresAt, Instant.now());
    }

    public static String formatDate(Instant d) {
        return SHORT_DATE.format(LocalDate.ofInstant(d, ZoneId.systemDefault()));
    }

    /** "3 days left" / "Expires tomorrow" / "Expired" / "Expires Mar 3, 2027". */
    public static String label(Instant expiresAt, Instant now) {
        long ms = expiresAt.toEpochMilli() - now.toEpochMilli();
        if (ms <= 0) return "Expired";
        long days = (long) Math.ceil(ms / (24.0 * 60 * 60 * 1000));
        if (days == 1) return "Expires tomorrow";
        if (days <= 7) return days + " days left";
        return "Expires " + formatDate(expiresAt);
    }

    public static String label(Instant expiresAt) {
        return label(expiresAt, Instant.now());
    }

    /** Minimum restore date (tomorrow) for the date picker. */
    public static LocalDate minRestoreDate(Instant now) {
        return LocalDate.ofInstant(now.plusSeconds(24 * 60 * 60), ZoneId.systemDefault());
    }

    /** Default restore target: now + 7 days. */
    public static LocalDate defaultRestoreDate(Instant now) {
        return LocalDate.ofInstant(defaultExpiresAt(now), ZoneId.systemDefault());
    }

    /**
     * Restore target: end-of-day local time of the picked date (the web app
     * parses YYYY-MM-DD into 23:59:59.999 local).
     */
    public static Instant restoreEndOfDay(LocalDate date) {
        return date.atTime(23, 59, 59, 999_000_000).atZone(ZoneId.systemDefault()).toInstant();
    }

    /** True when the stored DATETIME (read as UTC) is in the past. */
    public static boolean isExpired(java.sql.Timestamp expiresAt) {
        return expiresAt == null || isExpired(expiresAt.toInstant());
    }

    public static LocalDateTime asUtcLocal(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneId.of("UTC"));
    }
}
