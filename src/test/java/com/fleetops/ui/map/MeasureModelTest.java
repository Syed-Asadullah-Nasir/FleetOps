package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.strategy.route.RouteResult;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class MeasureModelTest {

    private static final GeoPoint DOHA = new GeoPoint(25.46, 51.95);
    private static final GeoPoint JEBEL_ALI = new GeoPoint(25.5, 54.75);
    private static final GeoPoint MUSCAT = new GeoPoint(23.92, 58.58);
    /** One minute of latitude is one nautical mile. */
    private static final GeoPoint ONE_NM_NORTH_OF_DOHA = new GeoPoint(25.46 + 1.0 / 60, 51.95);

    private final MeasureModel model = new MeasureModel();

    @Test
    void zeroOrOnePointIsZeroNm() {
        assertEquals(0.0, model.totalNm());
        model.add(DOHA);
        assertEquals(0.0, model.totalNm());
        assertTrue(model.legsNm().isEmpty());
    }

    @Test
    void oneLegIsTheGreatCircleDistance() {
        model.add(DOHA);
        model.add(ONE_NM_NORTH_OF_DOHA);

        assertEquals(1.0, model.totalNm(), 0.01);
        assertEquals("1.0 NM", MeasureModel.format(model.totalNm()));
    }

    @Test
    void severalLegsAddUpToTheTotalLikeARouteLength() {
        model.add(DOHA);
        model.add(JEBEL_ALI);
        model.add(MUSCAT);

        List<Double> legs = model.legsNm();
        assertEquals(2, legs.size());
        assertEquals(DOHA.distanceNmTo(JEBEL_ALI), legs.get(0), 1e-9);
        assertEquals(legs.get(0) + legs.get(1), model.totalNm(), 1e-9);
        assertEquals(RouteResult.of(List.of(DOHA, JEBEL_ALI, MUSCAT), 0).getDistanceNm(), model.totalNm(), 1e-6,
                "the same distance function as the routing code");
    }

    @Test
    void removeLastAndClear() {
        model.add(DOHA);
        model.add(JEBEL_ALI);
        model.add(MUSCAT);

        model.removeLast();
        assertEquals(List.of(DOHA, JEBEL_ALI), model.points());
        assertEquals(DOHA.distanceNmTo(JEBEL_ALI), model.totalNm(), 1e-9);

        model.clear();
        assertTrue(model.points().isEmpty());
        assertEquals(0.0, model.totalNm());
        model.removeLast();
        assertTrue(model.points().isEmpty(), "removing from no points changes nothing");
    }
}
