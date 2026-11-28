package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AccountRulesTest {

    @Test
    void requireTextTrimsAndReturnsTheText() {
        assertEquals("ada", AccountRules.requireText("  ada ", "username", "A user name", 50));
    }

    @Test
    void requireTextRejectsMissingBlankAndTooLongText() {
        ValidationException missing = assertThrows(ValidationException.class,
                () -> AccountRules.requireText(null, "username", "A user name", 50));
        assertEquals("username", missing.getField());
        assertEquals("A user name is required.", missing.getMessage());
        assertThrows(ValidationException.class, () -> AccountRules.requireText("   ", "username", "A user name", 50));
        ValidationException tooLong = assertThrows(ValidationException.class,
                () -> AccountRules.requireText("abcd", "username", "A user name", 3));
        assertEquals("A user name can have at most 3 characters.", tooLong.getMessage());
    }

    @Test
    void requirePasswordOnlyRefusesMissingOrBlank() {
        assertThrows(ValidationException.class, () -> AccountRules.requirePassword(null));
        assertThrows(ValidationException.class, () -> AccountRules.requirePassword(""));
        assertThrows(ValidationException.class, () -> AccountRules.requirePassword("   "));
        assertDoesNotThrow(() -> AccountRules.requirePassword("x"));
    }
}
