package com.fleetops.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.ChangeSource;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ChangeStampTest {

    @Test
    void aMissingGroupCountsAsEmpty() {
        ChangeStamp stamp = new ChangeStamp(Map.of(ChangeSource.ALERTS, new ChangeStamp.Mark(2, 5, "7")));

        assertEquals(new ChangeStamp.Mark(2, 5, "7"), stamp.mark(ChangeSource.ALERTS));
        assertEquals(ChangeStamp.Mark.EMPTY, stamp.mark(ChangeSource.PORTS));
    }

    @Test
    void stampsAreEqualWhenAllMarksAreEqual() {
        ChangeStamp a = new ChangeStamp(Map.of(ChangeSource.VESSELS, new ChangeStamp.Mark(1, 1, "3")));
        ChangeStamp b = new ChangeStamp(Map.of(ChangeSource.VESSELS, new ChangeStamp.Mark(1, 1, "3")));
        ChangeStamp c = new ChangeStamp(Map.of(ChangeSource.VESSELS, new ChangeStamp.Mark(1, 1, "4")));

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }

    @Test
    void theStampKeepsWhatItWasGivenEvenIfTheMapChangesLater() {
        Map<ChangeSource, ChangeStamp.Mark> marks = new EnumMap<>(ChangeSource.class);
        marks.put(ChangeSource.CHAT, new ChangeStamp.Mark(1, 1, "0"));
        ChangeStamp stamp = new ChangeStamp(marks);

        marks.put(ChangeSource.CHAT, new ChangeStamp.Mark(9, 9, "0"));

        assertEquals(1, stamp.mark(ChangeSource.CHAT).count());
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> new ChangeStamp(null));
        assertThrows(NullPointerException.class, () -> new ChangeStamp.Mark(0, 0, null));
    }
}
