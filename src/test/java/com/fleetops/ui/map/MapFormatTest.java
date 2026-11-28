package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The texts on the map: positions in [lat, lng] order (NFR-25), distances, details (FR-55). */
@Tag("unit")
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

    // --- why a vessel is docked ----------------------------------------------------------------------

    private static final com.fleetops.service.fleet.MapSnapshot.PortMark SOHAR =
            new com.fleetops.service.fleet.MapSnapshot.PortMark(4, "SOH-1", "Sohar", new GeoPoint(24.4, 56.7));

    private static com.fleetops.service.fleet.MapSnapshot.VesselMark docked(
            com.fleetops.service.fleet.MapSnapshot.VesselState state, Integer destinationId, String destination,
            VoyageStatus voyage, boolean lowFuel, String zone) {
        return new com.fleetops.service.fleet.MapSnapshot.VesselMark(1, "MV-1", "Aurora", SOHAR.location(), 0, 0, 500,
                com.fleetops.domain.enums.VesselStatus.IDLE, state, destinationId, destination, voyage, java.util.List.of(),
                SOHAR, lowFuel, zone);
    }

    @Test
    void aShelteringVesselIsDockedForShelterWaitingForARoute() {
        assertEquals("Aurora is docked at Sohar for shelter, waiting for a route to Muscat.", MapFormat.docked(docked(
                com.fleetops.service.fleet.MapSnapshot.VesselState.SHELTERING, 7, "Muscat", VoyageStatus.HELD, false, null)));
    }

    @Test
    void aPortInsideAZoneIsNamedFirst() {
        assertEquals("Aurora is docked at Sohar, which lies inside the restricted area Hormuz Red Zone.",
                MapFormat.docked(docked(com.fleetops.service.fleet.MapSnapshot.VesselState.ROUTE_BLOCKED, 7, "Muscat",
                        VoyageStatus.PLANNED, true, "Hormuz Red Zone")));
    }

    @Test
    void aDockedVesselLowOnFuelSaysSo() {
        assertEquals("Aurora is docked at Sohar with low fuel.", MapFormat.docked(docked(
                com.fleetops.service.fleet.MapSnapshot.VesselState.LOW_FUEL, null, null, null, true, null)));
    }

    @Test
    void aDockedVesselWithoutAVoyageSaysSo() {
        assertEquals("Aurora is docked at Sohar; no active voyage.", MapFormat.docked(docked(
                com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL, null, null, null, false, null)));
    }

    @Test
    void aDockedVesselWithAVoyageThatDoesNotWaitIsJustDocked() {
        assertEquals("Aurora is docked at Sohar.", MapFormat.docked(docked(
                com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL, 7, "Muscat", VoyageStatus.PLANNED, false, null)));
    }

    @Test
    void nothingIsSaidAtSeaOrAtTheOwnDestination() {
        assertEquals(null, MapFormat.docked(null));
        assertEquals(null, MapFormat.docked(docked(com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL, 4, "Sohar",
                VoyageStatus.IN_TRANSIT, false, null)), "at its destination the blue \"already at port\" box speaks");
        assertEquals(null, MapFormat.docked(new com.fleetops.service.fleet.MapSnapshot.VesselMark(1, "MV-1", "Aurora",
                new GeoPoint(25, 55), 12, 90, 500, com.fleetops.domain.enums.VesselStatus.ON_VOYAGE,
                com.fleetops.service.fleet.MapSnapshot.VesselState.NORMAL, 7, "Muscat", VoyageStatus.IN_TRANSIT,
                java.util.List.of())));
    }

    private static ZoneShape zone(String name, String description) {
        return new ZoneShape(1, name, description, RiskLevel.HIGH, List.of(new GeoPoint(26, 56), new GeoPoint(26, 57),
                new GeoPoint(27, 57)));
    }

    @Test
    void theZoneTooltipGivesTheFullNameAndRiskThenTheDescription() {
        assertEquals("<html><div><b>Red Zone · High risk</b><br>Strait closed</div></html>",
                MapFormat.zoneTooltip(zone("Red Zone", "Strait closed"), true));
        assertEquals("<html><div><b>Red Zone · High risk</b></div></html>", MapFormat.zoneTooltip(zone("Red Zone", " "), true));
        assertEquals("<html><div><b>Red Zone · inactive</b><br>High risk · Strait closed</div></html>",
                MapFormat.zoneTooltip(zone("Red Zone", "Strait closed"), false));
    }

    @Test
    void theZoneTooltipEscapesItsTextsAndWrapsALongDescription() {
        String tip = MapFormat.zoneTooltip(zone("A <b> & B", "x".repeat(80)), true);

        assertTrue(tip.contains("A &lt;b&gt; &amp; B"));
        assertTrue(tip.startsWith("<html><div style='width:240px'>"));
    }
}
