package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.service.auth.AuthService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PortServiceTest {

    private static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    private static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);
    private static final User OPERATOR = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);
    private static final GeoPoint HERE = new GeoPoint(25.27, 55.30);
    private static final List<GeoPoint> SQUARE =
            List.of(new GeoPoint(24, 51), new GeoPoint(24, 57), new GeoPoint(27, 57), new GeoPoint(27, 51));

    private PortRepository ports;
    private AuthService auth;
    private PortService service;

    @BeforeEach
    void setUp() {
        ports = mock(PortRepository.class);
        auth = mock(AuthService.class);
        service = new PortService(ports, auth);
        when(auth.currentUser()).thenReturn(ADMIN);
        when(ports.save(any(Port.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static void assertField(String field, org.junit.jupiter.api.function.Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    @Test
    void addPortSavesAnActivePortWithTrimmedFields() {
        Port draft = new Port(" DXB-1 ", " Jebel Ali ", " UAE ", HERE);
        draft.setActive(false);
        draft.setPortId(42);

        Port saved = service.addPort(draft);

        assertEquals("DXB-1", saved.getCode());
        assertEquals("Jebel Ali", saved.getName());
        assertEquals("UAE", saved.getCountry());
        assertSame(HERE, saved.getLocation());
        assertTrue(saved.isActive());
        assertEquals(0, saved.getPortId(), "the id of the draft is ignored");
    }

    @Test
    void theCountryIsOptional() {
        assertNull(service.addPort(new Port("DXB-1", "Jebel Ali", "  ", HERE)).getCountry());
        assertNull(service.addPort(new Port("DXB-2", "Other", null, HERE)).getCountry());
    }

    @Test
    void addPortRejectsMissingOrTooLongFields() {
        assertField("code", () -> service.addPort(new Port(null, "Name", null, HERE)));
        assertField("code", () -> service.addPort(new Port("C".repeat(21), "Name", null, HERE)));
        assertField("name", () -> service.addPort(new Port("C-1", " ", null, HERE)));
        assertField("name", () -> service.addPort(new Port("C-1", "N".repeat(81), null, HERE)));
        assertField("country", () -> service.addPort(new Port("C-1", "Name", "X".repeat(61), HERE)));
        assertField("location", () -> service.addPort(new Port("C-1", "Name", null, null)));
        verify(ports, never()).save(any());
    }

    @Test
    void addPortRejectsATakenIdOrName() {
        when(ports.findByCode("DXB-1")).thenReturn(new Port("DXB-1", "Jebel Ali", null, HERE));
        when(ports.findByName("Muscat")).thenReturn(new Port("MCT-1", "Muscat", null, HERE));

        assertField("code", () -> service.addPort(new Port("DXB-1", "New Name", null, HERE)));
        assertField("name", () -> service.addPort(new Port("MCT-2", "Muscat", null, HERE)));
        verify(ports, never()).save(any());
    }

    @Test
    void onlyAnAdministratorMayAddPorts() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertThrows(AccessDeniedException.class, () -> service.addPort(new Port("C-1", "Name", null, HERE)));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.addPort(new Port("C-1", "Name", null, HERE)));
        verify(ports, never()).save(any());
    }

    @Test
    void listPortsIsSortedByNameForAdministratorsAndDispatchers() {
        when(ports.findAll()).thenReturn(List.of(new Port("A", "muscat", null, HERE), new Port("B", "Doha", null, HERE),
                new Port("C", "Bushehr", null, HERE)));

        assertEquals(List.of("Bushehr", "Doha", "muscat"), service.listPorts().stream().map(Port::getName).toList());
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertEquals(3, service.listPorts().size());
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(AccessDeniedException.class, service::listPorts);
    }

    @Test
    void everyLoggedInUserMayReadTheNavigableWater() {
        NavigableArea water = new NavigableArea("Gulf", SQUARE);
        when(ports.getNavigableArea()).thenReturn(water);

        when(auth.currentUser()).thenReturn(OPERATOR);
        assertSame(water, service.getNavigableArea());
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, service::getNavigableArea);
    }

    @Test
    void updateNavigableAreaReplacesTheStoredAreaInsteadOfAddingASecondOne() {
        NavigableArea stored = new NavigableArea("Old", SQUARE);
        stored.setAreaId(5);
        when(ports.getNavigableArea()).thenReturn(stored);
        List<GeoPoint> triangle = List.of(new GeoPoint(24, 51), new GeoPoint(24, 57), new GeoPoint(27, 57));

        service.updateNavigableArea(new NavigableArea(" New ", triangle));

        ArgumentCaptor<NavigableArea> saved = ArgumentCaptor.forClass(NavigableArea.class);
        verify(ports).saveNavigableArea(saved.capture());
        assertEquals(5, saved.getValue().getAreaId());
        assertEquals("New", saved.getValue().getName());
        assertEquals(triangle, saved.getValue().getVertices());
    }

    @Test
    void updateNavigableAreaSavesTheFirstArea() {
        NavigableArea first = new NavigableArea("Gulf", SQUARE);

        service.updateNavigableArea(first);

        verify(ports).saveNavigableArea(first);
    }

    @Test
    void anInvalidPolygonOrNameIsRejectedAndNothingIsSaved() {
        NavigableArea bowTie = new NavigableArea("Bad",
                List.of(new GeoPoint(0, 0), new GeoPoint(0, 2), new GeoPoint(2, 0), new GeoPoint(2, 2)));
        NavigableArea noName = new NavigableArea(" ", SQUARE);

        ValidationException e = assertThrows(ValidationException.class, () -> service.updateNavigableArea(bowTie));
        assertField("name", () -> service.updateNavigableArea(noName));

        assertEquals("vertices", e.getField());
        assertTrue(e.getMessage().contains("cross"), e.getMessage());
        verify(ports, never()).saveNavigableArea(any());
    }

    @Test
    void onlyAnAdministratorMayChangeTheNavigableWater() {
        when(auth.currentUser()).thenReturn(DISPATCHER);

        assertThrows(AccessDeniedException.class, () -> service.updateNavigableArea(new NavigableArea("Gulf", SQUARE)));
        verify(ports, never()).saveNavigableArea(any());
    }

    @Test
    void constructorArgumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new PortService(null, auth));
        assertThrows(NullPointerException.class, () -> new PortService(ports, null));
        assertThrows(NullPointerException.class, () -> service.addPort(null));
        assertThrows(NullPointerException.class, () -> service.updateNavigableArea(null));
    }
}
