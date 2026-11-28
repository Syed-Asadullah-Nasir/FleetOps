package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A moved port (approved extension "Edit ports"): the voyages that use it follow, as after a zone change. */
@Tag("unit")
class VoyageServicePortMovedTest extends VoyageServiceFixture {

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    private GeoPoint last(Voyage voyage) {
        return voyage.getRoute().get(voyage.getRoute().size() - 1).getPoint();
    }

    @Test
    void aVoyageToAMovedPortGetsARouteToTheNewPosition() {
        Voyage voyage = planWestToEast();
        GeoPoint moved = RoutingServiceTest.p(2.5, 9);
        east.setLocation(moved);
        published.clear();

        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, east));

        assertEquals(moved, last(voyage));
        assertEquals(VoyageEventType.RECALCULATED, lastEvent(voyage).getEventType());
        assertTrue(lastEvent(voyage).getNote().startsWith("Recalculated after the port East Harbour was moved."));
        assertEquals(1, published.size());
    }

    @Test
    void heldAndOverriddenVoyagesAndOtherPortsAreLeftAsTheyAre() {
        Voyage voyage = planWestToEast();
        GeoPoint before = last(voyage);
        List<Integer> events = List.of(voyage.getHistory().size());

        voyage.setStatus(VoyageStatus.HELD);
        east.setLocation(RoutingServiceTest.p(2.5, 9));
        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, east));
        assertEquals(before, last(voyage), "held: left for the Dispatcher");

        voyage.setStatus(VoyageStatus.PLANNED);
        voyage.setRouteStatus(RouteStatus.OVERRIDDEN);
        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, east));
        assertEquals(before, last(voyage), "overridden: keeps the accepted route");

        voyage.setRouteStatus(RouteStatus.ROUTED);
        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, northEast));
        assertEquals(before, last(voyage), "another port moved");
        assertEquals(events.get(0), voyage.getHistory().size());
    }

    @Test
    void withoutALoginNothingIsRecalculated() {
        Voyage voyage = planWestToEast();
        GeoPoint before = last(voyage);
        org.mockito.Mockito.when(auth.currentUser()).thenReturn(null);
        east.setLocation(RoutingServiceTest.p(2.5, 9));

        service.onEvent(new FleetEvent(FleetEventType.PORT_CHANGED, east));

        assertEquals(before, last(voyage));
    }
}
