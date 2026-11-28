package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class RecheckBannerTest {

    private final VoyageService voyages = mock(VoyageService.class);

    private RecheckBanner create() throws Exception {
        RecheckBanner[] banner = new RecheckBanner[1];
        SwingUtilities.invokeAndWait(() -> banner[0] = new RecheckBanner(voyages, null, () -> { }, () -> { }));
        return banner[0];
    }

    @Test
    void theBannerStaysHiddenWithoutHeldOrBlockedVoyages() throws Exception {
        when(voyages.voyagesToRecheck()).thenReturn(List.of());
        RecheckBanner banner = create();

        SwingUtilities.invokeAndWait(banner::reload);
        verify(voyages, timeout(2000)).voyagesToRecheck();
        Thread.sleep(100);

        SwingUtilities.invokeAndWait(() -> assertFalse(banner.isVisible()));
    }

    @Test
    void theBannerListsTheVoyagesThatCanBeRecalculated() throws Exception {
        Voyage held = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        when(voyages.voyagesToRecheck()).thenReturn(List.of(held));
        RecheckBanner banner = create();

        SwingUtilities.invokeAndWait(banner::reload);

        Ui.waitFor(banner::isVisible);
        assertEquals(DispatcherText.recheck(List.of(held)), banner.text());
        assertEquals("1 voyage held or without a route", banner.summaryText());
    }

    @Test
    void theBannerIsOneLineUntilItsArrowShowsTheList() throws Exception {
        Voyage held = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        when(voyages.voyagesToRecheck()).thenReturn(List.of(held));
        RecheckBanner banner = create();
        SwingUtilities.invokeAndWait(banner::reload);
        Ui.waitFor(banner::isVisible);

        SwingUtilities.invokeAndWait(() -> assertFalse(banner.isExpanded(), "collapsed by default, so the map keeps its height"));
        SwingUtilities.invokeAndWait(() -> banner.setExpanded(true));
        SwingUtilities.invokeAndWait(() -> assertTrue(banner.isExpanded()));
    }
}
