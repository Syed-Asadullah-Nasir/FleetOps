package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.DOHA;
import static com.fleetops.ui.operator.OperatorFixtures.MUSCAT;
import static com.fleetops.ui.operator.OperatorFixtures.mark;
import static com.fleetops.ui.operator.OperatorFixtures.portMark;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static com.fleetops.ui.operator.OperatorFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The status panel texts, with the Dispatcher's wording and docked rules (FR-51, FR-55). */
@Tag("unit")
class OperatorStatusTest {

    private final Vessel vessel = vessel(9);

    @Test
    void aVesselAtSeaOnAnActiveVoyageShowsPositionSpeedFuelDestinationStatusAndEta() {
        Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
        VesselMark mark = mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false);

        OperatorStatus status = OperatorStatus.of(vessel, voyage, mark);

        assertEquals("MV-9 Iris 9", status.title());
        assertEquals("Crude oil", status.cargo());
        assertEquals("28.20°N, 50.30°E", status.position());
        assertEquals("13 kn", status.speed());
        assertEquals("175°", status.heading());
        assertEquals("Muscat", status.destination());
        assertEquals("In transit", status.voyageStatus());
        assertFalse(status.voyageProblem());
        assertEquals("02 Dec 2026, 04:00", status.eta());
        assertEquals("7,200 t", status.fuel());
        assertEquals(0.8, status.fuelFraction(), 1e-9);
        assertFalse(status.fuelLow());
        assertEquals("At sea", status.location());
        assertFalse(status.locationWarns());
        assertNull(status.docked());
        assertEquals("Normal", status.state());
    }

    @Test
    void aVesselWithoutAVoyageSaysSo() {
        OperatorStatus status = OperatorStatus.of(vessel, null,
                mark(vessel, VesselState.NORMAL, null, null, null, false));

        assertEquals(OperatorStatus.NO_VOYAGE, status.destination());
        assertEquals(OperatorStatus.NO_VOYAGE, status.voyageStatus());
        assertEquals("-", status.eta());
        assertFalse(status.voyageProblem());
    }

    @Test
    void aFinishedVoyageCountsAsNoVoyage() {
        Voyage done = voyage(vessel, VoyageStatus.COMPLETED, RouteStatus.ROUTED);

        OperatorStatus status = OperatorStatus.of(vessel, done, null);

        assertEquals(OperatorStatus.NO_VOYAGE, status.voyageStatus());
        assertEquals(OperatorStatus.NO_VOYAGE, status.destination());
    }

    @Test
    void aVesselAlreadyAtItsDestinationPortShowsAtDestinationAndNoDockedSentence() {
        Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
        VesselMark mark = mark(vessel, VesselState.NORMAL, portMark(MUSCAT), MUSCAT, VoyageStatus.IN_TRANSIT, false);

        OperatorStatus status = OperatorStatus.of(vessel, voyage, mark);

        assertEquals("At destination - Muscat", status.voyageStatus());
        assertEquals("At port Muscat", status.location());
        assertNull(status.docked(), "the destination port has its own wording");
    }

    @Test
    void aVesselWaitingAtAnotherPortShowsTheDockedMessagesLikeTheDispatcherSeesThem() {
        Voyage voyage = voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        VesselMark mark = mark(vessel, VesselState.SHELTERING, portMark(DOHA), MUSCAT, VoyageStatus.HELD, false);

        OperatorStatus status = OperatorStatus.of(vessel, voyage, mark);

        assertEquals("At port · waiting for a route", status.voyageStatus());
        assertFalse(status.voyageProblem(), "safe at a port, so not shown as a problem");
        assertEquals("At port Doha - waiting for a route to Muscat", status.location());
        assertTrue(status.docked().contains("docked at Doha for shelter"), status.docked());
        assertEquals("At port, waiting for a route", status.state());
    }

    @Test
    void aVesselAtSeaWithoutARouteShowsTheProblemInRed() {
        Voyage voyage = voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        VesselMark mark = mark(vessel, VesselState.ROUTE_BLOCKED, null, MUSCAT, VoyageStatus.HELD, false);

        OperatorStatus status = OperatorStatus.of(vessel, voyage, mark);

        assertEquals("Held · no route", status.voyageStatus());
        assertTrue(status.voyageProblem());
        assertEquals("not available", status.eta());
        assertEquals("Route blocked", status.state());
    }

    @Test
    void lowFuelAndAnUnknownTankAreShownAsTheMapShowsThem() {
        vessel.setFuelCapacityT(null);

        OperatorStatus status = OperatorStatus.of(vessel, null, mark(vessel, VesselState.LOW_FUEL, null, null, null, true));

        assertTrue(status.fuelLow());
        assertEquals(-1, status.fuelFraction(), 1e-9);
    }

    @Test
    void whileTheMapHasNotLoadedTheLocationAndStateAreEmptyButThePanelStillWorks() {
        OperatorStatus status = OperatorStatus.of(vessel, voyage(vessel, VoyageStatus.PLANNED, RouteStatus.ROUTED), null);

        assertEquals("-", status.location());
        assertEquals("-", status.state());
        assertNull(status.docked());
        assertEquals("Planned", status.voyageStatus());
    }

    @Test
    void fuelAboveTheTankIsCappedAtFull() {
        vessel.setFuelCurrentT(20000);

        assertEquals(1.0, OperatorStatus.of(vessel, null, null).fuelFraction(), 1e-9);
    }
}
