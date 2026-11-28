package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VesselStatus;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class VesselTest {

    private static Vessel vessel(double fuel) {
        return new Vessel("V-Aurora", "Aurora", "Container", 500.0, fuel, 0.25, 14.0, new GeoPoint(25.0, 55.0));
    }

    @Test
    void newVesselIsIdleAtItsPosition() {
        Vessel v = vessel(100);

        assertEquals(VesselStatus.IDLE, v.getStatus());
        assertEquals(new GeoPoint(25.0, 55.0), v.getPosition());
        assertEquals("Aurora", v.getName());
        assertEquals(500.0, v.getFuelCapacityT());
        assertEquals(0.25, v.getFuelBurnPerNm());
        assertEquals(14.0, v.getSpeedKnots());
    }

    @Test
    void consumeFuelReducesFuelOnBoard() {
        Vessel v = vessel(100);

        v.consumeFuel(12.5);

        assertEquals(87.5, v.getFuelCurrentT(), 1e-9);
    }

    @Test
    void consumeFuelNeverGoesBelowZero() {
        Vessel v = vessel(5);

        v.consumeFuel(50);

        assertEquals(0.0, v.getFuelCurrentT());
    }

    @Test
    void consumeZeroChangesNothing() {
        Vessel v = vessel(5);

        v.consumeFuel(0);

        assertEquals(5.0, v.getFuelCurrentT());
    }

    @Test
    void consumeFuelRejectsNegativeAndNaN() {
        Vessel v = vessel(5);

        assertThrows(IllegalArgumentException.class, () -> v.consumeFuel(-0.1));
        assertThrows(IllegalArgumentException.class, () -> v.consumeFuel(Double.NaN));
        assertEquals(5.0, v.getFuelCurrentT());
    }

    @Test
    void isLowFuelIsTrueOnlyBelowTheThreshold() {
        Vessel v = vessel(20);

        assertTrue(v.isLowFuel(20.01));
        assertFalse(v.isLowFuel(20.0));
        assertFalse(v.isLowFuel(10));
    }

    @Test
    void emptyTankIsLowFuel() {
        assertTrue(vessel(0).isLowFuel(0.001));
    }

    @Test
    void moveToChangesThePositionButNotTheHeading() {
        Vessel v = vessel(100);
        v.setHeading(90);
        GeoPoint target = new GeoPoint(26.0, 56.0);

        v.moveTo(target);

        assertSame(target, v.getPosition());
        assertEquals(90.0, v.getHeading());
    }

    @Test
    void aNewVesselHasNoPositionTimeUntilItMoves() {
        assertEquals(null, vessel(100).getPositionUpdatedAt());
    }

    @Test
    void moveToRecordsWhenThePositionChanged() {
        Vessel v = vessel(100);
        java.time.LocalDateTime at = java.time.LocalDateTime.of(2026, 12, 1, 9, 30);

        v.moveTo(new GeoPoint(26.0, 56.0), at);

        assertEquals(at, v.getPositionUpdatedAt());
        java.time.LocalDateTime before = java.time.LocalDateTime.now();
        v.moveTo(new GeoPoint(26.1, 56.1));
        assertTrue(!v.getPositionUpdatedAt().isBefore(before), "the overload without time uses now");
        assertThrows(NullPointerException.class, () -> v.moveTo(new GeoPoint(26, 56), null));
    }

    @Test
    void moveToRejectsNull() {
        assertThrows(NullPointerException.class, () -> vessel(1).moveTo(null));
    }

    @Test
    void equalsUsesTheSavedId() {
        Vessel a = vessel(1);
        Vessel b = vessel(1);
        assertNotEquals(a, b);

        a.setVesselId(9);
        b.setVesselId(9);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }
}
