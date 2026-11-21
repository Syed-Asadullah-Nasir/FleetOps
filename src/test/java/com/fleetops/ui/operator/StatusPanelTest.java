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
import org.junit.jupiter.api.Test;

/** The status card shows what {@link OperatorStatus} says, with the docked box only when there is a reason. */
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
    void aVesselUnderWayShowsItsTextsAndNoDockedBox() throws Exception {
        StatusPanel panel = panelShowing(OperatorStatus.of(vessel,
                voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED),
                mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false)));

        assertEquals("MV-9 Iris 9", panel.vesselName());
        assertEquals("Muscat", panel.destination());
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
