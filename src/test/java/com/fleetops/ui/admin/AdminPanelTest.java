package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.UserService;
import com.fleetops.service.fleet.ImportService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.VoyageService;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class AdminPanelTest {

    @Test
    void theScreenHasTheTabsOfTheSrsAndLoadsATabWhenItIsSelected() throws Exception {
        AdminServices services = new AdminServices(mock(UserService.class), mock(VesselService.class),
                mock(PortService.class), mock(ImportService.class), mock(RestrictedAreaService.class),
                mock(AlertService.class), mock(FuelService.class), mock(SettingsService.class),
                mock(ReportService.class), mock(VoyageService.class), mock(MapService.class), new FleetEventPublisher(),
                mock(com.fleetops.service.admin.AuditService.class));
        when(services.map().snapshot()).thenReturn(MapSnapshot.empty());
        AdminPanel[] panel = new AdminPanel[1];

        SwingUtilities.invokeAndWait(() -> panel[0] = new AdminPanel(services));
        verify(services.users(), timeout(5000)).listUsers();

        List<String> titles = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < panel[0].tabs().getTabCount(); i++) {
                titles.add(panel[0].tabs().getTitleAt(i));
            }
            panel[0].showTab("Restricted Areas");
        });
        assertEquals(List.of("Users", "Fleet", "Ports", "Restricted Areas", "Data Import", "Settings", "Reports", "Audit Log"), titles);
        verify(services.areas(), timeout(5000)).listAreas();

        SwingUtilities.invokeAndWait(() -> panel[0].showTab("Settings"));
        verify(services.alerts(), timeout(5000)).listRules();
        verify(services.settings(), timeout(5000)).listSnapshots();
    }
}
