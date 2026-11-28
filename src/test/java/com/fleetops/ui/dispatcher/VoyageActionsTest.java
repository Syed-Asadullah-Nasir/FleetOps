package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class VoyageActionsTest {

    private static Voyage voyage(VoyageStatus status, RouteStatus route) {
        Voyage voyage = new Voyage();
        voyage.setStatus(status);
        voyage.setRouteStatus(route);
        return voyage;
    }

    @Test
    void aPlannedVoyageWithARouteCanStartBeEditedHeldAndCancelled() {
        assertEquals(new VoyageActions(true, true, false, true, true, true),
                VoyageActions.of(voyage(VoyageStatus.PLANNED, RouteStatus.ROUTED)));
    }

    @Test
    void aPlannedVoyageWithoutARouteCannotStart() {
        assertEquals(new VoyageActions(false, true, false, true, true, true),
                VoyageActions.of(voyage(VoyageStatus.PLANNED, RouteStatus.NO_ROUTE)));
    }

    @Test
    void aHeldVoyageCanResumeButNotBeHeldAgain() {
        assertEquals(new VoyageActions(false, false, true, true, false, true),
                VoyageActions.of(voyage(VoyageStatus.HELD, RouteStatus.NO_ROUTE)));
    }

    @Test
    void aVoyageUnderWayCanBeHeldRecalculatedAndCancelled() {
        assertEquals(new VoyageActions(false, true, false, true, false, true),
                VoyageActions.of(voyage(VoyageStatus.IN_TRANSIT, RouteStatus.OVERRIDDEN)));
        assertEquals(new VoyageActions(true, true, false, true, false, true),
                VoyageActions.of(voyage(VoyageStatus.DIVERTED, RouteStatus.ROUTED)));
    }

    @Test
    void finishedVoyagesAndNoSelectionHaveNoActions() {
        assertEquals(VoyageActions.NONE, VoyageActions.of(voyage(VoyageStatus.COMPLETED, RouteStatus.ROUTED)));
        assertEquals(VoyageActions.NONE, VoyageActions.of(voyage(VoyageStatus.CANCELLED, RouteStatus.ROUTED)));
        assertEquals(VoyageActions.NONE, VoyageActions.of(null));
    }
}
