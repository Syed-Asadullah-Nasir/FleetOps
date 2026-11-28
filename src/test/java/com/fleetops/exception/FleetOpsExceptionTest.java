package com.fleetops.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FleetOpsExceptionTest {

    @Test
    void keepsTheUserMessage() {
        FleetOpsException e = new FleetOpsException("The vessel could not be saved.");

        assertEquals("The vessel could not be saved.", e.getMessage());
        assertNull(e.getCause());
    }

    @Test
    void keepsTheTechnicalCauseSeparately() {
        SQLException cause = new SQLException("duplicate key");

        FleetOpsException e = new FleetOpsException("The port already exists.", cause);

        assertEquals("The port already exists.", e.getMessage());
        assertSame(cause, e.getCause());
    }

    @Test
    void isUncheckedSoCallersNeedNoThrowsClause() {
        assertTrue(RuntimeException.class.isAssignableFrom(FleetOpsException.class));
    }
}
