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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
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
    private com.fleetops.repository.VoyageRepository voyages;
    private com.fleetops.service.admin.AuditService audit;
    private com.fleetops.repository.UnitOfWork work;
    private com.fleetops.observer.FleetEventPublisher events;
    private PositionCheck positions;
    private final List<com.fleetops.observer.FleetEvent> published = new java.util.ArrayList<>();

    @BeforeEach
    void setUp() {
        ports = mock(PortRepository.class);
        auth = mock(AuthService.class);
        voyages = mock(com.fleetops.repository.VoyageRepository.class);
        audit = mock(com.fleetops.service.admin.AuditService.class);
        work = mock(com.fleetops.repository.UnitOfWork.class);
        when(work.inTransaction(any())).thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(0).get());
        events = new com.fleetops.observer.FleetEventPublisher();
        events.subscribe(published::add);
        positions = new PositionCheck(mock(com.fleetops.repository.SettingsRepository.class));
        service = new PortService(ports, auth, positions, voyages, audit, work, events);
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
        assertThrows(NullPointerException.class, () -> new PortService(null, auth, positions, voyages, audit, work, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, null, positions, voyages, audit, work, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, auth, null, voyages, audit, work, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, auth, positions, null, audit, work, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, auth, positions, voyages, null, work, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, auth, positions, voyages, audit, null, events));
        assertThrows(NullPointerException.class, () -> new PortService(ports, auth, positions, voyages, audit, work, null));
        assertThrows(NullPointerException.class, () -> service.addPort(null));
        assertThrows(NullPointerException.class, () -> service.updateNavigableArea(null));
    }

    // --- edit a port (approved extension "Edit ports") ------------------------------------------------

    private Port stored(int id, String code, String name, GeoPoint at) {
        Port port = new Port(code, name, "Qatar", at);
        port.setPortId(id);
        when(ports.findById(id)).thenReturn(java.util.Optional.of(port));
        return port;
    }

    private com.fleetops.domain.model.Voyage voyageTo(int id, Port destination, com.fleetops.domain.enums.VoyageStatus status) {
        com.fleetops.domain.model.Vessel vessel = new com.fleetops.domain.model.Vessel("MV-" + id, "Ship " + id, "Oil", 9000,
                5000, 0.5, 14, HERE);
        vessel.setVesselId(id);
        com.fleetops.domain.model.Voyage voyage = new com.fleetops.domain.model.Voyage(vessel, null, destination, DISPATCHER,
                java.time.LocalDateTime.of(2026, 12, 1, 8, 0));
        voyage.setVoyageId(id);
        voyage.setStatus(status);
        return voyage;
    }

    @Test
    void renamingAPortSavesItAndAuditsTheOldAndNewValuesWithoutAnEvent() {
        Port doha = stored(5, "DOH-1", "Doha", HERE);

        Port saved = service.updatePort(5, " Doha Port ", " Qatar ", HERE, false);

        assertEquals("Doha Port", saved.getName());
        assertEquals("Qatar", saved.getCountry());
        assertEquals("DOH-1", saved.getCode(), "the port ID cannot change");
        assertSame(doha, saved);
        verify(audit).record(ADMIN, com.fleetops.domain.enums.AuditEntityType.PORT, 5, PortService.ACTION_UPDATE,
                "Doha, Qatar, 25.2700,55.3000", "Doha Port, Qatar, 25.2700,55.3000");
        assertTrue(published.isEmpty(), "a rename does not change any route");
    }

    @Test
    void theNameMustStayUniqueAndTheFieldsValid() {
        stored(5, "DOH-1", "Doha", HERE);
        Port other = stored(6, "MCT-1", "Muscat", new GeoPoint(23.6, 58.6));
        when(ports.findByName("Muscat")).thenReturn(other);

        assertField("name", () -> service.updatePort(5, "Muscat", null, HERE, false));
        assertField("name", () -> service.updatePort(5, " ", null, HERE, false));
        assertField("location", () -> service.updatePort(5, "Doha", null, null, false));
        assertField("portId", () -> service.updatePort(99, "Doha", null, HERE, false));
        verify(ports, never()).save(any());
    }

    @Test
    void aMovedPortMustLieOnTheNavigableWater() {
        stored(5, "DOH-1", "Doha", HERE);
        when(ports.getNavigableArea()).thenReturn(new NavigableArea("Gulf", SQUARE));

        assertField("location", () -> service.updatePort(5, "Doha", null, new GeoPoint(30, 60), false));
        verify(ports, never()).save(any());

        Port saved = service.updatePort(5, "Doha", null, new GeoPoint(25.5, 52.0), false);
        assertEquals(new GeoPoint(25.5, 52.0), saved.getLocation());
    }

    @Test
    void withoutNavigableWaterAnyPositionIsAccepted() {
        stored(5, "DOH-1", "Doha", HERE);

        assertEquals(new GeoPoint(30, 60), service.updatePort(5, "Doha", null, new GeoPoint(30, 60), false).getLocation());
    }

    @Test
    void movingAPortThatVoyagesUseAsksForConfirmationThenAnnouncesTheMove() {
        Port doha = stored(5, "DOH-1", "Doha", HERE);
        com.fleetops.domain.model.Voyage planned = voyageTo(1, doha, com.fleetops.domain.enums.VoyageStatus.PLANNED);
        com.fleetops.domain.model.Voyage finished = voyageTo(2, doha, com.fleetops.domain.enums.VoyageStatus.COMPLETED);
        when(voyages.findActive()).thenReturn(List.of(planned, finished));
        GeoPoint moved = new GeoPoint(25.3, 55.4);

        com.fleetops.exception.PortInUseException warning = assertThrows(com.fleetops.exception.PortInUseException.class,
                () -> service.updatePort(5, "Doha", "Qatar", moved, false));

        assertEquals(List.of("V-1 MV-1 Ship 1: current position to Doha (Planned)"), warning.getVoyages(),
                "only unfinished voyages");
        verify(ports, never()).save(any());
        assertEquals(HERE, doha.getLocation(), "nothing changed");

        service.updatePort(5, "Doha", "Qatar", moved, true);

        assertEquals(moved, doha.getLocation());
        assertEquals(1, published.size());
        assertEquals(com.fleetops.observer.FleetEventType.PORT_CHANGED, published.get(0).getType());
        assertSame(doha, published.get(0).getPayload());
    }

    @Test
    void renamingAPortThatVoyagesUseNeedsNoConfirmation() {
        Port doha = stored(5, "DOH-1", "Doha", HERE);
        when(voyages.findActive()).thenReturn(List.of(voyageTo(1, doha, com.fleetops.domain.enums.VoyageStatus.IN_TRANSIT)));

        assertEquals("Doha Port", service.updatePort(5, "Doha Port", null, HERE, false).getName());
    }

    @Test
    void onlyAnAdministratorEditsAPort() {
        stored(5, "DOH-1", "Doha", HERE);
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertThrows(AccessDeniedException.class, () -> service.updatePort(5, "X", null, HERE, true));
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> service.updatePort(5, "X", null, HERE, true));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.updatePort(5, "X", null, HERE, true));
        verify(ports, never()).save(any());
        verify(audit, never()).record(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
    }
}
