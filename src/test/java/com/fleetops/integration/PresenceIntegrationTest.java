package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.model.AssistanceRequest;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * FR-82 on the real application and database: help requests created while no Dispatcher was logged in are
 * highlighted at the next Dispatcher login; requests created while a Dispatcher was logged in are not.
 */
@Tag("integration")
class PresenceIntegrationTest {

    private FleetWorld world;

    @BeforeEach
    void setUp() throws Exception {
        world = FleetWorld.create();
    }

    @AfterEach
    void tearDown() {
        world.close();
    }

    /** The windows share one clock that starts at a fixed date; entities stamp the system time, so match it. */
    private void moveClockTo(LocalDateTime target) {
        world.clock().advance(Duration.between(world.clock().localNow(), target));
    }

    private static void requestHelp(AppContext operator) {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(AssistanceType.TOWING);
        operator.incidents().requestAssistance(draft);
    }

    @Test
    void aRequestMadeWhileNobodyWasLoggedInIsHighlightedAndOneMadeWhileSomeoneWasThereIsNot() {
        LocalDateTime base = LocalDateTime.now();
        moveClockTo(base.minusHours(2));
        AppContext dinaBefore = world.open("dina");
        moveClockTo(base.minusHours(1));
        dinaBefore.auth().logout();

        // Nobody is logged in: the Operator asks for help.
        requestHelp(world.open("olga"));

        // The next Dispatcher login highlights it.
        moveClockTo(base);
        AppContext dave = world.open("dave");
        assertEquals(1, dave.incidents().countWaitingHelpRequests(), "created while no Dispatcher was logged in");

        // Dave is there now; a second request is made while he is logged in.
        requestHelp(world.open("omar"));

        // Dina logs in a few seconds later: the first request was highlighted for Dave, the second was made
        // while Dave was logged in, so neither is highlighted for her.
        moveClockTo(base.plusSeconds(10));
        AppContext dina = world.open("dina");
        assertEquals(0, dina.incidents().countWaitingHelpRequests(), "a Dispatcher was logged in meanwhile");
    }

    @Test
    void theFirstDispatcherEverSeesEveryOpenRequest() {
        requestHelp(world.open("olga"));

        assertEquals(1, world.open("dina").incidents().countWaitingHelpRequests());
    }

    @Test
    void theHeartbeatKeepsThePresenceFreshSoALongSessionHidesNothingAndMissesNothing() {
        LocalDateTime base = LocalDateTime.now();
        moveClockTo(base.minusHours(3));
        AppContext dina = world.open("dina");
        for (int i = 0; i < 6; i++) {
            world.clock().advance(Duration.ofMinutes(30));
            dina.simulation().checkReminders();
        }
        // The window is closed without a logout. Two minutes later (past the limit) a request is made.
        moveClockTo(base.plusMinutes(2));
        requestHelp(world.open("olga"));

        moveClockTo(base.plusMinutes(5));
        AppContext dave = world.open("dave");

        assertEquals(1, dave.incidents().countWaitingHelpRequests(),
                "Dina's last heartbeat was minutes ago, so nobody was there when the request was made");
    }
}
