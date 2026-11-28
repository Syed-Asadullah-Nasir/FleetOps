package com.fleetops.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher(1_000);

    @Test
    void hashLooksLikeAnIterationSaltAndKeyAndNeverContainsThePassword() {
        String hash = hasher.hash("S3cret!pass");

        String[] parts = hash.split("\\$");
        assertEquals(4, parts.length);
        assertEquals("pbkdf2_sha256", parts[0]);
        assertEquals("1000", parts[1]);
        assertFalse(hash.contains("S3cret!pass"));
        assertTrue(hash.length() <= 255, "must fit the password_hash column");
    }

    @Test
    void theRightPasswordVerifiesAndAWrongOneDoesNot() {
        String hash = hasher.hash("correct horse");

        assertTrue(hasher.verify("correct horse", hash));
        assertFalse(hasher.verify("correct horse ", hash));
        assertFalse(hasher.verify("Correct horse", hash));
        assertFalse(hasher.verify("", hash));
    }

    @Test
    void everyHashUsesANewSaltSoEqualPasswordsGiveDifferentHashes() {
        String first = hasher.hash("same password");
        String second = hasher.hash("same password");

        assertNotEquals(first, second);
        assertTrue(hasher.verify("same password", first));
        assertTrue(hasher.verify("same password", second));
    }

    @Test
    void anEmptyPasswordCanBeHashedAndOnlyMatchesItself() {
        String hash = hasher.hash("");

        assertTrue(hasher.verify("", hash));
        assertFalse(hasher.verify("x", hash));
    }

    @Test
    void unicodePasswordsWork() {
        String hash = hasher.hash("pässwörd-密码-🔐");

        assertTrue(hasher.verify("pässwörd-密码-🔐", hash));
        assertFalse(hasher.verify("passwoerd-密码-🔐", hash));
    }

    @Test
    void aHashMadeWithAnotherIterationCountStillVerifies() {
        String old = new PasswordHasher(500).hash("pw");

        assertTrue(hasher.verify("pw", old), "the iteration count is read from the stored hash");
    }

    @Test
    void theDefaultUsesTheRecommendedIterationCount() {
        String hash = new PasswordHasher().hash("pw");

        assertEquals(String.valueOf(PasswordHasher.DEFAULT_ITERATIONS), hash.split("\\$")[1]);
        assertEquals(600_000, PasswordHasher.DEFAULT_ITERATIONS);
        assertTrue(new PasswordHasher().verify("pw", hash));
    }

    @Test
    void damagedOrMissingHashesNeverVerifyAndNeverThrow() {
        String good = hasher.hash("pw");
        String[] parts = good.split("\\$");

        assertFalse(hasher.verify("pw", null));
        assertFalse(hasher.verify(null, good));
        assertFalse(hasher.verify("pw", ""));
        assertFalse(hasher.verify("pw", "plain-text-password"));
        assertFalse(hasher.verify("pw", "bcrypt$1000$" + parts[2] + "$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$abc$" + parts[2] + "$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$0$" + parts[2] + "$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$99999999999$" + parts[2] + "$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$1000$%%%not-base64%%%$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$1000$" + parts[2] + "$%%%"));
        assertFalse(hasher.verify("pw", parts[0] + "$1000$$" + parts[3]));
        assertFalse(hasher.verify("pw", parts[0] + "$1000$" + parts[2] + "$"));
        assertFalse(hasher.verify("pw", good + "$extra"));
    }

    @Test
    void aTamperedHashDoesNotVerify() {
        String good = hasher.hash("pw");
        String[] parts = good.split("\\$");
        char first = parts[3].charAt(0);
        String changed = (first == 'A' ? 'B' : 'A') + parts[3].substring(1);

        assertFalse(hasher.verify("pw", parts[0] + "$" + parts[1] + "$" + parts[2] + "$" + changed));
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new PasswordHasher(0));
        assertThrows(IllegalArgumentException.class, () -> new PasswordHasher(-5));
        assertThrows(NullPointerException.class, () -> hasher.hash(null));
    }
}
