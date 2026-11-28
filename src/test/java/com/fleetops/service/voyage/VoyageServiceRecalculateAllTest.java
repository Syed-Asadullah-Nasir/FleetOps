package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** "Recalculate all" on the Voyages tab: which voyages, what happens to them, the summary and the permission. */
@Tag("unit")
class VoyageServiceRecalculateAllTest extends VoyageServiceFixture {

    private int nextVesselId = 10;

    /** A stored voyage of its own vessel at the fixture position, West to East. */
    private Voyage stored(int voyageId, VoyageStatus status, RouteStatus route) {
        Vessel other = new Vessel("V-" + nextVesselId, "Ship " + nextVesselId, "Container", 9000, 5000, 0.5, 14,
                vessel.getPosition());
        other.setVesselId(nextVesselId++);
        other.setStatus(status == VoyageStatus.HELD ? VesselStatus.HELD : VesselStatus.IDLE);
        Voyage voyage = new Voyage(other, west, east, DISPATCHER, DEPARTURE);
        voyage.setVoyageId(voyageId);
        voyage.setStatus(status);
        voyage.setRouteStatus(route);
        storedVoyages.put(voyageId, voyage);
        return voyage;
    }

    @Test
    void blockedVoyagesGetARouteAndHeldOnesWithoutARouteResume() {
        Voyage planned = stored(1, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
        Voyage heldBlocked = stored(2, VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        Voyage diverted = stored(3, VoyageStatus.DIVERTED, RouteStatus.ROUTED);
        List<int[]> progress = new ArrayList<>();

        RecalculationSummary summary = service.recalculateUnfinished((done, total) -> progress.add(new int[] {done, total}));

        assertEquals(3, summary.routed());
        assertEquals(3, summary.recalculated());
        assertTrue(summary.stillNoRoute().isEmpty());
        assertEquals(RouteStatus.ROUTED, planned.getRouteStatus());
        assertFalse(planned.getRoute().isEmpty());
        assertEquals(VoyageStatus.PLANNED, heldBlocked.getStatus(), "a held voyage without a route resumes (FR-73)");
        assertEquals(RouteStatus.ROUTED, diverted.getRouteStatus());
        assertEquals(3, progress.size());
        assertEquals(3, progress.get(2)[0]);
        assertEquals(3, progress.get(2)[1]);
    }

    @Test
    void aVoyageThatIsStillBlockedIsListed() {
        blockStrait();
        stored(1, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        stored(2, VoyageStatus.IN_TRANSIT, RouteStatus.NO_ROUTE);

        RecalculationSummary summary = service.recalculateUnfinished(null);

        assertEquals(0, summary.routed());
        assertEquals(List.of("V-1 V-10 Ship 10 to East Harbour", "V-2 V-11 Ship 11 to East Harbour"), summary.stillNoRoute());
        assertEquals(2, summary.recalculated());
    }

    @Test
    void overriddenVoyagesAndVoyagesHeldOnPurposeAreLeftAsTheyAre() {
        Voyage overridden = stored(1, VoyageStatus.IN_TRANSIT, RouteStatus.OVERRIDDEN);
        Voyage heldOnPurpose = stored(2, VoyageStatus.HELD, RouteStatus.ROUTED);

        RecalculationSummary summary = service.recalculateUnfinished(null);

        assertEquals(0, summary.recalculated());
        assertEquals(2, summary.skipped().size());
        assertTrue(summary.skipped().get(0).contains("overridden"));
        assertTrue(summary.skipped().get(1).contains("held with a route"));
        assertEquals(RouteStatus.OVERRIDDEN, overridden.getRouteStatus());
        assertEquals(VoyageStatus.HELD, heldOnPurpose.getStatus(), "not resumed");
        verify(voyages, never()).save(any());
    }

    @Test
    void finishedVoyagesAreNotTouched() {
        stored(1, VoyageStatus.COMPLETED, RouteStatus.NO_ROUTE);
        stored(2, VoyageStatus.CANCELLED, RouteStatus.NO_ROUTE);
        List<int[]> progress = new ArrayList<>();

        RecalculationSummary summary = service.recalculateUnfinished((done, total) -> progress.add(new int[] {done, total}));

        assertEquals(0, summary.recalculated());
        assertTrue(summary.skipped().isEmpty());
        assertTrue(progress.isEmpty());
        verify(voyages, never()).save(any());
    }

    @Test
    void oneFailureDoesNotStopTheOthers() {
        stored(1, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
        stored(2, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
        // Voyage 1 disappears between listing and loading (deleted meanwhile).
        when(voyages.findById(1)).thenReturn(Optional.empty());

        RecalculationSummary summary = service.recalculateUnfinished(null);

        assertEquals(1, summary.failed().size());
        assertTrue(summary.failed().get(0).startsWith("V-1 "));
        assertEquals(1, summary.routed(), "voyage 2 is still recalculated");
    }

    @Test
    void eachRecalculationIsRecordedAndAnnounced() {
        Voyage planned = stored(1, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);

        service.recalculateUnfinished(null);

        assertEquals(com.fleetops.domain.enums.VoyageEventType.RECALCULATED,
                planned.getHistory().get(planned.getHistory().size() - 1).getEventType());
        assertEquals(1, published.size());
    }

    @Test
    void onlyDispatchersRecalculateAll() {
        stored(1, VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
        when(auth.currentUser()).thenReturn(ADMIN);

        assertThrows(AccessDeniedException.class, () -> service.recalculateUnfinished(null));

        when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> service.recalculateUnfinished(null));
        verify(voyages, never()).save(any());
    }
}
