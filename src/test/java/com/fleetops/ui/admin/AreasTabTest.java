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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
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
    void saveAsInactiveCreatesTheAreaInactiveAndStillAsksAboutVesselsInside() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        when(areas.listAreas()).thenReturn(List.of());
        when(areas.createArea(any(), any(), any(), any(), eq(false), eq(false))).thenThrow(new VesselsInsideAreaException(
                "Draft", List.of("MV-3 Cygnus (On voyage) at 25.50 N, 55.50 E")));
        open(areas);

        SwingUtilities.invokeAndWait(() -> {
            tab.drawRestrictedArea();
            assertFalse(tab.canSaveInactive(), "nothing is drawn yet");
            host.map().setDraftPolygon(SQUARE, true);
            tab.polygonChanged(SQUARE);
            assertTrue(tab.canSaveInactive());
            tab.setAreaName("Draft");
            tab.saveAreaAsInactive();
        });
        Ui.waitFor(() -> tab.isWarningShown());
        verify(areas, never()).createArea(any(), any(), any(), any(), eq(false), eq(true));

        SwingUtilities.invokeAndWait(() -> tab.confirmWarning());
        verify(areas, timeout(5000)).createArea(eq("Draft"), eq(""), eq(RiskLevel.MEDIUM), eq(SQUARE), eq(false), eq(true));
        verify(areas, never()).createArea(any(), any(), any(), any(), eq(true));
    }

    @Test
    void anExistingAreaCannotBeSavedAsInactive() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea reef = area(5, "Reef", RiskLevel.HIGH, SQUARE);
        when(areas.listAreas()).thenReturn(List.of(reef));
        open(areas);
        Ui.waitFor(() -> tab.table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            tab.table().setRowSelectionInterval(0, 0);
            tab.editForTest();
            tab.polygonChanged(SQUARE);
            assertFalse(tab.canSaveInactive());
        });
    }

    @Test
    void theListShowsHowManyVesselsAreInsideEachArea() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea reef = area(5, "Reef", RiskLevel.HIGH, SQUARE);
        RestrictedArea bank = area(6, "Bank", RiskLevel.LOW, box(10, 10, 11, 11));
        when(areas.listAreas()).thenReturn(List.of(reef, bank));
        when(areas.vesselsInsideByArea()).thenReturn(java.util.Map.of(5, 2, 6, 0));

        open(areas);
        Ui.waitFor(() -> tab.table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Vessels inside", tab.table().getColumnName(3));
            assertEquals(2, tab.table().getValueAt(0, 3));
            assertEquals(0, tab.table().getValueAt(1, 3));
        });
    }

    @Test
    void theHintExplainsTheMouseAndTheOverlapRule() {
        assertTrue(AreasTab.SHAPE_HINT.contains("drag a corner"));
        assertTrue(AreasTab.SHAPE_HINT.contains("merge"));
        assertFalse(AreasTab.SHAPE_HINT.contains("overlapping areas are allowed"));
    }

    private static List<GeoPoint> box(double south, double west, double north, double east) {
        return List.of(new GeoPoint(south, west), new GeoPoint(south, east), new GeoPoint(north, east),
                new GeoPoint(north, west));
    }

    private static RestrictedArea area(int id, String name, RiskLevel risk, List<GeoPoint> shape) {
        RestrictedArea a = new RestrictedArea(name, null, risk, null, shape);
        a.setAreaId(id);
        return a;
    }

    @Test
    void savingAnOverlappingAreaOffersTheMergeAndMergesWithTheChosenName() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea reef = area(1, "Reef", RiskLevel.HIGH, box(25, 55, 26, 56));
        List<GeoPoint> drawn = box(25.5, 55.5, 26.5, 56.5);
        when(areas.listAreas()).thenReturn(List.of(reef));
        when(areas.createArea(any(), any(), any(), any(), eq(false)))
                .thenThrow(new com.fleetops.exception.OverlappingZoneException("Bank", List.of("Reef")));
        when(areas.proposeMerge(eq(0), eq("Bank"), any(), eq(RiskLevel.MEDIUM), eq(drawn))).thenReturn(
                new RestrictedAreaService.MergeProposal(List.of(reef), "Reef", RiskLevel.HIGH, null, box(25, 55, 26.5, 56.5)));
        List<RestrictedAreaService.MergeProposal> shown = new java.util.ArrayList<>();
        open(areas);

        SwingUtilities.invokeAndWait(() -> {
            tab.setMergeDialogForTest(proposal -> {
                shown.add(proposal);
                return "Reef and Bank";
            });
            tab.drawRestrictedArea();
            host.map().setDraftPolygon(drawn, true);
            tab.setAreaName("Bank");
            tab.saveArea();
        });

        verify(areas, timeout(5000)).mergeArea(eq(0), eq(0), eq("Bank"), any(), eq(RiskLevel.MEDIUM), eq(drawn),
                eq("Reef and Bank"), eq(false));
        assertEquals(1, shown.size());
        assertEquals(RiskLevel.HIGH, shown.get(0).riskLevel());
    }

    @Test
    void cancellingTheMergeKeepsTheDrawingForAdjusting() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea reef = area(1, "Reef", RiskLevel.HIGH, box(25, 55, 26, 56));
        when(areas.listAreas()).thenReturn(List.of(reef));
        when(areas.createArea(any(), any(), any(), any(), eq(false)))
                .thenThrow(new com.fleetops.exception.OverlappingZoneException("Bank", List.of("Reef")));
        when(areas.proposeMerge(any(Integer.class), any(), any(), any(), any())).thenReturn(
                new RestrictedAreaService.MergeProposal(List.of(reef), "Reef", RiskLevel.HIGH, null, box(25, 55, 26.5, 56.5)));
        java.util.concurrent.atomic.AtomicBoolean asked = new java.util.concurrent.atomic.AtomicBoolean();
        open(areas);

        SwingUtilities.invokeAndWait(() -> {
            tab.setMergeDialogForTest(proposal -> {
                asked.set(true);
                return null;
            });
            tab.drawRestrictedArea();
            host.map().setDraftPolygon(box(25.5, 55.5, 26.5, 56.5), true);
            tab.setAreaName("Bank");
            tab.saveArea();
        });

        Ui.waitFor(asked::get);
        Thread.sleep(300);
        verify(areas, never()).mergeArea(any(Integer.class), any(Integer.class), any(), any(), any(), any(), any(),
                any(Boolean.class));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(MapMode.DRAW_POLYGON, host.map().getMode(), "still drawing");
            assertEquals(4, host.map().getDraftPolygon().size());
        });
    }

    @Test
    void areasThatAlreadyOverlapAreMarkedAndCanBeMergedFromTheList() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea reef = area(1, "Reef", RiskLevel.HIGH, box(25, 55, 26, 56));
        RestrictedArea bank = area(2, "Bank", RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5));
        when(areas.listAreas()).thenReturn(List.of(bank, reef));
        when(areas.overlapsBetweenActiveAreas()).thenReturn(java.util.Map.of(1, List.of("Bank"), 2, List.of("Reef")));
        when(areas.proposeMerge(eq(1), eq("Reef"), any(), eq(RiskLevel.HIGH), any())).thenReturn(
                new RestrictedAreaService.MergeProposal(List.of(bank), "Reef", RiskLevel.HIGH, null, box(25, 55, 26.5, 56.5)));
        open(areas);
        Ui.waitFor(() -> tab.table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Active · Overlaps Reef", tab.table().getValueAt(0, 2));
            assertEquals("Active · Overlaps Bank", tab.table().getValueAt(1, 2));
            tab.table().setRowSelectionInterval(1, 1);
            assertTrue(tab.canMergeOverlapping());
            tab.setMergeDialogForTest(proposal -> proposal.name());
            tab.mergeOverlappingForTest();
        });

        verify(areas, timeout(5000)).mergeArea(eq(1), eq(0), eq("Reef"), any(), eq(RiskLevel.HIGH), any(), eq("Reef"),
                eq(false));
    }
}
