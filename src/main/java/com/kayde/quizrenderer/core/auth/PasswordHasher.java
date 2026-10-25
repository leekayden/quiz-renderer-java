package com.kayde.quizrenderer.core.auth;

import org.bouncycastle.crypto.generators.SCrypt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.HexFormat;

/**
 * Password hashing compatible with the web app's Better Auth setup
 * (@better-auth/utils password.node): scrypt N=16384, r=16, p=1, dkLen=64,
 * NFKC-normalised password, 16-byte hex salt string, stored as
 * "salt:hash" with both halves hex. Verified against vectors produced by
 * the real implementation.
 */
public final class PasswordHasher {

    private static final int N = 16384;
    private static final int R = 16;
    private static final int P = 1;
    private static final int DK_LEN = 64;

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {}

    public static String hash(String password) {
        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = HexFormat.of().formatHex(saltBytes);
        return salt + ":" + computeHex(password, salt);
    }

    public static boolean verify(String storedHash, String password) {
        if (storedHash == null) return false;
        int colon = storedHash.indexOf(':');
        if (colon <= 0 || colon == storedHash.length() - 1) return false;
        String salt = storedHash.substring(0, colon);
        String expected = storedHash.substring(colon + 1);
        String actual = computeHex(password, salt);
        return constantTimeEquals(expected, actual);
    }

    private static String computeHex(String password, String salt) {
        byte[] pw = Normalizer.normalize(password, Normalizer.Form.NFKC)
                .getBytes(StandardCharsets.UTF_8);
        byte[] saltBytes = salt.getBytes(StandardCharsets.UTF_8);
        try {
            // BC's argument order is (password, salt, N, r, p, dkLen).
            byte[] key = SCrypt.generate(pw, saltBytes, N, R, P, DK_LEN);
            return HexFormat.of().formatHex(key);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("scrypt failed", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
