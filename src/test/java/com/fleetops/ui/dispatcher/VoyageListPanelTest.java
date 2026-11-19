package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoyageListPanelTest {

    private final VoyageService voyages = mock(VoyageService.class);
    private final AtomicReference<Voyage> selected = new AtomicReference<>();
    private final Vessel first = vessel(1);
    private final Vessel second = vessel(2);
    private final Voyage cancelled = voyage(1, first, VoyageStatus.CANCELLED, RouteStatus.ROUTED);
    private final Voyage held = voyage(2, first, VoyageStatus.HELD, RouteStatus.NO_ROUTE);
    private final Voyage underWay = voyage(3, second, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
    private VoyageListPanel panel;

    @BeforeEach
    void setUp() throws Exception {
        when(voyages.listVoyages()).thenReturn(List.of(underWay, held, cancelled));
        when(voyages.voyagesToRecheck()).thenReturn(List.of(held));
        SwingUtilities.invokeAndWait(() -> panel = new VoyageListPanel(voyages, null, selected::set));
    }

    @Test
    void theActiveVoyagesAreListedWithoutFinishedOnes() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);

        Ui.waitFor(() -> panel.table().getRowCount() == 2);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("V-3", panel.table().getValueAt(0, 0));
            assertEquals("Held · no route", panel.table().getValueAt(1, 4));
            assertEquals("not available", panel.table().getValueAt(1, 5));
        });
    }

    @Test
    void theRecheckFilterAsksTheService() throws Exception {
        SwingUtilities.invokeAndWait(panel::showHeldAndBlocked);

        Ui.waitFor(() -> panel.table().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> assertEquals("V-2", panel.table().getValueAt(0, 0)));
    }

    @Test
    void allVoyagesIncludeFinishedOnes() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.filter().setSelectedItem(VoyageListPanel.ALL));

        Ui.waitFor(() -> panel.table().getRowCount() == 3);
    }

    @Test
    void aVoyageIsSelectedOnceTheListHasLoaded() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.select(2));

        Ui.waitFor(() -> selected.get() != null && selected.get().getVoyageId() == 2);
    }

    @Test
    void theActiveVoyageOfAVesselIsSelected() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.showVoyageOfVessel(second.getVesselId()));

        Ui.waitFor(() -> selected.get() != null && selected.get().getVoyageId() == 3);
    }

    @Test
    void whenLoadsOverlapOnlyTheNewestIsShown() throws Exception {
        java.util.concurrent.CountDownLatch slow = new java.util.concurrent.CountDownLatch(1);
        when(voyages.listVoyages()).thenAnswer(call -> {
            slow.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return List.of(underWay, held, cancelled);
        });

        SwingUtilities.invokeAndWait(() -> {
            panel.reload();
            panel.showHeldAndBlocked();
        });
        Ui.waitFor(() -> panel.table().getRowCount() == 1);
        slow.countDown();
        Thread.sleep(300);

        SwingUtilities.invokeAndWait(() -> assertEquals(1, panel.table().getRowCount()));
    }
}
