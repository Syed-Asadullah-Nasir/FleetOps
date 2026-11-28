package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The column orders of the voyage list. */
@Tag("unit")
class VoyageSortTest {

    private final Voyage v9 = voyage(9, vessel(2), VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
    private final Voyage v12 = voyage(12, vessel(1), VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);
    private final Voyage v3 = voyage(3, vessel(3), VoyageStatus.COMPLETED, RouteStatus.ROUTED);

    private static List<Integer> ids(List<Voyage> voyages) {
        return voyages.stream().map(Voyage::getVoyageId).toList();
    }

    @Test
    void theDefaultOrderIsNewestFirst() {
        assertEquals(List.of(12, 9, 3), ids(VoyageSort.sort(List.of(v3, v12, v9), -1, true)));
    }

    @Test
    void theIdColumnSortsByNumberNotText() {
        assertEquals(List.of(3, 9, 12), ids(VoyageSort.sort(List.of(v12, v3, v9), 0, true)));
        assertEquals(List.of(12, 9, 3), ids(VoyageSort.sort(List.of(v3, v12, v9), 0, false)));
    }

    @Test
    void aDistanceThatIsNotAvailableStaysLastInBothDirections() {
        v9.setDistanceNm(400.0);
        v3.setDistanceNm(100.0);

        assertEquals(List.of(3, 9, 12), ids(VoyageSort.sort(List.of(v12, v9, v3), 5, true)));
        assertEquals(List.of(9, 3, 12), ids(VoyageSort.sort(List.of(v12, v3, v9), 5, false)));
    }

    @Test
    void theArrivalSortsByTime() {
        v9.setEta(v3.getEta().plusDays(1));

        assertEquals(List.of(3, 9, 12), ids(VoyageSort.sort(List.of(v9, v12, v3), 6, true)));
    }

    @Test
    void theVesselAndStatusColumnsSort() {
        assertEquals(List.of(12, 9, 3), ids(VoyageSort.sort(List.of(v3, v9, v12), 1, true)), "MV-1, MV-2, MV-3");
        assertEquals(List.of(12, 9, 3), ids(VoyageSort.sort(List.of(v3, v9, v12), 4, true)),
                "planned, in transit, completed");
        assertEquals(List.of(3, 9, 12), ids(VoyageSort.sort(List.of(v12, v9, v3), 4, false)));
    }

    @Test
    void tiesAreNewestFirstAndAnUnknownColumnIsRefused() {
        Voyage v10 = voyage(10, vessel(4), VoyageStatus.PLANNED, RouteStatus.ROUTED);
        Voyage v11 = voyage(11, vessel(5), VoyageStatus.PLANNED, RouteStatus.ROUTED);

        assertEquals(List.of(11, 10), ids(VoyageSort.sort(List.of(v10, v11), 3, true)), "same destination");
        assertThrows(IllegalArgumentException.class, () -> VoyageSort.byColumn(8));
    }
}
