package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionCategory;
import com.fleetops.service.voyage.DiversionOption;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import com.fleetops.service.voyage.FuelCheck;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.strategy.route.RouteResult;
import com.fleetops.ui.common.Ui;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class NoRoutePanelTest {

    private static final GeoPoint AT = new GeoPoint(25.7, 53.0);
    private static final Port DOHA = port(1, "Doha", 25.29, 51.53);
    private static final Port MUSCAT = port(2, "Muscat", 23.61, 58.59);

    private final VoyageService voyages = mock(VoyageService.class);
    private final List<Integer> changed = new ArrayList<>();

    private static Port port(int id, String name, double lat, double lng) {
        Port port = new Port("P-" + id, name, null, new GeoPoint(lat, lng));
        port.setPortId(id);
        return port;
    }

    private static Voyage blockedVoyage() {
        Vessel vessel = new Vessel("MV-3", "Cygnus", "LNG", 9000, 7200, 0.5, 16, AT);
        Voyage voyage = new Voyage(vessel, null, MUSCAT, null, LocalDateTime.of(2026, 12, 1, 8, 0));
        voyage.setVoyageId(12);
        voyage.setStatus(VoyageStatus.PLANNED);
        voyage.setRouteStatus(RouteStatus.NO_ROUTE);
        return voyage;
    }

    private static DiversionOption option(DiversionCategory category, Kind kind, Port port, double fuelT) {
        RouteResult route = RouteResult.of(port == null ? List.of(AT) : List.of(AT, port.getLocation()), 0);
        return new DiversionOption(category, kind, port, route, 0, new FuelCheck(fuelT, 500, 7200),
                category == DiversionCategory.NEEDS_OVERRIDE, "reason of " + category);
    }

    private NoRoutePanel show(Voyage voyage, DiversionRecommendation recommendation) throws Exception {
        when(voyages.recommendDiversion(voyage.getVoyageId())).thenReturn(recommendation);
        NoRoutePanel[] panel = new NoRoutePanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new NoRoutePanel(voyages, changed::add);
            panel[0].show(voyage, "No route to Muscat (Blocked by an active restricted area).");
        });
        Ui.waitFor(() -> panel[0].recommendation() != null);
        return panel[0];
    }

    @Test
    void everyOptionIsShownWithItsCategoryDistanceAndFuel() throws Exception {
        DiversionRecommendation recommendation = new DiversionRecommendation(Situation.OUTSIDE_BLOCKED, List.of(
                option(DiversionCategory.RECOMMENDED, Kind.PORT, DOHA, 57),
                option(DiversionCategory.NEEDS_OVERRIDE, Kind.PORT, MUSCAT, 7000),
                option(DiversionCategory.HOLD, Kind.HOLD_HERE, null, 0)), 7100, "No route to Muscat. Recommended: Doha.");
        NoRoutePanel panel = show(blockedVoyage(), recommendation);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(3, panel.optionTable().getRowCount());
            assertEquals("Recommended", panel.optionTable().getValueAt(0, 0));
            assertEquals("Divert to Doha", panel.optionTable().getValueAt(0, 1));
            assertEquals("Dangerous", panel.optionTable().getValueAt(1, 0));
            assertEquals("Hold", panel.optionTable().getValueAt(2, 0));
            assertEquals("Hold position", panel.optionTable().getValueAt(2, 1));
            assertEquals("57 t", panel.optionTable().getValueAt(0, 4));
            assertEquals("OK", panel.optionTable().getValueAt(0, 5));
            assertEquals("Dangerous", panel.optionTable().getValueAt(1, 0));
            assertEquals(0, panel.optionTable().getSelectedRow(), "the recommended option is preselected");
            assertEquals("", panel.assistanceText());
            assertFalse(panel.exitRouteOffered());
        });
    }

    @Test
    void aPlannedVoyageInsideAZoneShowsTheExitRowAndEveryRowIsVisible() throws Exception {
        List<DiversionOption> options = new ArrayList<>();
        options.add(option(DiversionCategory.RECOMMENDED, Kind.PORT, DOHA, 57));
        for (int i = 3; i < 12; i++) {
            options.add(option(DiversionCategory.AVAILABLE, Kind.PORT, port(i, "Port " + i, 25, 52 + i * 0.1), 80 + i));
        }
        options.add(option(DiversionCategory.HOLD, Kind.EXIT_AND_HOLD, null, 6));
        options.add(option(DiversionCategory.HOLD, Kind.HOLD_HERE, null, 0));
        NoRoutePanel panel = show(blockedVoyage(), new DiversionRecommendation(Situation.INSIDE_BLOCKED, options, 7100,
                "Cygnus is inside a restricted area and cannot reach Muscat after the exit leg."));

        SwingUtilities.invokeAndWait(() -> {
            int rows = panel.optionTable().getRowCount();
            assertEquals(12, rows);
            assertEquals("Exit the zone and hold outside", panel.optionTable().getValueAt(10, 1));
            assertEquals("Hold", panel.optionTable().getValueAt(10, 0));
            assertTrue(panel.visibleTableHeight() >= rows * panel.optionTable().getRowHeight(),
                    "all rows fit without scrolling inside the table");
        });
    }

    @Test
    void aVesselAlreadyAtItsDestinationGetsAnAlreadyAtPortBoxInsteadOfOptions() throws Exception {
        NoRoutePanel panel = show(blockedVoyage(), new DiversionRecommendation(Situation.AT_DESTINATION, List.of(), 7100,
                "Cygnus is already at Muscat."));

        SwingUtilities.invokeAndWait(() -> {
            assertTrue(panel.showsAlreadyAtPort());
            assertEquals("VESSEL ALREADY AT PORT", panel.titleText());
            assertEquals(0, panel.optionTable().getRowCount());
        });
    }

    @Test
    void withoutAnOptionInFuelRangeTheOperatorShouldRequestAssistance() throws Exception {
        DiversionRecommendation recommendation = new DiversionRecommendation(Situation.OUTSIDE_BLOCKED, List.of(
                option(DiversionCategory.RECOMMENDED, Kind.HOLD_HERE, null, 0),
                option(DiversionCategory.NEEDS_OVERRIDE, Kind.PORT, DOHA, 9000)), 30, "No option is within the fuel range.");
        NoRoutePanel panel = show(blockedVoyage(), recommendation);

        SwingUtilities.invokeAndWait(() -> assertEquals(DispatcherText.ASK_FOR_ASSISTANCE, panel.assistanceText()));
    }

    @Test
    void aVesselInsideAZoneWithAnExitRouteIsOfferedTheExitRoute() throws Exception {
        NoRoutePanel panel = show(blockedVoyage(), new DiversionRecommendation(Situation.EXIT_ROUTE_EXISTS, List.of(),
                7100, "Cygnus is inside a restricted area. Request an exit route (FR-68)."));

        SwingUtilities.invokeAndWait(() -> assertTrue(panel.exitRouteOffered()));
    }

    @Test
    void theOptionsAreWorkedOutAgainOnlyWhenTheVoyageChanged() throws Exception {
        Voyage voyage = blockedVoyage();
        NoRoutePanel panel = show(voyage, new DiversionRecommendation(Situation.NOTHING_REACHABLE,
                List.of(option(DiversionCategory.RECOMMENDED, Kind.HOLD_HERE, null, 0)), 0, "Only hold."));

        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));
        verify(voyages, timeout(1000).times(1)).recommendDiversion(12);
        voyage.setVersion(voyage.getVersion() + 1);
        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));
        verify(voyages, timeout(2000).times(2)).recommendDiversion(12);
    }
}
