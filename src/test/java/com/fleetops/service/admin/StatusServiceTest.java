package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.service.admin.StatusService.Status;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.voyage.SimulationService;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StatusServiceTest {

    private AuthService auth;
    private RestrictedAreaRepository areas;
    private SimulationService simulation;
    private final AtomicBoolean reachable = new AtomicBoolean(true);
    private StatusService service;

    @BeforeEach
    void setUp() {
        auth = mock(AuthService.class);
        areas = mock(RestrictedAreaRepository.class);
        simulation = mock(SimulationService.class);
        service = new StatusService(auth, areas, simulation, reachable::get);
        when(auth.currentUser()).thenReturn(new User("omar", "h", "Omar", Role.VESSEL_OPERATOR));
        when(simulation.getSpeed()).thenReturn(600.0);
    }

    @Test
    void anyLoggedInUserSeesTheClockTheActiveAreasAndTheDatabase() {
        when(simulation.isRunning()).thenReturn(true);
        when(areas.findActive()).thenReturn(List.of(mock(RestrictedArea.class), mock(RestrictedArea.class)));

        assertEquals(new Status(true, 600.0, 2, true), service.current());
    }

    @Test
    void theClockIsPausedUntilItIsStarted() {
        when(areas.findActive()).thenReturn(List.of());

        Status status = service.current();

        assertFalse(status.clockRunning());
        assertEquals(0, status.activeAreas());
    }

    @Test
    void aDatabaseProblemGivesAnUnknownCountAndAnUnreachableDatabaseNotAnError() {
        when(areas.findActive()).thenThrow(new FleetOpsException("The areas could not be loaded."));

        Status status = service.current();

        assertEquals(-1, status.activeAreas());
        assertFalse(status.databaseReachable());
    }

    @Test
    void theDatabaseStateOfThePollerIsPassedOn() {
        when(areas.findActive()).thenReturn(List.of());
        reachable.set(false);

        assertFalse(service.current().databaseReachable());
        reachable.set(true);
        assertTrue(service.current().databaseReachable());
    }

    @Test
    void nobodyLoggedInIsAskedToLogIn() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.current());
    }

    @Test
    void nullConstructorArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> new StatusService(null, areas, simulation, reachable::get));
        assertThrows(NullPointerException.class, () -> new StatusService(auth, null, simulation, reachable::get));
        assertThrows(NullPointerException.class, () -> new StatusService(auth, areas, null, reachable::get));
        assertThrows(NullPointerException.class, () -> new StatusService(auth, areas, simulation, null));
    }
}
