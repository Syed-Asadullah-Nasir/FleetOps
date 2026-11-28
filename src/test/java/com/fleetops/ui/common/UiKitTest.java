package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UiKitTest {

    @Test
    void numbersAcceptADotOrACommaAndSpaces() {
        assertEquals(12.5, UiKit.number(" 12.5 ", "The speed"));
        assertEquals(12.5, UiKit.number("12,5", "The speed"));
        assertEquals(-3, UiKit.number("-3", "The heading"));
    }

    @Test
    void anEmptyOptionalNumberIsNull() {
        assertNull(UiKit.optionalNumber("  ", "The burn rate"));
        assertNull(UiKit.optionalNumber(null, "The burn rate"));
    }

    @Test
    void textThatIsNotANumberGivesAPlainMessage() {
        ValidationException e = assertThrows(ValidationException.class, () -> UiKit.number("fast", "The speed"));
        assertEquals("The speed must be a number, for example 12.5.", e.getMessage());
        assertThrows(ValidationException.class, () -> UiKit.number("NaN", "The speed"));
        assertThrows(ValidationException.class, () -> UiKit.number("Infinity", "The speed"));
        assertEquals("The speed is required.",
                assertThrows(ValidationException.class, () -> UiKit.number("", "The speed")).getMessage());
    }

    @Test
    void numbersAreShownWithoutNeedlessZeros() {
        assertEquals("12.5", UiKit.plain(12.50));
        assertEquals("100", UiKit.plain(100.0));
        assertEquals("", UiKit.plain(null));
        assertEquals("12.3", UiKit.oneDecimal(12.345));
        assertEquals("", UiKit.oneDecimal(null));
    }
}
