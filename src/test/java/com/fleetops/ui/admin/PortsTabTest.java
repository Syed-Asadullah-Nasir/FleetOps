package com.fleetops.ui.admin;

import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.MapHost;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.PortService;
import com.fleetops.ui.map.LiveMapPanel;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class PortsTabTest {

    @Test
    void portsAreListedWithNameAndCoordinates() throws Exception {
        PortService ports = mock(PortService.class);
        when(ports.listPorts()).thenReturn(List.of(new Port("MCT-1", "Muscat", "Oman", new GeoPoint(23.6, 58.6))));
        PortsTab[] tab = new PortsTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new PortsTab(ports, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)));
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Muscat", tab[0].table().getValueAt(0, 1));
            assertEquals(com.fleetops.ui.map.MapFormat.position(new GeoPoint(23.6, 58.6)),
                    tab[0].table().getValueAt(0, 3));
        });
    }
}
