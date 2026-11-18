package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.Test;

class AdminKitTest {

    @Test
    void numbersAcceptADotOrACommaAndSpaces() {
        assertEquals(12.5, AdminKit.number(" 12.5 ", "The speed"));
        assertEquals(12.5, AdminKit.number("12,5", "The speed"));
        assertEquals(-3, AdminKit.number("-3", "The heading"));
    }

    @Test
    void anEmptyOptionalNumberIsNull() {
        assertNull(AdminKit.optionalNumber("  ", "The burn rate"));
        assertNull(AdminKit.optionalNumber(null, "The burn rate"));
    }

    @Test
    void textThatIsNotANumberGivesAPlainMessage() {
        ValidationException e = assertThrows(ValidationException.class, () -> AdminKit.number("fast", "The speed"));
        assertEquals("The speed must be a number, for example 12.5.", e.getMessage());
        assertThrows(ValidationException.class, () -> AdminKit.number("NaN", "The speed"));
        assertThrows(ValidationException.class, () -> AdminKit.number("Infinity", "The speed"));
        assertEquals("The speed is required.",
                assertThrows(ValidationException.class, () -> AdminKit.number("", "The speed")).getMessage());
    }

    @Test
    void numbersAreShownWithoutNeedlessZeros() {
        assertEquals("12.5", AdminKit.plain(12.50));
        assertEquals("100", AdminKit.plain(100.0));
        assertEquals("", AdminKit.plain(null));
        assertEquals("12.3", AdminKit.oneDecimal(12.345));
        assertEquals("", AdminKit.oneDecimal(null));
    }
}
