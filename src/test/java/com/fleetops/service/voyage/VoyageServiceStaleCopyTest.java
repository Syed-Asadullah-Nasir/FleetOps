package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ConcurrentUpdateException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** A voyage action on a screen copy that is out of date is rejected (FR-83). */
@Tag("unit")
class VoyageServiceStaleCopyTest extends VoyageServiceFixture {

    private static final int STALE = 3;

    /** The voyage was changed by someone else after the screen read it: the stored version moved on. */
    private Voyage changedByAnotherDispatcher() {
        Voyage voyage = planWestToEast();
        voyage.setVersion(STALE + 1);
        return voyage;
    }

    private void assertRejectedAndUntouched(Voyage voyage, Executable action) {
        VoyageStatus before = voyage.getStatus();
        int events = voyage.getHistory().size();

        ConcurrentUpdateException e = assertThrows(ConcurrentUpdateException.class, action);

        assertEquals("voyage", e.getEntityName());
        assertEquals(before, voyage.getStatus());
        assertEquals(events, voyage.getHistory().size(), "nothing of the rejected action was written");
    }

    @Test
    void everyActionIsRejectedWhenTheVoyageChangedAfterTheScreenReadIt() {
        Voyage voyage = changedByAnotherDispatcher();
        int id = voyage.getVoyageId();

        assertRejectedAndUntouched(voyage, () -> service.start(id, STALE));
        assertRejectedAndUntouched(voyage, () -> service.hold(id, STALE));
        assertRejectedAndUntouched(voyage, () -> service.cancel(id, STALE));
        assertRejectedAndUntouched(voyage, () -> service.recalculate(id, STALE));
        assertRejectedAndUntouched(voyage, () -> service.requestExitRoute(id, STALE));
        assertRejectedAndUntouched(voyage, () -> service.overrideRoute(id, STALE, "Urgent cargo"));
        assertRejectedAndUntouched(voyage, () -> service.exitAndHold(id, STALE, null));
        assertRejectedAndUntouched(voyage, () -> service.divert(id, STALE, east.getPortId(), null));
        assertRejectedAndUntouched(voyage, () -> service.editVoyage(id, STALE, west.getPortId(), east.getPortId(),
                LocalDateTime.of(2026, 12, 2, 9, 0)));
    }

    @Test
    void anActionOnTheVersionTheUserSawWorks() {
        Voyage voyage = planWestToEast();
        voyage.setVersion(STALE);

        service.hold(voyage.getVoyageId(), STALE);

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
    }

    @Test
    void aVoyageEditedFromAStaleScreenKeepsTheOtherDispatchersChange() {
        Voyage voyage = changedByAnotherDispatcher();
        LocalDateTime departure = voyage.getDepartureTime();

        assertThrows(ConcurrentUpdateException.class, () -> service.editVoyage(voyage.getVoyageId(), STALE,
                west.getPortId(), east.getPortId(), departure.plusDays(1)));

        assertEquals(departure, voyage.getDepartureTime());
    }

    @Test
    void theCallsWithoutAVersionStillWorkForCallersThatHaveNoScreenCopy() {
        Voyage voyage = changedByAnotherDispatcher();

        service.hold(voyage.getVoyageId());

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
    }
}
