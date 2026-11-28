package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PortProximityTest {

    private static final double TOLERANCE_NM = 0.5;
    /** One nautical mile is one minute of latitude. */
    private static final double ONE_NM_IN_DEGREES = 1.0 / 60.0;

    private static final Port BANDAR_ABBAS = new Port("BND-1", "Bandar Abbas", null, new GeoPoint(26.62, 56.11));
    private static final Port SOHAR = new Port("SOH-1", "Sohar", null, new GeoPoint(24.72, 57.02));

    private static GeoPoint northOf(Port port, double nm) {
        return new GeoPoint(port.getLocation().lat() + nm * ONE_NM_IN_DEGREES, port.getLocation().lng());
    }

    private static Optional<Port> portAt(GeoPoint position) {
        return PortProximity.portAt(position, List.of(BANDAR_ABBAS, SOHAR), Port::getLocation, TOLERANCE_NM);
    }

    @Test
    void exactlyAtThePortIsAtThePort() {
        assertEquals(Optional.of(BANDAR_ABBAS), portAt(BANDAR_ABBAS.getLocation()));
    }

    @Test
    void justInsideTheToleranceIsAtThePort() {
        assertEquals(Optional.of(BANDAR_ABBAS), portAt(northOf(BANDAR_ABBAS, 0.49)));
        assertTrue(PortProximity.isAt(northOf(BANDAR_ABBAS, 0.49), BANDAR_ABBAS.getLocation(), TOLERANCE_NM));
    }

    @Test
    void justOutsideTheToleranceIsAtSea() {
        assertEquals(Optional.empty(), portAt(northOf(BANDAR_ABBAS, 0.51)));
        assertFalse(PortProximity.isAt(northOf(BANDAR_ABBAS, 0.51), BANDAR_ABBAS.getLocation(), TOLERANCE_NM));
    }

    @Test
    void theNearestOfTwoPortsWithinTheToleranceWins() {
        Port close = new Port("X-1", "Close", null, northOf(BANDAR_ABBAS, 0.3));
        GeoPoint between = northOf(BANDAR_ABBAS, 0.2);

        assertEquals(Optional.of(close),
                PortProximity.portAt(between, List.of(BANDAR_ABBAS, close), Port::getLocation, TOLERANCE_NM));
    }

    @Test
    void unknownPositionsAndPortsWithoutALocationAreNeverAtAPort() {
        Port nowhere = new Port("N-1", "Nowhere", null, null);

        assertEquals(Optional.empty(), portAt(null));
        assertEquals(Optional.empty(), PortProximity.portAt(BANDAR_ABBAS.getLocation(), List.of(nowhere), Port::getLocation,
                TOLERANCE_NM));
        assertFalse(PortProximity.isAt(null, BANDAR_ABBAS.getLocation(), TOLERANCE_NM));
        assertFalse(PortProximity.isAt(BANDAR_ABBAS.getLocation(), null, TOLERANCE_NM));
    }
}
