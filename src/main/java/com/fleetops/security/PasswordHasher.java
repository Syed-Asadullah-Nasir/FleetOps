package com.fleetops.security;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Turns passwords into salted hashes and checks passwords against them (NFR-10).
 *
 * <p>It uses PBKDF2 with HMAC-SHA256 from the JDK and a new random salt for every password. A
 * stored hash has the form {@code pbkdf2_sha256$iterations$salt$hash} (salt and hash in Base64).
 * The number of iterations is part of the stored text, so it can be raised later and old
 * passwords still work. Plain passwords are never stored or logged.
 */
public class PasswordHasher {

    /** Number of PBKDF2 iterations used for new hashes (OWASP recommendation for PBKDF2-HMAC-SHA256). */
    public static final int DEFAULT_ITERATIONS = 600_000;

    private static final String PREFIX = "pbkdf2_sha256";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    /** Upper limit when reading a stored hash, so a damaged value cannot make a login run for hours. */
    private static final int MAX_ITERATIONS = 10_000_000;

    private final int iterations;
    private final SecureRandom random = new SecureRandom();

    /**
     * Creates a hasher that uses {@value #DEFAULT_ITERATIONS} iterations for new hashes.
     */
    public PasswordHasher() {
        this(DEFAULT_ITERATIONS);
    }

    /**
     * Creates a hasher with a chosen number of iterations; a small number is meant for tests.
     *
     * @param iterations how many iterations new hashes use, at least 1
     * @throws IllegalArgumentException if {@code iterations} is less than 1
     */
    public PasswordHasher(int iterations) {
        if (iterations < 1) {
            throw new IllegalArgumentException("iterations must be at least 1 but was " + iterations);
        }
        this.iterations = iterations;
    }

    /**
     * Hashes a password with a new random salt.
     *
     * @param password the plain password
     * @return the hash text to store in the database
     * @throws NullPointerException if {@code password} is {@code null}
     */
    public String hash(String password) {
        Objects.requireNonNull(password, "password");
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] key = derive(password, salt, iterations);
        Base64.Encoder encoder = Base64.getEncoder();
        return PREFIX + "$" + iterations + "$" + encoder.encodeToString(salt) + "$" + encoder.encodeToString(key);
    }

    /**
     * Checks a password against a stored hash.
     *
     * @param password the plain password that was entered
     * @param hash the stored hash from {@link #hash(String)}
     * @return {@code true} if the password matches; {@code false} if it does not, or if either
     *         value is {@code null} or the hash is damaged
     */
    public boolean verify(String password, String hash) {
        if (password == null || hash == null) {
            return false;
        }
        String[] parts = hash.split("\\$", -1);
        if (parts.length != 4 || !PREFIX.equals(parts[0])) {
            return false;
        }
        try {
            int storedIterations = Integer.parseInt(parts[1]);
            if (storedIterations < 1 || storedIterations > MAX_ITERATIONS) {
                return false;
            }
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            if (salt.length == 0 || expected.length == 0) {
                return false;
            }
            byte[] actual = derive(password, salt, storedIterations, expected.length * 8);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        return derive(password, salt, iterations, KEY_BITS);
    }

    private static byte[] derive(String password, byte[] salt, int iterations, int keyBits) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, keyBits);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password hashing is not available on this Java installation", e);
        } finally {
            spec.clearPassword();
        }
    }
}
