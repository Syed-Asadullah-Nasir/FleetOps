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

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.service.auth.AuthService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RestrictedAreaServiceTest {

    private static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    private static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);
    private static final User OPERATOR = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);
    private static final List<GeoPoint> SQUARE =
            List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56), new GeoPoint(26, 55));
    private static final List<GeoPoint> BOW_TIE =
            List.of(new GeoPoint(25, 55), new GeoPoint(26, 56), new GeoPoint(25, 56), new GeoPoint(26, 55));

    private RestrictedAreaRepository areas;
    private AuthService auth;
    private RecordingPublisher events;
    private RestrictedAreaService service;
    private final List<RestrictedArea> stored = new ArrayList<>();

    /** A publisher that remembers the events instead of delivering them. */
    static class RecordingPublisher extends com.fleetops.observer.FleetEventPublisher {
        final List<FleetEvent> published = new ArrayList<>();

        @Override
        public void publish(FleetEvent fleetEvent) {
            published.add(fleetEvent);
        }
    }

    @BeforeEach
    void setUp() {
        areas = mock(RestrictedAreaRepository.class);
        auth = mock(AuthService.class);
        events = new RecordingPublisher();
        service = new RestrictedAreaService(areas, auth, events);
        when(auth.currentUser()).thenReturn(ADMIN);
        when(areas.save(any(RestrictedArea.class))).thenAnswer(call -> {
            RestrictedArea a = call.getArgument(0);
            if (a.getAreaId() == 0) {
                a.setAreaId(stored.size() + 1);
                stored.add(a);
            }
            return a;
        });
        when(areas.findAll()).thenAnswer(call -> List.copyOf(stored));
        when(areas.findActive()).thenAnswer(call -> stored.stream().filter(RestrictedArea::isActive).toList());
        when(areas.findById(any())).thenAnswer(call ->
                stored.stream().filter(a -> a.getAreaId() == (int) call.getArgument(0)).findFirst());
    }

    private static void assertField(String field, org.junit.jupiter.api.function.Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private RestrictedArea create(String name) {
        return service.createArea(name, "desc", RiskLevel.MEDIUM, SQUARE);
    }

    @Test
    void createAreaSavesAnActiveAreaOwnedByTheAdministrator() {
        RestrictedArea area = service.createArea(" Reef ", " Shallow reef ", RiskLevel.HIGH, SQUARE);

        assertEquals("Reef", area.getName());
        assertEquals("Shallow reef", area.getDescription());
        assertEquals(RiskLevel.HIGH, area.getRiskLevel());
        assertSame(ADMIN, area.getCreatedBy());
        assertTrue(area.isActive());
        assertEquals(SQUARE, area.getVertices());
    }

    @Test
    void theDescriptionIsOptional() {
        assertNull(service.createArea("A", "  ", RiskLevel.LOW, SQUARE).getDescription());
        assertNull(service.createArea("B", null, RiskLevel.LOW, SQUARE).getDescription());
    }

    @Test
    void createAreaPublishesAZoneChangedEvent() {
        RestrictedArea area = create("Reef");

        assertEquals(1, events.published.size());
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(0).getType());
        assertSame(area, events.published.get(0).getPayload());
    }

    @Test
    void createAreaRejectsBadNamesRiskAndDescription() {
        assertField("name", () -> service.createArea(null, null, RiskLevel.LOW, SQUARE));
        assertField("name", () -> service.createArea("  ", null, RiskLevel.LOW, SQUARE));
        assertField("name", () -> service.createArea("x".repeat(101), null, RiskLevel.LOW, SQUARE));
        assertField("riskLevel", () -> service.createArea("A", null, null, SQUARE));
        assertField("description", () -> service.createArea("A", "x".repeat(256), RiskLevel.LOW, SQUARE));
        verify(areas, never()).save(any());
        assertTrue(events.published.isEmpty());
    }

    @Test
    void createAreaRejectsADuplicateNameIgnoringCase() {
        create("Reef");

        assertField("name", () -> create("reef"));
        assertEquals(1, stored.size());
    }

    @Test
    void createAreaRejectsPolygonsWithTooFewPointsOrCrossingEdges() {
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, null));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, List.of()));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, SQUARE.subList(0, 2)));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, BOW_TIE));
        verify(areas, never()).save(any());
    }

    @Test
    void createAreaAcceptsAClosedPolygon() {
        List<GeoPoint> closed = new ArrayList<>(SQUARE);
        closed.add(SQUARE.get(0));

        assertEquals(1, service.createArea("A", null, RiskLevel.LOW, closed).getAreaId());
    }

    @Test
    void onlyAdministratorsCreateAndList() {
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> create("A"));
            assertThrows(AccessDeniedException.class, () -> service.listAreas());
            assertThrows(AccessDeniedException.class, () -> service.getArea(1));
        }
        verify(areas, never()).save(any());
    }

    @Test
    void nobodyLoggedInIsNotAuthenticated() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> create("A"));
        assertThrows(AuthenticationException.class, () -> service.getActiveAreas());
    }

    @Test
    void getActiveAreasIsOpenToEveryRoleAndSkipsInactiveAreas() {
        create("A");
        RestrictedArea off = create("B");
        off.deactivate();

        for (User user : List.of(ADMIN, DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(user);
            assertEquals(List.of("A"), service.getActiveAreas().stream().map(RestrictedArea::getName).toList());
        }
    }

    @Test
    void listAreasIncludesInactiveAreasOrderedByName() {
        create("zeta");
        create("Alpha");
        stored.get(0).deactivate();

        assertEquals(List.of("Alpha", "zeta"), service.listAreas().stream().map(RestrictedArea::getName).toList());
    }

    @Test
    void getAreaReturnsTheAreaOrRejectsAnUnknownId() {
        RestrictedArea area = create("A");

        assertSame(area, service.getArea(area.getAreaId()));
        assertField("areaId", () -> service.getArea(99));
    }
}
