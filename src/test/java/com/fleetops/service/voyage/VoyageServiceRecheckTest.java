package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The voyages offered for a recalculation after a restricted area was deactivated or deleted (FR-73). */
@Tag("unit")
class VoyageServiceRecheckTest extends VoyageServiceFixture {

    @Test
    void aVoyageWithoutARouteIsListed() {
        blockStrait();
        Voyage voyage = planWestToEast();

        assertEquals(RouteStatus.NO_ROUTE, stored(voyage.getVoyageId()).getRouteStatus());
        assertEquals(List.of(stored(voyage.getVoyageId())), service.voyagesToRecheck());
    }

    @Test
    void aHeldVoyageWithARouteIsListed() {
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());

        assertEquals(List.of(stored(voyage.getVoyageId())), service.voyagesToRecheck());
    }

    @Test
    void aVoyageWithARouteThatIsNotHeldIsNotListed() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());

        assertTrue(service.voyagesToRecheck().isEmpty());
    }

    @Test
    void finishedVoyagesAreNotListed() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.cancel(voyage.getVoyageId());

        assertTrue(service.voyagesToRecheck().isEmpty());
    }

    @Test
    void aVoyageThatGotARouteAgainLeavesTheList() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());
        activeZones.clear();

        service.recalculate(voyage.getVoyageId());

        assertTrue(service.voyagesToRecheck().isEmpty());
    }

    @Test
    void theListIsOldestFirst() {
        blockStrait();
        Voyage first = planWestToEast();
        Voyage copy = planCopyOf(first);

        assertEquals(List.of(stored(first.getVoyageId()), copy), service.voyagesToRecheck());
    }

    /** A second blocked voyage of another vessel, stored with a higher id but returned first by the repository. */
    private Voyage planCopyOf(Voyage first) {
        Voyage other = new Voyage();
        other.setVoyageId(first.getVoyageId() + 1);
        other.setVessel(first.getVessel());
        other.setStatus(first.getStatus());
        other.setRouteStatus(RouteStatus.NO_ROUTE);
        storedVoyages.clear();
        storedVoyages.put(other.getVoyageId(), other);
        storedVoyages.put(first.getVoyageId(), first);
        return other;
    }

    @Test
    void onlyDispatchersMayAsk() {
        when(auth.currentUser()).thenReturn(ADMIN);
        assertThrows(AccessDeniedException.class, () -> service.voyagesToRecheck());
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> service.voyagesToRecheck());
    }
}
