package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.voyage.DiversionCategory;
import com.fleetops.service.voyage.DiversionOption;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.FuelCheck;
import com.fleetops.strategy.route.RouteResult;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class DispatcherTextTest {

    private static final Port DOHA = port(1, "Doha", 25.29, 51.53);
    private static final Port MUSCAT = port(2, "Muscat", 23.61, 58.59);

    private static Port port(int id, String name, double lat, double lng) {
        Port port = new Port("P-" + id, name, null, new GeoPoint(lat, lng));
        port.setPortId(id);
        return port;
    }

    private static Vessel vessel() {
        Vessel vessel = new Vessel("MV-3", "Cygnus", "LNG", 9000, 7200, 0.5, 16, new GeoPoint(25.7, 53.0));
        vessel.setVesselId(3);
        return vessel;
    }

    private static Voyage voyage(RouteStatus route) {
        Voyage voyage = new Voyage(vessel(), DOHA, MUSCAT, null, LocalDateTime.of(2026, 12, 1, 8, 0));
        voyage.setVoyageId(12);
        voyage.setRouteStatus(route);
        voyage.setDistanceNm(322.4);
        voyage.setEta(LocalDateTime.of(2026, 12, 2, 4, 9));
        voyage.setEstFuelT(161.2);
        voyage.setFuelSufficient(true);
        return voyage;
    }

    @Test
    void departureTimesAreReadAndShownInOneForm() {
        LocalDateTime time = DispatcherText.parseDeparture(" 2026-12-01 08:00 ");
        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 0), time);
        assertEquals("2026-12-01 08:00", DispatcherText.departure(time));
        assertEquals("", DispatcherText.departure(null));
    }

    @Test
    void aWrongDepartureTimeSaysHowToWriteIt() {
        ValidationException wrong = assertThrows(ValidationException.class, () -> DispatcherText.parseDeparture("1/12/2026"));
        assertTrue(wrong.getMessage().contains("for example 2026-12-01 08:00"));
        assertThrows(ValidationException.class, () -> DispatcherText.parseDeparture(" "));
        assertThrows(ValidationException.class, () -> DispatcherText.parseDeparture(null));
    }

    @Test
    void aVoyageWithARouteShowsDistanceArrivalAndFuelCheck() {
        Voyage voyage = voyage(RouteStatus.ROUTED);

        assertEquals("V-12 · MV-3 Cygnus → Muscat", DispatcherText.title(voyage));
        assertEquals("322 NM", DispatcherText.distance(voyage));
        assertEquals("02 Dec 2026, 04:09", DispatcherText.eta(voyage));
        assertEquals("161 t needed: enough fuel on board with the reserve", DispatcherText.fuelCheck(voyage));
        assertFalse(DispatcherText.fuelShort(voyage));
    }

    @Test
    void aFailedFuelCheckShowsTheShortfall() {
        Voyage voyage = voyage(RouteStatus.ROUTED);
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(120.0);

        assertEquals("161 t needed: not enough fuel, 120 t short", DispatcherText.fuelCheck(voyage));
        assertTrue(DispatcherText.fuelShort(voyage));
    }

    @Test
    void aVoyageWithoutARouteHasNoDistanceArrivalOrFuelCheck() {
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);
        voyage.setStatus(VoyageStatus.HELD);

        assertEquals(DispatcherText.NOT_AVAILABLE, DispatcherText.distance(voyage));
        assertEquals(DispatcherText.NOT_AVAILABLE, DispatcherText.eta(voyage));
        assertEquals(DispatcherText.NOT_AVAILABLE, DispatcherText.fuelCheck(voyage));
        assertEquals("Held · no route", DispatcherText.status(voyage));
        assertFalse(DispatcherText.fuelShort(voyage));
    }

    @Test
    void aVoyageFromTheCurrentPositionNamesThePosition() {
        Voyage voyage = voyage(RouteStatus.OVERRIDDEN);
        voyage.setOrigin(null);
        voyage.setOriginPoint(new GeoPoint(25.7, 53.0));

        assertTrue(DispatcherText.origin(voyage).startsWith("Current position 25."));
        assertEquals("Planned · overridden", DispatcherText.status(voyage));
    }

    @Test
    void finishedVoyagesAreCompletedOrCancelled() {
        Voyage voyage = voyage(RouteStatus.ROUTED);
        assertFalse(DispatcherText.finished(voyage));
        voyage.setStatus(VoyageStatus.CANCELLED);
        assertTrue(DispatcherText.finished(voyage));
        voyage.setStatus(VoyageStatus.COMPLETED);
        assertTrue(DispatcherText.finished(voyage));
    }

    @Test
    void needsOverrideIsShownAsDangerous() {
        assertEquals("Recommended", DispatcherText.category(DiversionCategory.RECOMMENDED));
        assertEquals("Available", DispatcherText.category(DiversionCategory.AVAILABLE));
        assertEquals("Dangerous", DispatcherText.category(DiversionCategory.NEEDS_OVERRIDE));
        assertEquals("Hold", DispatcherText.category(DiversionCategory.HOLD));
    }

    @Test
    void optionsSayWhatTheyDoAndCompareTheFuel() {
        RouteResult route = RouteResult.of(List.of(new GeoPoint(25.7, 53.0), DOHA.getLocation()), 0);
        DiversionOption divert = new DiversionOption(DiversionCategory.RECOMMENDED, DiversionOption.Kind.PORT, DOHA, route,
                0, new FuelCheck(57.3, 500, 7200), false, "Nearest reachable port.");
        DiversionOption exit = new DiversionOption(DiversionCategory.NEEDS_OVERRIDE, DiversionOption.Kind.EXIT_AND_HOLD, null,
                route, 4.2, new FuelCheck(900, 500, 1000), true, "Too far for the fuel.");

        assertEquals("Divert to Doha", DispatcherText.option(divert));
        assertEquals("Exit the zone and hold outside", DispatcherText.option(exit));
        assertEquals("57 t", DispatcherText.fuelNeeded(divert.fuel()));
        assertEquals("OK (7,200 t on board, 500 t reserve)", DispatcherText.fuelVerdict(divert.fuel()));
        assertEquals("400 t short (1,000 t on board, 500 t reserve)", DispatcherText.fuelVerdict(exit.fuel()));
        assertEquals("OK", DispatcherText.fuelShortVerdict(divert.fuel()));
        assertEquals("400 t short", DispatcherText.fuelShortVerdict(exit.fuel()));
        assertEquals("Fuel on board 7,200 t, reserve 500 t.", DispatcherText.fuelOnBoard(divert.fuel()));
        assertEquals("Fuel range: 7,100 NM with the fuel above the reserve.", DispatcherText.fuelRange(7100.2));
        assertEquals("Fuel range: 0 NM with the fuel above the reserve.", DispatcherText.fuelRange(-3));
    }

    @Test
    void theClockShowsItsStateAndSpeed() {
        assertEquals("Paused (600×)", DispatcherText.clock(false, 600));
        assertEquals("Running at 600× (1 s = 10 min)", DispatcherText.clock(true, 600));
        assertEquals("1 s = 1 h", DispatcherText.speedMeaning(3600));
        assertEquals("1 s = 1 s", DispatcherText.speedMeaning(1));
        assertEquals("1 s = 90 s", DispatcherText.speedMeaning(90));
    }

    @Test
    void statesAndAlertsUseTheLegendWords() {
        assertEquals("Route blocked", DispatcherText.state(VesselState.ROUTE_BLOCKED));
        assertEquals("Help requested", DispatcherText.state(VesselState.HELP_REQUESTED));
        assertEquals("Low fuel", DispatcherText.state(VesselState.LOW_FUEL));
        assertEquals("Normal", DispatcherText.state(VesselState.NORMAL));
        Alert alert = new Alert(AlertType.NO_ROUTE, AlertSeverity.CRITICAL, "No route", vessel());
        assertEquals("No route – MV-3 Cygnus", DispatcherText.alertHeadline(alert));
        assertEquals("CRITICAL", DispatcherText.severity(AlertSeverity.CRITICAL));
    }

    @Test
    void theRecheckBannerListsTheVoyages() {
        Voyage held = voyage(RouteStatus.NO_ROUTE);
        held.setStatus(VoyageStatus.HELD);

        assertEquals("1 voyage is held or without a route: V-12 MV-3 (Held · no route). If a restricted area was "
                + "deactivated or deleted, a route may be possible now.", DispatcherText.recheck(List.of(held)));
    }

    @Test
    void aClickPicksTheNearestPort() {
        assertSame(MUSCAT, DispatcherText.nearestPort(List.of(DOHA, MUSCAT), new GeoPoint(23.0, 58.0)));
        assertSame(DOHA, DispatcherText.nearestPort(List.of(DOHA, MUSCAT), new GeoPoint(25.0, 52.0)));
        assertNull(DispatcherText.nearestPort(List.of(), new GeoPoint(25.0, 52.0)));
        assertNull(DispatcherText.nearestPort(List.of(DOHA), null));
    }

    private static DiversionOption option(DiversionCategory category, DiversionOption.Kind kind, Port port, FuelCheck fuel) {
        RouteResult route = RouteResult.of(List.of(new GeoPoint(25.7, 53.0), DOHA.getLocation()), 0);
        return new DiversionOption(category, kind, port, route, 0, fuel, false, "reason");
    }

    @Test
    void theAssistanceAdviceIsGivenOnlyWhenNoMoveIsWithinTheFuelRange() {
        FuelCheck enough = new FuelCheck(57, 500, 7200);
        FuelCheck tooLittle = new FuelCheck(900, 500, 1000);
        DiversionOption hold = option(DiversionCategory.RECOMMENDED, DiversionOption.Kind.HOLD_HERE, null, enough);
        DiversionOption farPort = option(DiversionCategory.NEEDS_OVERRIDE, DiversionOption.Kind.PORT, DOHA, tooLittle);
        DiversionOption nearPort = option(DiversionCategory.AVAILABLE, DiversionOption.Kind.PORT, MUSCAT, enough);

        assertTrue(DispatcherText.noOptionWithinFuelRange(new DiversionRecommendation(
                DiversionRecommendation.Situation.OUTSIDE_BLOCKED, List.of(hold, farPort), 30, "m")));
        assertFalse(DispatcherText.noOptionWithinFuelRange(new DiversionRecommendation(
                DiversionRecommendation.Situation.OUTSIDE_BLOCKED, List.of(farPort, nearPort, hold), 3000, "m")));
        assertFalse(DispatcherText.noOptionWithinFuelRange(new DiversionRecommendation(
                DiversionRecommendation.Situation.NOTHING_REACHABLE, List.of(hold), 0, "m")));
    }

    @Test
    void aRecalculationSaysWhetherARouteWasFound() {
        Voyage found = voyage(RouteStatus.ROUTED);
        assertEquals("V-12 MV-3: route found (322 NM), planned.", DispatcherText.recalculated(found));

        Voyage held = voyage(RouteStatus.NO_ROUTE);
        held.setStatus(VoyageStatus.HELD);
        held.setRouteMessage("Blocked by an active restricted area: Red Zone.");
        assertEquals("V-12 MV-3: still no route, stays held. Blocked by an active restricted area: Red Zone.",
                DispatcherText.recalculated(held));
    }

    private static com.fleetops.service.fleet.MapSnapshot.VesselMark markAt(Port port, VesselState state) {
        com.fleetops.service.fleet.MapSnapshot.PortMark mark = new com.fleetops.service.fleet.MapSnapshot.PortMark(
                port.getPortId(), port.getCode(), port.getName(), port.getLocation());
        return new com.fleetops.service.fleet.MapSnapshot.VesselMark(3, "MV-3", "Cygnus", port.getLocation(), 0, 0, 100,
                com.fleetops.domain.enums.VesselStatus.ON_VOYAGE, state, 2, "Muscat", VoyageStatus.DIVERTED, List.of(),
                mark, false, null);
    }

    @Test
    void aVesselAtItsDestinationShowsAtDestinationInsteadOfARedNoRoute() {
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);
        voyage.setStatus(VoyageStatus.DIVERTED);

        assertEquals("At destination - Muscat", DispatcherText.status(voyage, markAt(MUSCAT, VesselState.NORMAL)));
        assertFalse(DispatcherText.statusIsProblem(voyage, markAt(MUSCAT, VesselState.NORMAL)));
    }

    @Test
    void aVesselWaitingAtAPortShowsWaitingForARoute() {
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);

        assertEquals("At port · waiting for a route", DispatcherText.status(voyage, markAt(DOHA, VesselState.SHELTERING)));
        assertFalse(DispatcherText.statusIsProblem(voyage, markAt(DOHA, VesselState.SHELTERING)));
    }

    @Test
    void elsewhereAVoyageWithoutARouteStaysAProblem() {
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);

        assertEquals("Planned · no route", DispatcherText.status(voyage, null));
        assertTrue(DispatcherText.statusIsProblem(voyage, null));
        assertTrue(DispatcherText.statusIsProblem(voyage, markAt(DOHA, VesselState.ROUTE_BLOCKED)));
    }

    @Test
    void theRecalculateAllSummaryCountsAndListsTheVoyages() {
        com.fleetops.service.voyage.RecalculationSummary summary = new com.fleetops.service.voyage.RecalculationSummary(3,
                List.of("V-5 MV-7 Gharial to Muscat"), List.of("V-8 MV-1 Aurora to Muscat: overridden"), List.of());

        assertEquals("4 voyages recalculated: 3 with a route, 1 still without a route.\n\nStill no route:\n"
                + "- V-5 MV-7 Gharial to Muscat\n\nLeft as they are:\n- V-8 MV-1 Aurora to Muscat: overridden",
                DispatcherText.recalculationSummary(summary));
    }

    @Test
    void theRecalculateAllSummarySaysWhenThereIsNothingToDo() {
        assertEquals("There is no unfinished voyage to recalculate.", DispatcherText.recalculationSummary(
                new com.fleetops.service.voyage.RecalculationSummary(0, List.of(), List.of(), List.of())));
        assertEquals("1 voyage recalculated: 1 with a route, 0 still without a route.\n\nCould not be recalculated:\n- V-2 x",
                DispatcherText.recalculationSummary(new com.fleetops.service.voyage.RecalculationSummary(1, List.of(),
                        List.of(), List.of("V-2 x"))));
    }

    @Test
    void theOriginOfAVesselAtAPortNamesThePort() {
        assertEquals("Current position, at port Doha", DispatcherText.atPortOrigin("Doha"));
    }
}
