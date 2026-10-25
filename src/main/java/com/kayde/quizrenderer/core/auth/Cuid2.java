package com.kayde.quizrenderer.core.auth;

import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * cuid2-style id generator. Prisma/Better Auth ids are client-generated
 * strings, so any unique ≤191-char id works; this shape (letter + base36
 * timestamp + counter + random) keeps new rows indistinguishable from
 * web-created ones.
 */
public final class Cuid2 {

    private static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyz";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong COUNTER = new AtomicLong(RANDOM.nextInt(1 << 20));

    private Cuid2() {}

    public static String next() {
        StringBuilder sb = new StringBuilder(24);
        sb.append('c');
        // Timestamp (ms since epoch) in base36, fixed-ish width.
        String ts = Long.toString(System.currentTimeMillis(), 36);
        sb.append(ts);
        // Process-unique counter + randomness, base36.
        sb.append(Long.toString(COUNTER.incrementAndGet() & 0xFFFFFFFFL, 36));
        for (int i = 0; i < 12; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(36)));
        }
        return sb.toString();
    }
}
