package com.fleetops.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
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
    void confirmationRequiredGivesBothDistancesInPlainWords() {
        ConfirmationRequiredException e = new ConfirmationRequiredException(42.25, 7.0);

        assertEquals(42.25, e.getDistanceNm());
        assertEquals(7.0, e.getLimitNm());
        assertEquals("The new position is 42.3 NM from the previous one, but the vessel could only have travelled "
                + "7.0 NM since then. Please confirm that the position is correct.", e.getMessage());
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

    @Test
    void vesselsInsideAreaListsEveryVesselAndAsksToConfirm() {
        VesselsInsideAreaException e = new VesselsInsideAreaException("Red Zone", List.of("MV-3 Cygnus", "MV-11 Kestrel"));

        assertEquals(List.of("MV-3 Cygnus", "MV-11 Kestrel"), e.getVessels());
        assertTrue(e.getMessage().startsWith("2 vessels are inside the restricted area Red Zone"), e.getMessage());
        assertTrue(e.getMessage().contains("- MV-11 Kestrel"));
        assertTrue(e.getMessage().contains("confirm"));
        assertTrue(e instanceof FleetOpsException);
    }

    @Test
    void vesselsInsideAreaUsesTheSingularForOneVessel() {
        assertTrue(new VesselsInsideAreaException(null, List.of("MV-3 Cygnus")).getMessage()
                .startsWith("1 vessel is inside this restricted area"));
        assertThrows(IllegalArgumentException.class, () -> new VesselsInsideAreaException("A", List.of()));
    }
}
