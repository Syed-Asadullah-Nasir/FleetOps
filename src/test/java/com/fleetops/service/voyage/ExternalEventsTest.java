package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.ChangeNotice;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.alert.AlertService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An external event (a change that the poller saw in the database, made in another window) must not make the
 * services that listen to the publisher repeat their work: the window that made the change has already
 * recalculated the voyages and checked the conflicts. These are the only two services subscribed in
 * {@code AppContext}; the screens only reload.
 */
@Tag("integration")
class ExternalEventsTest extends VoyageServiceFixture {

    private static FleetEvent external(FleetEventType type) {
        return FleetEvent.external(type, new ChangeNotice(ChangeSource.ZONES));
    }

    @Test
    void anInternalPortChangeRecalculatesButTheSameExternalOneDoesNot() {
        Voyage voyage = planWestToEast();
        int historyBefore = voyage.getHistory().size();
        east.setLocation(RoutingServiceTest.p(2.5, 9));
        published.clear();

        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, east));
        assertEquals(historyBefore + 1, voyage.getHistory().size(), "control: an internal event recalculates");

        int historyAfterInternal = voyage.getHistory().size();
        published.clear();
        service.onEvent(external(FleetEventType.PORT_CHANGED));

        assertEquals(historyAfterInternal, voyage.getHistory().size());
        assertTrue(published.isEmpty(), "no VOYAGE_CHANGED is published again");
    }

    @Test
    void anExternalZoneChangeLeavesTheVoyagesAndTheHistoryAlone() {
        Voyage voyage = planWestToEast();
        int historyBefore = voyage.getHistory().size();
        published.clear();

        FleetEventPublisher events = new FleetEventPublisher();
        events.subscribe(service);
        for (FleetEventType type : FleetEventType.values()) {
            events.publish(external(type));
        }

        assertEquals(historyBefore, voyage.getHistory().size());
        assertTrue(published.isEmpty());
        verifyNoInteractions(audit);
    }

    @Test
    void theConflictChecksIgnoreEveryExternalEventAndTouchNothing() {
        AlertService alerts = mock(AlertService.class);
        RestrictedAreaRepository zones = mock(RestrictedAreaRepository.class);
        VoyageRepository voyageRepository = mock(VoyageRepository.class);
        VesselRepository vesselRepository = mock(VesselRepository.class);
        ConflictDetectionService conflicts = new ConflictDetectionService(alerts, zones, voyageRepository,
                vesselRepository, routing, mock(DiversionAdvisor.class));

        for (FleetEventType type : FleetEventType.values()) {
            conflicts.onEvent(external(type));
            conflicts.onEvent(FleetEvent.external(type, vessel));
        }

        verifyNoInteractions(alerts, zones, voyageRepository, vesselRepository);
    }

    @Test
    void anInternalVesselMoveStillRunsTheConflictChecks() {
        AlertService alerts = mock(AlertService.class);
        RestrictedAreaRepository zones = mock(RestrictedAreaRepository.class);
        ConflictDetectionService conflicts = new ConflictDetectionService(alerts, zones, mock(VoyageRepository.class),
                mock(VesselRepository.class), routing, mock(DiversionAdvisor.class));
        Vessel moved = vessel;

        conflicts.onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, moved));

        verify(zones, org.mockito.Mockito.atLeastOnce()).findActive();
    }
}
