package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The texts on the map: positions in [lat, lng] order (NFR-25), distances, details (FR-55). */
class MapFormatTest {

    @Test
    void aVesselIsAtAPortOrAtSea() {
        com.fleetops.service.fleet.MapSnapshot.PortMark port = new com.fleetops.service.fleet.MapSnapshot.PortMark(8, "BND-1",
                "Bandar Abbas", new com.fleetops.domain.model.GeoPoint(26.62, 56.11));
        com.fleetops.service.fleet.MapSnapshot.VesselMark atSea = LiveMapPanelTest.vessel(1, 26.0, 55.0,
                com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL);
        com.fleetops.service.fleet.MapSnapshot.VesselMark atPort = new com.fleetops.service.fleet.MapSnapshot.VesselMark(1, "MV-1",
                "Aurora", port.location(), 0, 0, 100, com.fleetops.domain.enums.VesselStatus.IDLE,
                com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL, null, null, null, java.util.List.of(), port);

        assertEquals("At sea", MapFormat.location(atSea));
        assertEquals("At port Bandar Abbas", MapFormat.location(atPort));
        assertEquals("-", MapFormat.location(null));

        com.fleetops.service.fleet.MapSnapshot.VesselMark sheltering = new com.fleetops.service.fleet.MapSnapshot.VesselMark(1,
                "MV-1", "Aurora", port.location(), 0, 0, 100, com.fleetops.domain.enums.VesselStatus.ON_VOYAGE,
                com.fleetops.service.fleet.MapSnapshot.VesselState.SHELTERING, 2, "Jebel Ali",
                com.fleetops.domain.enums.VoyageStatus.DIVERTED, java.util.List.of(), port, false, null);
        com.fleetops.service.fleet.MapSnapshot.VesselMark inZone = new com.fleetops.service.fleet.MapSnapshot.VesselMark(1,
                "MV-1", "Aurora", port.location(), 0, 0, 100, com.fleetops.domain.enums.VesselStatus.ON_VOYAGE,
                com.fleetops.service.fleet.MapSnapshot.VesselState.ROUTE_BLOCKED, 2, "Jebel Ali",
                com.fleetops.domain.enums.VoyageStatus.DIVERTED, java.util.List.of(), port, false, "Hormuz Red Zone");
        assertEquals("At port Bandar Abbas - waiting for a route to Jebel Ali", MapFormat.location(sheltering));
        assertEquals("At port Bandar Abbas, inside restricted area Hormuz Red Zone", MapFormat.location(inZone));
        assertTrue(MapFormat.locationWarns(inZone));
        assertFalse(MapFormat.locationWarns(sheltering));
        assertFalse(MapFormat.locationWarns(atSea));
    }

    @Test
    void positionIsLatitudeThenLongitude() {
        assertEquals("26.55°N, 56.20°E", MapFormat.position(new GeoPoint(26.55, 56.2)));
        assertEquals("1.50°S, 3.25°W", MapFormat.position(new GeoPoint(-1.5, -3.25)));
    }

    @Test
    void numbersUseADotInEveryLocale() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals("26.55°N", MapFormat.latitude(26.55));
            assertEquals("6,800 t", MapFormat.fuel(6800));
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void gridLabels() {
        assertEquals("26°N", MapFormat.gridLabel(26, true));
        assertEquals("56.5°E", MapFormat.gridLabel(56.5, false));
        assertEquals("56.25°E", MapFormat.gridLabel(56.25, false));
        assertEquals("2°W", MapFormat.gridLabel(-2, false));
    }

    @Test
    void distanceSpeedHeadingFuel() {
        assertEquals("322 NM", MapFormat.distance(321.6));
        assertEquals("2.5 NM", MapFormat.distance(2.5));
        assertEquals("5 NM", MapFormat.distance(5));
        assertEquals("14 kn", MapFormat.speed(14));
        assertEquals("9.5 kn", MapFormat.speed(9.5));
        assertEquals("105°", MapFormat.heading(105.2));
        assertEquals("0°", MapFormat.heading(360));
        assertEquals("350°", MapFormat.heading(-10));
        assertEquals("750 t", MapFormat.fuel(750));
    }

    @Test
    void enumNamesBecomeWords() {
        assertEquals("In transit", MapFormat.words(VoyageStatus.IN_TRANSIT));
        assertEquals("Held", MapFormat.words(VoyageStatus.HELD));
        assertEquals("-", MapFormat.words(null));
    }

    @Test
    void countryNamesAreSpaced() {
        assertEquals("I R A N", MapFormat.spaced("IRAN"));
        assertEquals("U . A . E .", MapFormat.spaced("U.A.E."));
        assertEquals("S A U D I   A R A B I A", MapFormat.spaced("SAUDI ARABIA"));
    }
}
