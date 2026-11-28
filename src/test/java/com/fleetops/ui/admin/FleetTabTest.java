package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class FleetTabTest {

    private static Vessel vessel(int id, String code, VesselStatus status) {
        Vessel v = new Vessel(code, "Name " + id, "Oil", 1000, 500, 1, 12, new GeoPoint(25, 55));
        v.setVesselId(id);
        v.setStatus(status);
        return v;
    }

    @Test
    void showingTheTabTakesTheMapListsTheVesselsAndCountsInvalidPositions() throws Exception {
        VesselService vessels = mock(VesselService.class);
        Vessel ok = vessel(1, "MV-1", VesselStatus.IDLE);
        Vessel bad = vessel(2, "MV-2", VesselStatus.POSITION_INVALID);
        when(vessels.searchVessels(any(), isNull(), any())).thenReturn(List.of(ok, bad));
        when(vessels.searchVessels(isNull(), eq(VesselStatus.POSITION_INVALID), isNull())).thenReturn(List.of(bad));
        FleetTab[] tab = new FleetTab[1];
        MapHost[] host = new MapHost[1];

        SwingUtilities.invokeAndWait(() -> {
            host[0] = new MapHost(new LiveMapPanel(MapSnapshot::empty, null));
            tab[0] = new FleetTab(vessels, host[0]);
            tab[0].shown();
            assertSame(tab[0], host[0].listener());
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Position invalid", tab[0].table().getValueAt(1, 3));
            tab[0].table().setRowSelectionInterval(1, 1);
            tab[0].pointPicked(new GeoPoint(27, 57));
            tab[0].correctSelectedPosition();
            tab[0].pointPicked(new GeoPoint(26, 56));
        });
        verify(vessels, timeout(5000)).updatePosition(2, new GeoPoint(26, 56));
        verify(vessels, org.mockito.Mockito.never()).updatePosition(2, new GeoPoint(27, 57));
    }

    @Test
    void aNewVesselIsAddedWithThePositionPickedOnTheMap() throws Exception {
        VesselService vessels = mock(VesselService.class);
        when(vessels.searchVessels(any(), any(), any())).thenReturn(List.of());
        when(vessels.addVessel(any(Vessel.class))).thenAnswer(call -> call.getArgument(0));

        SwingUtilities.invokeAndWait(() -> {
            FleetTab tab = new FleetTab(vessels, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)));
            tab.shown();
            tab.fillForm("MV-20", "Nova", "Grain", "14", "800", "", "", "90");
            tab.pickFormPosition();
            tab.pointPicked(new GeoPoint(25.5, 55.5));
            tab.saveVessel();
        });
        verify(vessels, timeout(5000)).addVessel(argThat(v -> "MV-20".equals(v.getCode())
                && new GeoPoint(25.5, 55.5).equals(v.getPosition()) && v.getFuelBurnPerNm() == null
                && v.getSpeedKnots() == 14 && v.getStatus() == VesselStatus.IDLE));
    }
}
