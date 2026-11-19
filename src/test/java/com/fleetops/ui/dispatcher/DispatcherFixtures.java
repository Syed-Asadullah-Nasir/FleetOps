package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import java.time.LocalDateTime;

/** Test data for the Dispatcher screen tests. */
final class DispatcherFixtures {

    static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 1, 8, 0);
    static final Port DOHA = port(1, "Doha", 25.29, 51.53);
    static final Port MUSCAT = port(2, "Muscat", 23.61, 58.59);

    private DispatcherFixtures() {
    }

    static Port port(int id, String name, double lat, double lng) {
        Port port = new Port("P-" + id, name, null, new GeoPoint(lat, lng));
        port.setPortId(id);
        return port;
    }

    static Vessel vessel(int id) {
        Vessel vessel = new Vessel("MV-" + id, "Vessel " + id, "LNG", 9000, 7200, 0.5, 16, new GeoPoint(25.7, 53.0));
        vessel.setVesselId(id);
        return vessel;
    }

    static Voyage voyage(int id, Vessel vessel, VoyageStatus status, RouteStatus route) {
        Voyage voyage = new Voyage(vessel, DOHA, MUSCAT, null, DEPARTURE);
        voyage.setVoyageId(id);
        voyage.setStatus(status);
        voyage.setRouteStatus(route);
        if (route != RouteStatus.NO_ROUTE) {
            voyage.setDistanceNm(322.0);
            voyage.setEta(DEPARTURE.plusHours(20));
            voyage.setEstFuelT(161.0);
            voyage.setFuelSufficient(true);
        }
        return voyage;
    }
}
