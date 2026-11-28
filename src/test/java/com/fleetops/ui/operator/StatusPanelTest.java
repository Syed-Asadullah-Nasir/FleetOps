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
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.ui.common.Theme;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The status card shows what {@link OperatorStatus} says, with the docked box only when there is a reason. */
@Tag("ui")
class StatusPanelTest {

    private final Vessel vessel = vessel(9);

    private StatusPanel panelShowing(OperatorStatus status) throws Exception {
        StatusPanel[] panel = new StatusPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new StatusPanel();
            panel[0].show(status);
        });
        return panel[0];
    }

    @Test
    void theExtraLinesShowRouteProgressRouteCheckFuelCheckAlertsAndTheMarkerChip() throws Exception {
        com.fleetops.domain.model.Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
        voyage.setEstFuelT(160.0);
        voyage.setFuelSufficient(true);
        com.fleetops.service.fleet.MapSnapshot.VesselMark mark = new com.fleetops.service.fleet.MapSnapshot.VesselMark(9,
                "MV-9", "Iris 9", vessel.getPosition(), 13, 175, 7200, com.fleetops.domain.enums.VesselStatus.ON_VOYAGE,
                VesselState.HELP_REQUESTED, MUSCAT.getPortId(), "Muscat", VoyageStatus.IN_TRANSIT,
                java.util.List.of(new com.fleetops.service.fleet.MapSnapshot.AlertMark(
                        com.fleetops.domain.enums.AlertType.HELP_REQUEST, com.fleetops.domain.enums.AlertSeverity.CRITICAL,
                        "Help request #6 from Iris 9 (TOWING)")), null, false, null);
        com.fleetops.domain.model.GeoPoint end = new com.fleetops.domain.model.GeoPoint(26.5, 50.55);
        com.fleetops.service.fleet.MapSnapshot.RouteLine route = new com.fleetops.service.fleet.MapSnapshot.RouteLine(12, 9,
                java.util.List.of(new com.fleetops.domain.model.GeoPoint(29.0, 50.0), vessel.getPosition(), end), 0, 150);
        StatusPanel[] panel = new StatusPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new StatusPanel();
            panel[0].show(OperatorStatus.of(vessel, voyage, mark), OperatorDetails.of(vessel, voyage, mark, route),
                    mark.state());
        });

        assertEquals("Doha → Muscat", panel[0].route());
        assertEquals("Muscat", panel[0].destination());
        assertTrue(panel[0].remaining().endsWith("NM"), panel[0].remaining());
        assertTrue(panel[0].progressBar().isVisible());
        assertTrue(panel[0].progressBar().getValue() > 0 && panel[0].progressBar().getValue() < 1000);
        assertEquals("Clear: the route avoids every active restricted area.", panel[0].routeCheck());
        assertEquals("160 t needed: enough fuel on board with the reserve", panel[0].fuelCheck());
        assertEquals(java.util.List.of("CRITICAL · Help request #6 from Iris 9 (TOWING)"), panel[0].alertTexts());
        assertEquals("Help requested", panel[0].markerChip().getText());
        assertEquals(com.fleetops.ui.map.MapStyle.VESSEL_HELP, panel[0].markerChip().getBackground());
    }

    @Test
    void theFuelPanelShowsTheReserveAndTheRangeAndWarnsWithoutFuelAboveTheReserve() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel, null, null));

        SwingUtilities.invokeAndWait(() -> panel.showFuel(new FuelFacts(500, 13400)));
        assertEquals("500 t", panel.reserve());
        assertEquals("13,400 NM", panel.range());

        SwingUtilities.invokeAndWait(() -> panel.showFuel(new FuelFacts(500, 0)));
        assertEquals("0 NM (no fuel above the reserve)", panel.range());

        SwingUtilities.invokeAndWait(() -> panel.showFuel(null));
        assertEquals("not available", panel.reserve());
    }

    @Test
    void aVesselUnderWayShowsItsTextsAndNoDockedBox() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel,
                voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED),
                mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false)));

        assertEquals("MV-9 Iris 9", panel.vesselName());
        assertEquals("In transit", panel.voyageStatus());
        assertEquals("At sea", panel.locationText());
        assertEquals("7,200 t", panel.fuel());
        assertNull(panel.dockedText());
        assertTrue(panel.fuelBar().isVisible());
        assertEquals(800, panel.fuelBar().getValue());
        assertEquals(Theme.TEXT, panel.statusLabel().getForeground());
    }

    @Test
    void aVesselDockedAtAnotherPortShowsTheBlueSentence() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel,
                voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE),
                mark(vessel, VesselState.SHELTERING, portMark(DOHA), MUSCAT, VoyageStatus.HELD, false)));

        assertTrue(panel.dockedText().contains("docked at Doha"), panel.dockedText());
        assertEquals("At port · waiting for a route", panel.voyageStatus());
    }

    @Test
    void aNoRouteVoyageAtSeaShowsTheStatusInRed() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel,
                voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE),
                mark(vessel, VesselState.ROUTE_BLOCKED, null, MUSCAT, VoyageStatus.HELD, false)));

        assertEquals(Theme.ERROR, panel.statusLabel().getForeground());
    }

    @Test
    void anUnknownTankHidesTheFuelBarButStillShowsTheTons() throws Exception {
        vessel.setFuelCapacityT(null);

        StatusPanel panel = panelShowing(OperatorStatus.of(vessel, null, null));

        assertFalse(panel.fuelBar().isVisible());
        assertEquals("7,200 t", panel.fuel());
    }

    @Test
    void showingNothingClearsTheCard() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel, null, null));

        SwingUtilities.invokeAndWait(() -> panel.show(null));

        assertEquals(" ", panel.vesselName());
        assertEquals("", panel.voyageStatus());
        assertNull(panel.dockedText());
    }
}
