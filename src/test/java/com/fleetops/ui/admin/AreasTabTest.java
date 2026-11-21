package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.VesselsInsideAreaException;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapMode;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class AreasTabTest {

    private static final List<GeoPoint> SQUARE =
            List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56), new GeoPoint(26, 55));

    private AreasTab tab;
    private MapHost host;

    private void open(RestrictedAreaService areas) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            host = new MapHost(new LiveMapPanel(MapSnapshot::empty, null));
            tab = new AreasTab(areas, host);
            tab.shown();
        });
    }

    @Test
    void creatingAnAreaWithVesselsInsideShowsThemAndSavesOnlyAfterConfirmation() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        when(areas.listAreas()).thenReturn(List.of());
        when(areas.createArea(any(), any(), any(), any(), eq(false))).thenThrow(new VesselsInsideAreaException("Reef",
                List.of("MV-3 Cygnus (On voyage) at 25.50 N, 55.50 E")));
        open(areas);

        SwingUtilities.invokeAndWait(() -> {
            tab.drawRestrictedArea();
            assertEquals(MapMode.DRAW_POLYGON, host.map().getMode());
            host.map().setDraftPolygon(SQUARE, true);
            tab.setAreaName("Reef");
            tab.saveArea();
        });
        Ui.waitFor(() -> tab.isWarningShown());
        assertTrue(tab.warningText().contains("MV-3 Cygnus"));
        verify(areas, never()).createArea(any(), any(), any(), any(), eq(true));

        SwingUtilities.invokeAndWait(() -> tab.confirmWarning());
        verify(areas, timeout(5000)).createArea(eq("Reef"), eq(""), eq(RiskLevel.MEDIUM), eq(SQUARE), eq(true));
        Ui.waitFor(() -> !tab.isWarningShown());
    }

    @Test
    void activatingAsksButDeactivatingDoesNot() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea patrol = new RestrictedArea("Patrol", null, RiskLevel.LOW, null, SQUARE);
        patrol.setAreaId(4);
        patrol.deactivate();
        when(areas.listAreas()).thenReturn(List.of(patrol));
        org.mockito.Mockito.doThrow(new VesselsInsideAreaException("Patrol", List.of("MV-1 Away")))
                .when(areas).setActive(4, true, false);
        open(areas);
        Ui.waitFor(() -> tab.table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Inactive", tab.table().getValueAt(0, 2));
            tab.table().setRowSelectionInterval(0, 0);
        });
        SwingUtilities.invokeAndWait(() -> tab.toggleActiveForTest());
        Ui.waitFor(() -> tab.isWarningShown());
        SwingUtilities.invokeAndWait(() -> tab.confirmWarning());
        verify(areas, timeout(5000)).setActive(4, true, true);

        patrol.activate();
        SwingUtilities.invokeAndWait(() -> tab.reload());
        Ui.waitFor(() -> "Active".equals(tab.table().getValueAt(0, 2)));
        SwingUtilities.invokeAndWait(() -> {
            tab.table().setRowSelectionInterval(0, 0);
            tab.toggleActiveForTest();
        });
        verify(areas, timeout(5000)).setActive(4, false, false);
        assertFalse(tab.isWarningShown());
        verify(areas, never()).setActive(anyInt(), eq(false), eq(true));
    }

    @Test
    void anInvalidShapeShowsTheReasonAndCannotBeSavedUntilItIsFixed() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        when(areas.listAreas()).thenReturn(List.of());
        open(areas);
        List<GeoPoint> bowTie = List.of(new GeoPoint(25, 55), new GeoPoint(26, 56), new GeoPoint(25, 56), new GeoPoint(26, 55));

        SwingUtilities.invokeAndWait(() -> {
            tab.drawRestrictedArea();
            host.map().setDraftPolygon(bowTie, true);
            tab.polygonChanged(bowTie);
            assertFalse(tab.canSave());
            assertFalse(tab.shapeProblemText().isBlank(), "the reason is shown");
            host.map().setDraftPolygon(SQUARE, true);
            tab.polygonChanged(SQUARE);
            assertTrue(tab.canSave());
            assertTrue(tab.shapeProblemText().isBlank());
        });
    }

    @Test
    void theHintExplainsTheMouseAndTheOverlapRule() {
        assertTrue(AreasTab.SHAPE_HINT.contains("drag a corner"));
        assertTrue(AreasTab.SHAPE_HINT.contains("merge"));
        assertFalse(AreasTab.SHAPE_HINT.contains("overlapping areas are allowed"));
    }
}
