package com.fleetops.ui.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Distance still to go and share sailed along a route, for the status card (FR-51). */
@Tag("unit")
class VoyageProgressTest {

    private static final GeoPoint A = new GeoPoint(0, 0);
    private static final GeoPoint B = new GeoPoint(0, 2);
    private static final GeoPoint C = new GeoPoint(1, 2);

    @Test
    void halfWayAlongAStraightRouteIsHalfTheDistance() {
        VoyageProgress progress = VoyageProgress.of(List.of(A, B), new GeoPoint(0, 1));

        assertEquals(A.distanceNmTo(B), progress.totalNm(), 1e-6);
        assertEquals(progress.totalNm() / 2, progress.remainingNm(), 0.5);
        assertEquals(0.5, progress.fraction(), 0.01);
    }

    @Test
    void atTheStartNothingIsSailedAndAtTheEndNothingRemains() {
        assertEquals(0, VoyageProgress.of(List.of(A, B, C), A).fraction(), 1e-6);
        VoyageProgress end = VoyageProgress.of(List.of(A, B, C), C);
        assertEquals(0, end.remainingNm(), 1e-6);
        assertEquals(1, end.fraction(), 1e-6);
    }

    @Test
    void onTheSecondLegOnlyThePartOfThatLegAndNothingElseRemains() {
        VoyageProgress progress = VoyageProgress.of(List.of(A, B, C), new GeoPoint(0.5, 2));

        assertEquals(new GeoPoint(0.5, 2).distanceNmTo(C), progress.remainingNm(), 0.01);
    }

    @Test
    void aVesselOffTheLineIsPlacedOnTheNearestPointOfTheRoute() {
        VoyageProgress progress = VoyageProgress.of(List.of(A, B), new GeoPoint(0.2, 1.5));

        assertEquals(new GeoPoint(0, 1.5).distanceNmTo(B), progress.remainingNm(), 0.5);
    }

    @Test
    void beyondTheEndsTheVesselCountsAsAtTheEnds() {
        assertEquals(1, VoyageProgress.of(List.of(A, B), new GeoPoint(0, 3)).fraction(), 1e-6);
        assertEquals(0, VoyageProgress.of(List.of(A, B), new GeoPoint(0, -1)).fraction(), 1e-6);
    }

    @Test
    void withoutARouteOrAPositionThereIsNoProgress() {
        assertNull(VoyageProgress.of(List.of(A), A));
        assertNull(VoyageProgress.of(null, A));
        assertNull(VoyageProgress.of(List.of(A, B), null));
    }

    @Test
    void aRouteOfLengthZeroCountsAsDone() {
        assertEquals(1, new VoyageProgress(0, 0).fraction(), 1e-9);
    }
}
