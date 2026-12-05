package com.kayde.quizrenderer.core.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Keeps the sign-in session between runs, encrypted with Windows DPAPI, so
 * the file is useless on any other Windows account or machine. Nothing else
 * is ever written: no password, no database setting, no app secret.
 *
 * <p>Off Windows, or when DPAPI is unavailable, the token is kept for this
 * run only and not written to disk. The user then signs in again next time,
 * which is the safe side of that trade.
 */
public final class SessionStore {

    private static final Path FILE = com.kayde.quizrenderer.core.config.AppConfig.CONFIG_DIR.resolve("session.bin");

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(SessionStore.class);

    /** A prefix so an old or foreign file is rejected rather than decrypted. */
    private static final byte[] MAGIC = "QRS1".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    private static volatile String cached;
    private static boolean loaded;

    private SessionStore() {}

    /** The stored token, or null when nobody is signed in on this machine. */
    public static synchronized String token() {
        if (!loaded) {
            loaded = true;
            cached = read();
        }
        return cached;
    }

    public static synchronized void save(String token) {
        cached = token;
        loaded = true;
        if (token == null || token.isBlank()) {
            clear();
            return;
        }
        byte[] plain = token.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] encrypted;
        try {
            encrypted = com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(plain);
        } catch (Throwable t) {
            // No DPAPI (other platform, or the native library did not load):
            // keep the session in memory only. Said out loud, because the
            // effect is that nobody stays signed in between runs.
            LOG.warn("Windows session encryption is unavailable; the sign-in will not be remembered", t);
            return;
        }
        try {
            Files.createDirectories(FILE.getParent());
            Path temp = FILE.resolveSibling("session.tmp");
            Files.write(temp, concat(MAGIC, encrypted));
            restrictToFileOwner(temp);
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            // Non-fatal: the session just will not survive a restart.
            LOG.warn("Could not write the session file {}", FILE, e);
        }
    }

    public static synchronized void clear() {
        cached = null;
        try {
            Files.deleteIfExists(FILE);
        } catch (IOException ignored) {
            // nothing stored
        }
    }

    private static String read() {
        try {
            if (!Files.isRegularFile(FILE)) return null;
            byte[] all = Files.readAllBytes(FILE);
            if (all.length <= MAGIC.length || !startsWith(all, MAGIC)) return null;
            byte[] encrypted = new byte[all.length - MAGIC.length];
            System.arraycopy(all, MAGIC.length, encrypted, 0, encrypted.length);
            byte[] plain = com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(encrypted);
            return new String(plain, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) {
            // Unreadable, foreign, or decrypted under a different Windows
            // account: treat as signed out.
            return null;
        }
    }

    /** Best effort on platforms that honour POSIX permissions; a no-op on Windows. */
    private static void restrictToFileOwner(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (IOException | UnsupportedOperationException ignored) {
            // Windows: the profile directory already limits access to this user.
        }
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] out = new byte[first.length + second.length];
        System.arraycopy(first, 0, out, 0, first.length);
        System.arraycopy(second, 0, out, first.length, second.length);
        return out;
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        if (value.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (value[i] != prefix[i]) return false;
        }
        return true;
    }
}
