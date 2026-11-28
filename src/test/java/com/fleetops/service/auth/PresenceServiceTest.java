package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.PresenceRepository;
import com.fleetops.testsupport.MutableClock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** When a Dispatcher was last present, for the FR-82 highlight at the next Dispatcher login. */
@Tag("unit")
class PresenceServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 28, 10, 0);

    private final User dina = new User("dina", "h", "Dina", Role.DISPATCHER);
    private final User omar = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);
    private PresenceRepository repository;
    private AuthService auth;
    private MutableClock clock;
    private PresenceService service;

    @BeforeEach
    void setUp() {
        dina.setUserId(7);
        omar.setUserId(8);
        repository = mock(PresenceRepository.class);
        auth = mock(AuthService.class);
        clock = new MutableClock(NOW);
        when(repository.latestDispatcherPresence()).thenReturn(Optional.empty());
        service = new PresenceService(repository, auth, clock);
    }

    @Test
    void theServiceListensToLoginsAndLogouts() {
        verify(auth).addSessionListener(service);
    }

    @Test
    void aDispatcherLoginRemembersThePreviousPresenceAndRecordsTheNewOne() {
        LocalDateTime lastSeen = NOW.minusHours(3);
        when(repository.latestDispatcherPresence()).thenReturn(Optional.of(lastSeen));

        service.loggedIn(dina);

        assertEquals(Optional.of(lastSeen), service.previousPresence());
        verify(repository).recordPresence(7, NOW);
    }

    @Test
    void aVeryRecentPresenceMeansAnotherDispatcherIsLoggedInSoNothingWasMissed() {
        when(repository.latestDispatcherPresence())
                .thenReturn(Optional.of(NOW.minus(PresenceService.STILL_PRESENT)));

        service.loggedIn(dina);

        assertEquals(Optional.of(NOW), service.previousPresence());
    }

    @Test
    void aPresenceJustOlderThanTheLimitCountsAsGone() {
        LocalDateTime lastSeen = NOW.minus(PresenceService.STILL_PRESENT).minusSeconds(1);
        when(repository.latestDispatcherPresence()).thenReturn(Optional.of(lastSeen));

        service.loggedIn(dina);

        assertEquals(Optional.of(lastSeen), service.previousPresence());
    }

    @Test
    void withoutAnyRecordedPresenceThereIsNoPreviousTime() {
        service.loggedIn(dina);

        assertEquals(Optional.empty(), service.previousPresence());
        verify(repository).recordPresence(7, NOW);
    }

    @Test
    void otherRolesAreNotRecordedAndDoNotChangeTheRememberedTime() {
        when(repository.latestDispatcherPresence()).thenReturn(Optional.of(NOW.minusHours(1)));
        service.loggedIn(dina);

        service.loggedIn(omar);
        service.loggingOut(omar);
        when(auth.currentUser()).thenReturn(omar);
        service.touch();

        assertEquals(Optional.of(NOW.minusHours(1)), service.previousPresence());
        verify(repository).recordPresence(anyInt(), any());
    }

    @Test
    void theHeartbeatAndTheLogoutRecordTheLoggedInDispatcher() {
        when(auth.currentUser()).thenReturn(dina);

        clock.advance(Duration.ofSeconds(30));
        service.touch();
        clock.advance(Duration.ofSeconds(30));
        service.loggingOut(dina);

        verify(repository).recordPresence(7, NOW.plusSeconds(30));
        verify(repository).recordPresence(7, NOW.plusSeconds(60));
    }

    @Test
    void theHeartbeatDoesNothingWhileNobodyIsLoggedIn() {
        when(auth.currentUser()).thenReturn(null);

        service.touch();

        verify(repository, never()).recordPresence(anyInt(), any());
    }

    @Test
    void aDatabaseProblemNeverStopsALoginOrALogoutAndEveryOpenRequestIsHighlighted() {
        when(repository.latestDispatcherPresence()).thenThrow(new FleetOpsException("no column"));
        org.mockito.Mockito.doThrow(new FleetOpsException("no column")).when(repository).recordPresence(anyInt(), any());

        assertDoesNotThrow(() -> service.loggedIn(dina));
        assertDoesNotThrow(() -> service.loggingOut(dina));
        when(auth.currentUser()).thenReturn(dina);
        assertDoesNotThrow(() -> service.touch());

        assertEquals(Optional.empty(), service.previousPresence());
    }

    @Test
    void nullConstructorArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> new PresenceService(null, auth, clock));
        assertThrows(NullPointerException.class, () -> new PresenceService(repository, null, clock));
        assertThrows(NullPointerException.class, () -> new PresenceService(repository, auth, null));
    }
}
