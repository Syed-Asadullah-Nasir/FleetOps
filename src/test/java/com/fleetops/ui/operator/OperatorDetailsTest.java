package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.MUSCAT;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static com.fleetops.ui.operator.OperatorFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot.AlertMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The extra lines of the status card: voyage, progress, fuel check, route check, alerts (FR-37, FR-51, FR-55). */
@Tag("unit")
class OperatorDetailsTest {

    private final Vessel vessel = vessel(9);

    private VesselMark markWith(List<AlertMark> alerts) {
        return new VesselMark(9, "MV-9", "Iris 9", vessel.getPosition(), 13, 175, 7200, VesselStatus.ON_VOYAGE,
                VesselState.ROUTE_BLOCKED, MUSCAT.getPortId(), MUSCAT.getName(), VoyageStatus.IN_TRANSIT, alerts, null,
                false, null);
    }

    private RouteLine routeThroughTheVessel() {
        GeoPoint start = new GeoPoint(28.2, 49.3);
        GeoPoint end = new GeoPoint(28.2, 51.3);
        return new RouteLine(12, 9, List.of(start, end), 0, start.distanceNmTo(end));
    }

    @Test
    void anActiveVoyageShowsRouteDepartureDistanceRemainingAndProgress() {
        vessel.setStatus(VesselStatus.ON_VOYAGE);
        vessel.setPositionUpdatedAt(LocalDateTime.of(2026, 12, 1, 9, 30));
        Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);

        OperatorDetails details = OperatorDetails.of(vessel, voyage, null, routeThroughTheVessel());

        assertEquals("On voyage", details.vesselStatus());
        assertEquals("01 Dec 2026, 09:30", details.positionUpdated());
        assertEquals("Doha → Muscat", details.route());
        assertEquals("01 Dec 2026, 08:00", details.departure());
        assertEquals("322 NM", details.distance());
        assertEquals(0.5, details.progress(), 0.01, "the vessel is half way along the drawn route");
        assertTrue(details.remaining().endsWith(" NM"), details.remaining());
        assertEquals("Clear: the route avoids every active restricted area.", details.routeCheck());
        assertFalse(details.routeProblem());
    }

    @Test
    void theFuelCheckOfTheVoyageIsShownAndAShortfallIsFlagged() {
        Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
        voyage.setEstFuelT(900.0);
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(120.0);

        OperatorDetails details = OperatorDetails.of(vessel, voyage, null, null);

        assertEquals("900 t needed: not enough fuel, 120 t short", details.fuelCheck());
        assertTrue(details.fuelShort());
        assertEquals("not available", details.remaining(), "no route on the map yet");
        assertEquals(-1, details.progress(), 1e-9);
    }

    @Test
    void aVoyageWithoutARouteSaysWhoDecidesAndIsAProblem() {
        Voyage voyage = voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE);

        OperatorDetails details = OperatorDetails.of(vessel, voyage, null, routeThroughTheVessel());

        assertEquals("No route available. The Dispatcher decides: hold, divert or override.", details.routeCheck());
        assertTrue(details.routeProblem());
        assertEquals(-1, details.progress(), 1e-9, "no progress without a valid route");
    }

    @Test
    void anOverriddenRouteGivesTheDispatchersReason() {
        Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.OVERRIDDEN);
        voyage.setOverrideReason("Escort available");

        assertEquals("Overridden by the Dispatcher: Escort available", OperatorDetails.of(vessel, voyage, null, null).routeCheck());
        voyage.setOverrideReason(null);
        assertEquals("Overridden by the Dispatcher.", OperatorDetails.of(vessel, voyage, null, null).routeCheck());
    }

    @Test
    void theVesselsAlertsAreListedWithTheirSeverity() {
        VesselMark mark = markWith(List.of(
                new AlertMark(AlertType.VESSEL_IN_RESTRICTED_AREA, AlertSeverity.CRITICAL, "Iris 9 is inside Red Zone"),
                new AlertMark(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Fuel is low")));

        OperatorDetails details = OperatorDetails.of(vessel, null, mark, null);

        assertEquals(2, details.alerts().size());
        assertEquals("CRITICAL · Iris 9 is inside Red Zone", details.alerts().get(0).text());
        assertTrue(details.alerts().get(0).critical());
        assertFalse(details.alerts().get(1).critical());
    }

    @Test
    void withoutAVoyageOnlyTheVesselLinesAreFilled() {
        OperatorDetails details = OperatorDetails.of(vessel, null, null, null);

        assertEquals(OperatorStatus.NO_VOYAGE, details.route());
        assertEquals(OperatorDetails.NONE, details.departure());
        assertEquals(OperatorDetails.NONE, details.fuelCheck());
        assertEquals("Not reported yet", details.positionUpdated());
        assertTrue(details.alerts().isEmpty());
    }

    @Test
    void aVoyageFromSeaStartsAtTheCurrentPositionWithoutRepeatingTheCoordinates() {
        Voyage fromSea = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
        fromSea.setOrigin(null);

        assertEquals("Current position → Muscat", OperatorDetails.of(vessel, fromSea, null, null).route());
    }

    @Test
    void aFinishedVoyageCountsAsNone() {
        Voyage done = voyage(vessel, VoyageStatus.COMPLETED, RouteStatus.ROUTED);

        assertEquals(OperatorStatus.NO_VOYAGE, OperatorDetails.of(vessel, done, null, null).route());
    }
}
