package com.fleetops.service.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.ChangeStamp;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ChangeDetectorTest {

    static ChangeStamp stamp(Object... sourceAndCountPairs) {
        Map<ChangeSource, ChangeStamp.Mark> marks = new EnumMap<>(ChangeSource.class);
        for (int i = 0; i < sourceAndCountPairs.length; i += 2) {
            long n = ((Number) sourceAndCountPairs[i + 1]).longValue();
            marks.put((ChangeSource) sourceAndCountPairs[i], new ChangeStamp.Mark(n, n, String.valueOf(n)));
        }
        return new ChangeStamp(marks);
    }

    @Test
    void equalStampsMeanNothingChanged() {
        assertTrue(ChangeDetector.changed(stamp(ChangeSource.ALERTS, 3), stamp(ChangeSource.ALERTS, 3)).isEmpty());
    }

    @Test
    void everyDifferingGroupIsReportedInTheOrderOfTheEnum() {
        ChangeStamp before = stamp(ChangeSource.ALERTS, 1, ChangeSource.VESSELS, 1, ChangeSource.CHAT, 1);
        ChangeStamp after = stamp(ChangeSource.ALERTS, 2, ChangeSource.VESSELS, 1, ChangeSource.CHAT, 2,
                ChangeSource.PORTS, 1);

        assertEquals(List.of(ChangeSource.ALERTS, ChangeSource.CHAT, ChangeSource.PORTS),
                ChangeDetector.changed(before, after));
    }

    @Test
    void aChangeWithTheSameCountAndIdButAnotherChangeSumIsStillAChange() {
        ChangeStamp before = new ChangeStamp(Map.of(ChangeSource.VESSELS, new ChangeStamp.Mark(2, 9, "10")));
        ChangeStamp after = new ChangeStamp(Map.of(ChangeSource.VESSELS, new ChangeStamp.Mark(2, 9, "11")));

        assertEquals(List.of(ChangeSource.VESSELS), ChangeDetector.changed(before, after));
    }

    @Test
    void everyGroupMapsToTheEventTheScreensAlreadyListenTo() {
        assertEquals(FleetEventType.ALERT_RAISED, ChangeDetector.eventTypeOf(ChangeSource.ALERTS));
        assertEquals(FleetEventType.INCIDENT_REPORTED, ChangeDetector.eventTypeOf(ChangeSource.INCIDENTS));
        assertEquals(FleetEventType.INCIDENT_REPORTED, ChangeDetector.eventTypeOf(ChangeSource.REQUESTS));
        assertEquals(FleetEventType.CHAT_MESSAGE, ChangeDetector.eventTypeOf(ChangeSource.CHAT));
        assertEquals(FleetEventType.VESSEL_MOVED, ChangeDetector.eventTypeOf(ChangeSource.VESSELS));
        assertEquals(FleetEventType.VOYAGE_CHANGED, ChangeDetector.eventTypeOf(ChangeSource.VOYAGES));
        assertEquals(FleetEventType.ZONE_CHANGED, ChangeDetector.eventTypeOf(ChangeSource.ZONES));
        assertEquals(FleetEventType.PORT_CHANGED, ChangeDetector.eventTypeOf(ChangeSource.PORTS));
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> ChangeDetector.changed(null, stamp()));
        assertThrows(NullPointerException.class, () -> ChangeDetector.changed(stamp(), null));
        assertThrows(NullPointerException.class, () -> ChangeDetector.eventTypeOf(null));
    }
}
