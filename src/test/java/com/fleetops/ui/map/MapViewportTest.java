package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.ui.map.MapViewport.Bounds;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Projection, pan, zoom and fit of the map (FR-55); no Swing involved. */
@Tag("unit")
class MapViewportTest {

    private static final double EPS = 1e-6;
    /** Roughly the TA's region: lat 22.5 to 29.8, lng 48.3 to 60. */
    private static final Bounds GULF = new Bounds(22.5, 48.3, 29.8, 60.0);

    private MapViewport viewport;

    @BeforeEach
    void setUp() {
        viewport = new MapViewport();
        viewport.setSize(800, 600);
        viewport.fitTo(GULF, 20);
    }

    @Test
    void screenAndGeoRoundTrip() {
        GeoPoint hormuz = new GeoPoint(26.5, 56.4);
        GeoPoint back = viewport.toGeo(viewport.screenX(hormuz.lng()), viewport.screenY(hormuz.lat()));
        assertEquals(hormuz.lat(), back.lat(), EPS);
        assertEquals(hormuz.lng(), back.lng(), EPS);
    }

    @Test
    void centringMovesThePointToTheMiddleAndKeepsTheZoom() {
        double scale = viewport.getScale();
        GeoPoint target = viewport.toGeo(30, 40);

        viewport.centreOn(target);

        assertEquals(viewport.getWidth() / 2.0, viewport.screenX(target.lng()), 1e-6);
        assertEquals(viewport.getHeight() / 2.0, viewport.screenY(target.lat()), 1e-6);
        assertEquals(scale, viewport.getScale(), 1e-9);
    }

    @Test
    void northIsUpAndEastIsRight() {
        assertTrue(viewport.screenY(29) < viewport.screenY(23));
        assertTrue(viewport.screenX(58) > viewport.screenX(50));
    }

    @Test
    void fitShowsTheWholeAreaInsideTheMargin() {
        assertTrue(viewport.screenX(GULF.minLng()) >= 20 - EPS);
        assertTrue(viewport.screenX(GULF.maxLng()) <= 780 + EPS);
        assertTrue(viewport.screenY(GULF.maxLat()) >= 20 - EPS);
        assertTrue(viewport.screenY(GULF.minLat()) <= 580 + EPS);
        GeoPoint center = viewport.getCenter();
        assertEquals(26.15, center.lat(), EPS);
        assertEquals(54.15, center.lng(), EPS);
        assertEquals(400, viewport.screenX(center.lng()), EPS);
        assertEquals(300, viewport.screenY(center.lat()), EPS);
    }

    @Test
    void longitudeIsShrunkByTheCosineOfTheMiddleLatitude() {
        double degreeLat = viewport.screenY(25) - viewport.screenY(26);
        double degreeLng = viewport.screenX(55) - viewport.screenX(54);
        assertEquals(Math.cos(Math.toRadians(26.15)), degreeLng / degreeLat, EPS);
    }

    @Test
    void panMovesTheContentWithTheMouse() {
        double x = viewport.screenX(55);
        double y = viewport.screenY(26);
        long before = viewport.version();

        viewport.pan(30, -40);

        assertEquals(x + 30, viewport.screenX(55), EPS);
        assertEquals(y - 40, viewport.screenY(26), EPS);
        assertNotEquals(before, viewport.version());
    }

    @Test
    void zoomKeepsThePointUnderTheCursorInPlace() {
        GeoPoint under = viewport.toGeo(600, 150);
        double scale = viewport.getScale();

        viewport.zoomAt(2, 600, 150);

        assertEquals(scale * 2, viewport.getScale(), EPS);
        assertEquals(600, viewport.screenX(under.lng()), 1e-6);
        assertEquals(150, viewport.screenY(under.lat()), 1e-6);
    }

    @Test
    void zoomStaysWithinTheLimits() {
        viewport.zoom(1e9);
        assertEquals(MapViewport.MAX_SCALE, viewport.getScale(), EPS);
        long version = viewport.version();
        viewport.zoom(2);
        assertEquals(version, viewport.version(), "no change at the limit");

        viewport.zoom(1e-9);
        assertEquals(MapViewport.MIN_SCALE, viewport.getScale(), EPS);
        assertThrows(IllegalArgumentException.class, () -> viewport.zoom(0));
    }

    @Test
    void geoIsClampedBeyondThePoles() {
        viewport.zoom(1e-9);
        GeoPoint far = viewport.toGeo(-1e7, -1e7);
        assertEquals(90, far.lat(), EPS);
        assertEquals(-180, far.lng(), EPS);
    }

    @Test
    void visibleBoundsCoverTheFittedArea() {
        Bounds visible = viewport.visibleBounds();
        assertTrue(visible.contains(new GeoPoint(GULF.minLat(), GULF.minLng())));
        assertTrue(visible.contains(new GeoPoint(GULF.maxLat(), GULF.maxLng())));
    }

    @Test
    void boundsOfPoints() {
        Bounds b = Bounds.of(List.of(new GeoPoint(24, 57), new GeoPoint(26, 51), new GeoPoint(25, 55)));
        assertEquals(new Bounds(24, 51, 26, 57), b);
        assertEquals(new GeoPoint(25, 54), b.center());
        assertNull(Bounds.of(List.of()));
    }

    @Test
    void fitToNullOrAPointKeepsAUsableScale() {
        double scale = viewport.getScale();
        viewport.fitTo(null, 10);
        assertEquals(scale, viewport.getScale(), EPS);

        viewport.fitTo(Bounds.of(List.of(new GeoPoint(25, 55))), 10);
        assertEquals(new GeoPoint(25, 55), viewport.getCenter());
        assertTrue(viewport.getScale() >= MapViewport.MIN_SCALE);
    }

    @Test
    void scaleBarIsARoundNumberThatFits() {
        double nm = viewport.scaleBarNm(120);
        assertTrue(nm / viewport.nmPerPixel() <= 120 + EPS);
        double mantissa = nm / Math.pow(10, Math.floor(Math.log10(nm)));
        assertTrue(List.of(1.0, 2.0, 5.0).contains(Math.rint(mantissa)), "1, 2 or 5 x 10^n but was " + nm);
        assertTrue(nm / viewport.nmPerPixel() > 120 / 2.5, "not much shorter than allowed");
    }

    @Test
    void gridGetsFinerWhenZoomingIn() {
        double coarse = viewport.gridStepDegrees(80);
        viewport.zoom(8);
        double fine = viewport.gridStepDegrees(80);
        assertTrue(fine < coarse);
        assertTrue(fine * viewport.getScale() * Math.cos(Math.toRadians(26.15)) >= 80);
    }

    @Test
    void sizeBelowOneCountsAsOne() {
        viewport.setSize(0, -5);
        assertEquals(1, viewport.getWidth());
        assertEquals(1, viewport.getHeight());
    }
}
