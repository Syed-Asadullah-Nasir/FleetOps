package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RestrictedAreaTest {

    private static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    private static final User ADMIN = new User("admin", "h", "Admin", Role.ADMINISTRATOR);

    /** Square from (10,50) to (12,52). */
    private static RestrictedArea zone() {
        return new RestrictedArea("Zone A", "test zone", RiskLevel.HIGH, ADMIN,
                List.of(p(10, 50), p(10, 52), p(12, 52), p(12, 50)));
    }

    @Test
    void newAreaIsActiveWithItsDetails() {
        RestrictedArea a = zone();

        assertTrue(a.isActive());
        assertEquals("Zone A", a.getName());
        assertEquals("test zone", a.getDescription());
        assertEquals(RiskLevel.HIGH, a.getRiskLevel());
        assertEquals(ADMIN, a.getCreatedBy());
        assertNotNull(a.getCreatedAt());
        assertEquals(a.getCreatedAt(), a.getUpdatedAt());
        assertEquals(4, a.getVertices().size());
    }

    @Test
    void containsPointsInsideOnly() {
        RestrictedArea a = zone();

        assertTrue(a.contains(p(11, 51)));
        assertFalse(a.contains(p(13, 51)));
        assertFalse(a.contains(p(11, 49.9)));
    }

    @Test
    void intersectsLinesThatCrossTheArea() {
        RestrictedArea a = zone();

        assertTrue(a.intersects(p(11, 49), p(11, 53)));
        assertFalse(a.intersects(p(9, 49), p(9, 53)));
    }

    @Test
    void aShortCutAroundACornerDoesNotIntersect() {
        // The line from (13,50.5) to (11.5,53.5) is at latitude 12.25 when it reaches longitude 52,
        // so it passes outside the corner (12,52).
        assertFalse(zone().intersects(p(13, 50.5), p(11.5, 53.5)));
    }

    @Test
    void deactivateAndActivateSwitchTheFlagAndTouchUpdatedAt() {
        RestrictedArea a = zone();
        // a fixed earlier time instead of waiting for the real clock to tick, so the test cannot depend on its speed
        LocalDateTime created = LocalDateTime.of(2026, 1, 1, 0, 0);
        a.setUpdatedAt(created);

        a.deactivate();
        assertFalse(a.isActive());
        LocalDateTime afterDeactivate = a.getUpdatedAt();
        assertTrue(afterDeactivate.isAfter(created));

        a.setUpdatedAt(created);
        a.activate();
        assertTrue(a.isActive());
        assertTrue(a.getUpdatedAt().isAfter(created));
        assertTrue(!a.getUpdatedAt().isBefore(afterDeactivate));
    }

    @Test
    void setVerticesReplacesTheShapeAndCheckIsUsedImmediately() {
        RestrictedArea a = zone();
        assertTrue(a.contains(p(11, 51)));

        a.setVertices(List.of(p(20, 60), p(20, 62), p(22, 62), p(22, 60)));

        assertFalse(a.contains(p(11, 51)));
        assertTrue(a.contains(p(21, 61)));
    }

    @Test
    void setVerticesNeedsAtLeastThreePointsAndKeepsTheOldShapeOtherwise() {
        RestrictedArea a = zone();

        assertThrows(IllegalArgumentException.class, () -> a.setVertices(List.of(p(1, 1), p(2, 2))));

        assertEquals(4, a.getVertices().size());
        assertTrue(a.contains(p(11, 51)));
    }

    @Test
    void constructorRejectsTooFewPoints() {
        assertThrows(IllegalArgumentException.class,
                () -> new RestrictedArea("Bad", "", RiskLevel.LOW, ADMIN, List.of(p(1, 1))));
    }

    @Test
    void verticesAreCopiedAndTheViewIsReadOnly() {
        List<GeoPoint> corners = new ArrayList<>(List.of(p(10, 50), p(10, 52), p(12, 52), p(12, 50)));
        RestrictedArea a = new RestrictedArea("Z", "", RiskLevel.LOW, ADMIN, corners);

        corners.clear();

        assertEquals(4, a.getVertices().size());
        assertThrows(UnsupportedOperationException.class, () -> a.getVertices().add(p(1, 1)));
    }

    @Test
    void anAreaWithoutCornersCannotAnswerGeometryQuestions() {
        RestrictedArea empty = new RestrictedArea();

        assertThrows(IllegalArgumentException.class, () -> empty.contains(p(0, 0)));
    }

    @Test
    void equalsUsesTheSavedId() {
        RestrictedArea a = zone();
        RestrictedArea b = zone();
        assertNotEquals(a, b);

        a.setAreaId(3);
        b.setAreaId(3);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void distanceIsZeroInsideAndOnTheEdgeAndInNauticalMilesOutside() {
        RestrictedArea zone = zone();

        assertEquals(0.0, zone.distanceNmTo(p(11, 51)));
        assertEquals(0.0, zone.distanceNmTo(p(10, 51)));
        assertEquals(60.0, zone.distanceNmTo(p(9, 51)), 0.5, "one degree of latitude south of the edge");
        assertEquals(p(13, 51).distanceNmTo(p(12, 51)), zone.distanceNmTo(p(13, 51)), 0.5);
    }
}
