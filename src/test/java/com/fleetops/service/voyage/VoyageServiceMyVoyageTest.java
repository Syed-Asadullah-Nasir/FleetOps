package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The operator's own active voyage, for the status panel of the Operator screen (FR-51, FR-60, FR-85, NFR-11). */
@Tag("unit")
class VoyageServiceMyVoyageTest extends VoyageServiceFixture {

    @Test
    void anOperatorGetsTheActiveVoyageOfTheOwnVessel() {
        Voyage voyage = planWestToEast();
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertSame(voyage, service.myActiveVoyage().orElseThrow());
    }

    @Test
    void aVesselWithoutAnActiveVoyageGivesNothing() {
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertTrue(service.myActiveVoyage().isEmpty());
    }

    @Test
    void aCompletedOrCancelledVoyageIsNotActive() {
        Voyage finished = planWestToEast();
        finished.setStatus(VoyageStatus.COMPLETED);
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertTrue(service.myActiveVoyage().isEmpty());

        finished.setStatus(VoyageStatus.CANCELLED);
        assertTrue(service.myActiveVoyage().isEmpty());

        finished.setStatus(VoyageStatus.HELD);
        assertEquals(finished, service.myActiveVoyage().orElseThrow(), "a held voyage is still active");
    }

    @Test
    void anOperatorWithoutAVesselOrWithARetiredOneGetsTheFr85Message() {
        planWestToEast();
        when(auth.currentUser()).thenReturn(OPERATOR);
        vessel.setStatus(VesselStatus.RETIRED);
        ValidationException retired = assertThrows(ValidationException.class, () -> service.myActiveVoyage());
        assertTrue(retired.getMessage().contains("retired"), retired.getMessage());

        com.fleetops.domain.model.User unlinked = new com.fleetops.domain.model.User("uma", "h", "Uma",
                com.fleetops.domain.enums.Role.VESSEL_OPERATOR);
        unlinked.setUserId(77);
        when(auth.currentUser()).thenReturn(unlinked);
        ValidationException none = assertThrows(ValidationException.class, () -> service.myActiveVoyage());
        assertTrue(none.getMessage().contains("not linked to a vessel"), none.getMessage());
    }

    @Test
    void onlyAVesselOperatorMayAskAndNobodyGetsAnotherVesselsVoyage() {
        planWestToEast();
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertThrows(AccessDeniedException.class, () -> service.myActiveVoyage());
        when(auth.currentUser()).thenReturn(ADMIN);
        assertThrows(AccessDeniedException.class, () -> service.myActiveVoyage());
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.myActiveVoyage());
    }
}
