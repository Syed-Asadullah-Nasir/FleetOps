package com.fleetops.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExceptionsTest {

    @Test
    void validationExceptionNamesTheField() {
        ValidationException e = new ValidationException("username", "A user name is required.");

        assertEquals("username", e.getField());
        assertEquals("A user name is required.", e.getMessage());
        assertTrue(e instanceof FleetOpsException);
    }

    @Test
    void authenticationAndAccessDeniedCarryTheirMessage() {
        assertEquals("Invalid username or password.", new AuthenticationException("Invalid username or password.").getMessage());
        assertEquals("Not allowed.", new AccessDeniedException("Not allowed.").getMessage());
        assertTrue(new AuthenticationException("x") instanceof FleetOpsException);
        assertTrue(new AccessDeniedException("x") instanceof FleetOpsException);
    }

    @Test
    void concurrentUpdateAsksTheUserToReload() {
        ConcurrentUpdateException e = new ConcurrentUpdateException("Voyage");

        assertEquals("Voyage", e.getEntityName());
        assertTrue(e.getMessage().contains("Voyage"));
        assertTrue(e.getMessage().contains("reload"));
        assertTrue(e instanceof FleetOpsException);
    }

    @Test
    void noRouteAvailableNamesBothEndsAndTheReason() {
        NoRouteAvailableException e = new NoRouteAvailableException("Doha", "Muscat", "the strait is blocked.");

        assertEquals("Doha", e.getOrigin());
        assertEquals("Muscat", e.getDestination());
        assertEquals("the strait is blocked.", e.getReason());
        assertEquals("No route available from Doha to Muscat: the strait is blocked.", e.getMessage());
        assertTrue(e instanceof FleetOpsException);
    }

    @Test
    void concurrentUpdateKeepsTheTechnicalCause() {
        IllegalStateException cause = new IllegalStateException("stale");

        ConcurrentUpdateException e = new ConcurrentUpdateException("Alert", cause);

        assertSame(cause, e.getCause());
        assertEquals("Alert", e.getEntityName());
        assertTrue(e.getMessage().contains("Alert"));
    }
}
