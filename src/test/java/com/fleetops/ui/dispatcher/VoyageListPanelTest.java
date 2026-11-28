package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.VoyageFilter.Status;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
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
    void theRecheckButtonShowsTheVoyagesThatNeedAttention() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(panel::showHeldAndBlocked);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Status.NEEDS_ATTENTION, panel.filter().getSelectedItem());
            assertEquals(1, panel.table().getRowCount());
            assertEquals("V-2", panel.table().getValueAt(0, 0));
        });
    }

    @Test
    void allVoyagesIncludeFinishedOnes() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);
        SwingUtilities.invokeAndWait(() -> panel.filter().setSelectedItem(Status.ALL));

        Ui.waitFor(() -> panel.table().getRowCount() == 3);
    }

    @Test
    void eachStatusEntryShowsItsCountFromTheLoadedList() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("All (3)", panel.statusLabel(Status.ALL));
            assertEquals("Active (2)", panel.statusLabel(Status.ACTIVE));
            assertEquals("Held (1)", panel.statusLabel(Status.HELD));
            assertEquals("No route (1)", panel.statusLabel(Status.NO_ROUTE));
            assertEquals("Cancelled (1)", panel.statusLabel(Status.CANCELLED));
            assertEquals("Planned (0)", panel.statusLabel(Status.PLANNED));
            assertEquals(11, panel.filter().getItemCount(), "every status entry");
            assertEquals(11, panel.filter().getMaximumRowCount(), "all entries are shown without scrolling");
            panel.filter().setSelectedItem(Status.HELD);
            panel.searchField().setText("x");
        });
        org.mockito.Mockito.verify(voyages, org.mockito.Mockito.times(1)).listVoyages();
    }

    @Test
    void vesselAndTextFiltersCombineAndApplyAsTheDispatcherTypes() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(3, panel.vesselFilter().getItemCount(), "All vessels and the two vessels with voyages");
            panel.filter().setSelectedItem(Status.ALL);
            panel.vesselFilter().setSelectedItem(first);
            assertEquals(2, panel.table().getRowCount(), "the two voyages of the first vessel");
            panel.searchField().setText("mv-2");
            assertEquals(0, panel.table().getRowCount(), "vessel and text combine");
            assertEquals(VoyageListPanel.NO_MATCH, panel.emptyMessage());
            panel.vesselFilter().setSelectedItem(VoyageListPanel.ALL_VESSELS);
            assertEquals(1, panel.table().getRowCount());
            panel.searchField().setText("MUSCAT");
            assertEquals(3, panel.table().getRowCount(), "destination, case-insensitive");
            assertNull(panel.emptyMessage());
        });
    }

    @Test
    void theSelectedVoyageStaysWhileListedAndIsClearedWhenItDropsOut() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.select(2));
        Ui.waitFor(() -> selected.get() != null && selected.get().getVoyageId() == 2);

        SwingUtilities.invokeAndWait(() -> panel.filter().setSelectedItem(Status.HELD));
        SwingUtilities.invokeAndWait(() -> assertEquals(2, panel.selected().getVoyageId(), "still listed"));

        SwingUtilities.invokeAndWait(() -> panel.filter().setSelectedItem(Status.IN_TRANSIT));
        SwingUtilities.invokeAndWait(() -> {
            assertNull(panel.selected());
            assertNull(selected.get(), "the detail panel is told that nothing is selected");
        });
    }

    @Test
    void theFiltersStayAfterAReloadAndClearFiltersResetsThem() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);
        SwingUtilities.invokeAndWait(() -> {
            panel.filter().setSelectedItem(Status.ALL);
            panel.searchField().setText("Vessel 1");
            panel.sortBy(0);
        });

        SwingUtilities.invokeAndWait(panel::reload);
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Status.ALL, panel.currentFilter().status());
            assertEquals("Vessel 1", panel.searchField().getText());
            assertEquals(2, panel.table().getRowCount());
            assertTrue(panel.clearButton().isEnabled());
            panel.clearButton().doClick();
            assertEquals(VoyageFilter.DEFAULT, panel.currentFilter());
            assertEquals("", panel.searchField().getText());
            assertEquals(Status.ACTIVE, panel.filter().getSelectedItem());
            assertEquals("V-3", panel.table().getValueAt(0, 0), "newest first again");
            assertFalse(panel.clearButton().isEnabled());
        });
    }

    @Test
    void aClickOnAColumnHeaderSortsAndASecondClickReverses() throws Exception {
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> panel.table().getRowCount() == 2);
        SwingUtilities.invokeAndWait(() -> panel.filter().setSelectedItem(Status.ALL));

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("V-3", panel.table().getValueAt(0, 0), "newest first by default");
            panel.sortBy(0);
            assertEquals("V-1", panel.table().getValueAt(0, 0));
            assertEquals("ID \u25B2", panel.table().getColumnModel().getColumn(0).getHeaderValue());
            panel.sortBy(0);
            assertEquals("V-3", panel.table().getValueAt(0, 0));
            assertEquals("ID \u25BC", panel.table().getColumnModel().getColumn(0).getHeaderValue());
        });
    }

    @Test
    void aFinishedVoyageToSelectClearsTheFiltersThatHideIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.select(1));

        Ui.waitFor(() -> selected.get() != null && selected.get().getVoyageId() == 1);
        SwingUtilities.invokeAndWait(() -> assertEquals(Status.ALL, panel.currentFilter().status()));
    }

    @Test
    void anEmptyListSaysSo() throws Exception {
        when(voyages.listVoyages()).thenReturn(List.of());
        SwingUtilities.invokeAndWait(panel::reload);

        verify(voyages, timeout(2000)).listVoyages();
        Ui.waitFor(() -> VoyageListPanel.NO_VOYAGES.equals(panel.emptyMessage()));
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
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        when(voyages.listVoyages()).thenAnswer(call -> {
            if (calls.incrementAndGet() == 1) {
                release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return List.of(underWay, held, cancelled);
            }
            return List.of(held);
        });

        // The first load is inside the service before the second one starts, so it is the older one.
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> calls.get() == 1);
        SwingUtilities.invokeAndWait(panel::reload);
        Ui.waitFor(() -> calls.get() == 2 && panel.table().getRowCount() == 1);
        release.countDown();
        Thread.sleep(500);

        SwingUtilities.invokeAndWait(() -> assertEquals(1, panel.table().getRowCount(), "the older, slower load is ignored"));
    }
}
