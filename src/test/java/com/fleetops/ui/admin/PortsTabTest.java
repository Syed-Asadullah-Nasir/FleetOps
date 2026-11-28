package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.PortService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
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

    private static Port port(int id, String code, String name) {
        Port port = new Port(code, name, "Qatar", new GeoPoint(25.29, 51.53));
        port.setPortId(id);
        return port;
    }

    @Test
    void selectingAPortEditsItAndAMoveThatVoyagesUseIsSentAgainOnceConfirmed() throws Exception {
        PortService ports = mock(PortService.class);
        Port doha = port(5, "DOH-1", "Doha");
        when(ports.listPorts()).thenReturn(List.of(doha));
        GeoPoint moved = new GeoPoint(25.4, 51.6);
        when(ports.updatePort(5, "Doha Port", "Qatar", moved, false)).thenThrow(
                new com.fleetops.exception.PortInUseException("Doha Port", List.of("V-1 MV-1 Aurora: current position to Doha (Planned)")));
        when(ports.updatePort(5, "Doha Port", "Qatar", moved, true)).thenReturn(doha);
        java.util.List<String> asked = new java.util.ArrayList<>();
        PortsTab[] tab = new PortsTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new PortsTab(ports, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)));
            tab[0].setConfirmMoveForTest(message -> asked.add(message));
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            tab[0].table().setRowSelectionInterval(0, 0);
            assertEquals("Edit DOH-1 Doha", tab[0].formTitle());
            tab[0].fillForTest("Doha Port", "Qatar", moved);
            tab[0].savePort(false);
        });

        org.mockito.Mockito.verify(ports, org.mockito.Mockito.timeout(5000)).updatePort(5, "Doha Port", "Qatar", moved, true);
        assertEquals(1, asked.size());
        org.junit.jupiter.api.Assertions.assertTrue(asked.get(0).contains("V-1 MV-1 Aurora"));
    }

    @Test
    void aMoveThatIsNotConfirmedIsNotSentAgain() throws Exception {
        PortService ports = mock(PortService.class);
        Port doha = port(5, "DOH-1", "Doha");
        when(ports.listPorts()).thenReturn(List.of(doha));
        GeoPoint moved = new GeoPoint(25.4, 51.6);
        when(ports.updatePort(5, "Doha", "Qatar", moved, false)).thenThrow(
                new com.fleetops.exception.PortInUseException("Doha", List.of("V-1 x")));
        java.util.concurrent.atomic.AtomicBoolean asked = new java.util.concurrent.atomic.AtomicBoolean();
        PortsTab[] tab = new PortsTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new PortsTab(ports, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)));
            tab[0].setConfirmMoveForTest(message -> {
                asked.set(true);
                return false;
            });
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> {
            tab[0].table().setRowSelectionInterval(0, 0);
            tab[0].fillForTest("Doha", "Qatar", moved);
            tab[0].savePort(false);
        });

        Ui.waitFor(asked::get);
        Thread.sleep(300);
        org.mockito.Mockito.verify(ports, org.mockito.Mockito.never()).updatePort(5, "Doha", "Qatar", moved, true);
    }
}
