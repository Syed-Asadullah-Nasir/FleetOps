package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import com.fleetops.strategy.route.RouteResult;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class DiversionOptionTest {

    private static final GeoPoint AT = new GeoPoint(25, 53);
    private static final Port DOHA = new Port("DOH-1", "Doha", null, new GeoPoint(25.46, 51.95));
    private static final RouteResult TO_DOHA = RouteResult.of(List.of(AT, DOHA.getLocation()), 0);
    private static final FuelCheck ENOUGH = new FuelCheck(50, 100, 500);
    private static final FuelCheck SHORT = new FuelCheck(450, 100, 500);

    private static DiversionOption port(DiversionCategory category) {
        return new DiversionOption(category, Kind.PORT, DOHA, TO_DOHA, 0, ENOUGH, false, "Nearest reachable port.");
    }

    private static DiversionOption hold() {
        return new DiversionOption(DiversionCategory.HOLD, Kind.HOLD_HERE, null, RouteResult.of(List.of(AT), 0), 0,
                new FuelCheck(0, 100, 500), false, "Hold position.");
    }

    @Test
    void anOptionShowsItsTotalDistanceAndFuelRange() {
        DiversionOption option = port(DiversionCategory.RECOMMENDED);

        assertEquals(TO_DOHA.getDistanceNm(), option.totalNm(), 1e-9);
        assertTrue(option.withinFuelRange());
        assertFalse(new DiversionOption(DiversionCategory.NEEDS_OVERRIDE, Kind.PORT, DOHA, TO_DOHA, 0, SHORT, true, "Too far.")
                .withinFuelRange());
        assertEquals(0.0, hold().totalNm());
    }

    @Test
    void withChangesOnlyTheCategoryAndReason() {
        DiversionOption changed = port(DiversionCategory.AVAILABLE).with(DiversionCategory.RECOMMENDED, "Now recommended.");

        assertEquals(DiversionCategory.RECOMMENDED, changed.category());
        assertEquals("Now recommended.", changed.reason());
        assertEquals(DOHA, changed.port());
        assertEquals(TO_DOHA, changed.route());
    }

    @Test
    void portAndKindMustMatch() {
        assertThrows(IllegalArgumentException.class,
                () -> new DiversionOption(DiversionCategory.AVAILABLE, Kind.PORT, null, TO_DOHA, 0, ENOUGH, false, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new DiversionOption(DiversionCategory.HOLD, Kind.HOLD_HERE, DOHA, TO_DOHA, 0, ENOUGH, false, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new DiversionOption(DiversionCategory.AVAILABLE, Kind.PORT, DOHA, TO_DOHA, -1, ENOUGH, false, "x"));
        assertThrows(NullPointerException.class,
                () -> new DiversionOption(DiversionCategory.AVAILABLE, Kind.PORT, DOHA, TO_DOHA, 0, null, false, "x"));
    }

    @Test
    void theRecommendedOptionIsFound() {
        DiversionRecommendation recommendation = new DiversionRecommendation(Situation.OUTSIDE_BLOCKED,
                List.of(port(DiversionCategory.RECOMMENDED), hold()), 800, "Recommended: Doha.");

        assertEquals(DOHA, recommendation.recommended().orElseThrow().port());
        assertTrue(new DiversionRecommendation(Situation.ROUTE_EXISTS, List.of(), 800, "Recalculate.").recommended().isEmpty());
    }

    @Test
    void atMostOneOptionIsRecommended() {
        assertThrows(IllegalArgumentException.class, () -> new DiversionRecommendation(Situation.OUTSIDE_BLOCKED,
                List.of(port(DiversionCategory.RECOMMENDED), port(DiversionCategory.RECOMMENDED)), 800, "x"));
    }
}
