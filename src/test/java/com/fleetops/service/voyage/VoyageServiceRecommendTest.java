package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** VoyageService.recommendDiversion: Dispatcher only, and it never changes anything (FR-27 to FR-30, NFR-11). */
@Tag("unit")
class VoyageServiceRecommendTest extends VoyageServiceFixture {

    @Test
    void aBlockedVoyageGetsTheNearestReachablePortRecommended() {
        blockStrait();
        Voyage voyage = planWestToEast();

        DiversionRecommendation result = service.recommendDiversion(voyage.getVoyageId());

        assertEquals(Situation.OUTSIDE_BLOCKED, result.situation());
        assertEquals("South West", result.recommended().orElseThrow().port().getName());
    }

    @Test
    void aVesselAlreadyAtItsDestinationIsToldSoInsteadOfGettingOptions() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(east.getLocation());

        DiversionRecommendation result = service.recommendDiversion(voyage.getVoyageId());

        assertEquals(Situation.AT_DESTINATION, result.situation());
        assertEquals("Aurora is already at East Harbour.", result.message());
        assertEquals(0, result.options().size());
    }

    @Test
    void aVesselAtAPortIsNotOfferedThePortItIsAt() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        blockStrait();
        vessel.setPosition(southWest.getLocation());

        DiversionRecommendation result = service.recommendDiversion(voyage.getVoyageId());

        assertEquals(0, result.options().stream().filter(o -> o.kind() == DiversionOption.Kind.PORT
                && o.port().equals(southWest)).count());
        assertTrue(result.options().stream().anyMatch(o -> o.kind() == DiversionOption.Kind.STAY_AT_PORT
                && o.port().equals(southWest)), "a vessel at a port stays there instead of holding position");
    }

    @Test
    void theRecommendationSavesNothingAndPublishesNothing() {
        blockStrait();
        Voyage voyage = planWestToEast();
        clearInvocations(voyages, vessels, audit);
        int events = published.size();

        service.recommendDiversion(voyage.getVoyageId());

        verify(voyages, never()).save(any());
        verify(vessels, never()).save(any());
        verifyNoInteractions(audit);
        assertEquals(events, published.size());
        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        assertEquals(east, voyage.getDestination());
    }

    @Test
    void onlyDispatchersAskForARecommendation() {
        blockStrait();
        Voyage voyage = planWestToEast();

        when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> service.recommendDiversion(voyage.getVoyageId()));
        when(auth.currentUser()).thenReturn(ADMIN);
        assertThrows(AccessDeniedException.class, () -> service.recommendDiversion(voyage.getVoyageId()));
    }

    @Test
    void unknownAndFinishedVoyagesAreRejected() {
        Voyage voyage = planWestToEast();
        service.cancel(voyage.getVoyageId());

        assertEquals("voyageId", assertThrows(ValidationException.class, () -> service.recommendDiversion(99)).getField());
        assertEquals("status",
                assertThrows(ValidationException.class, () -> service.recommendDiversion(voyage.getVoyageId())).getField());
    }
}
