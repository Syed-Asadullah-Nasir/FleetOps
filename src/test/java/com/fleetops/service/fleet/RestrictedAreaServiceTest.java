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
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.exception.VesselsInsideAreaException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.VesselRepository;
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
    private VesselRepository vessels;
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
        vessels = mock(VesselRepository.class);
        service = new RestrictedAreaService(areas, vessels, auth, events);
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
        return service.createArea(name, "desc", RiskLevel.MEDIUM, SQUARE, false);
    }

    @Test
    void createAreaSavesAnActiveAreaOwnedByTheAdministrator() {
        RestrictedArea area = service.createArea(" Reef ", " Shallow reef ", RiskLevel.HIGH, SQUARE, false);

        assertEquals("Reef", area.getName());
        assertEquals("Shallow reef", area.getDescription());
        assertEquals(RiskLevel.HIGH, area.getRiskLevel());
        assertSame(ADMIN, area.getCreatedBy());
        assertTrue(area.isActive());
        assertEquals(SQUARE, area.getVertices());
    }

    @Test
    void theDescriptionIsOptional() {
        assertNull(service.createArea("A", "  ", RiskLevel.LOW, SQUARE, false).getDescription());
        assertNull(service.createArea("B", null, RiskLevel.LOW, SQUARE, false).getDescription());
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
        assertField("name", () -> service.createArea(null, null, RiskLevel.LOW, SQUARE, false));
        assertField("name", () -> service.createArea("  ", null, RiskLevel.LOW, SQUARE, false));
        assertField("name", () -> service.createArea("x".repeat(101), null, RiskLevel.LOW, SQUARE, false));
        assertField("riskLevel", () -> service.createArea("A", null, null, SQUARE, false));
        assertField("description", () -> service.createArea("A", "x".repeat(256), RiskLevel.LOW, SQUARE, false));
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
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, null, false));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, List.of(), false));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, SQUARE.subList(0, 2), false));
        assertField("vertices", () -> service.createArea("A", null, RiskLevel.LOW, BOW_TIE, false));
        verify(areas, never()).save(any());
    }

    @Test
    void createAreaAcceptsAClosedPolygon() {
        List<GeoPoint> closed = new ArrayList<>(SQUARE);
        closed.add(SQUARE.get(0));

        assertEquals(1, service.createArea("A", null, RiskLevel.LOW, closed, false).getAreaId());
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

    private RestrictedArea edited(RestrictedArea original, String name, List<GeoPoint> vertices) {
        RestrictedArea edit = new RestrictedArea(name, "new text", RiskLevel.LOW, ADMIN, vertices);
        edit.setAreaId(original.getAreaId());
        edit.setVersion(original.getVersion());
        return edit;
    }

    private static final List<GeoPoint> TRIANGLE =
            List.of(new GeoPoint(24, 54), new GeoPoint(24, 55), new GeoPoint(25, 54.5));

    @Test
    void updateChangesDetailsAndShapeButNotTheStateOrOwner() {
        RestrictedArea area = create("Reef");
        area.deactivate();
        events.published.clear();

        service.update(edited(area, " Big reef ", TRIANGLE), false);

        assertEquals("Big reef", area.getName());
        assertEquals("new text", area.getDescription());
        assertEquals(RiskLevel.LOW, area.getRiskLevel());
        assertEquals(TRIANGLE, area.getVertices());
        assertTrue(!area.isActive(), "the active flag is only changed by setActive");
        assertSame(ADMIN, area.getCreatedBy());
        assertEquals(1, events.published.size());
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(0).getType());
        assertSame(area, events.published.get(0).getPayload());
    }

    @Test
    void updateKeepsTheVersionTheUserLoadedSoStaleEditsAreDetected() {
        RestrictedArea area = create("Reef");
        RestrictedArea edit = edited(area, "Reef", SQUARE);
        edit.setVersion(7);

        service.update(edit, false);

        assertEquals(7, area.getVersion());
    }

    @Test
    void updateAllowsKeepingTheOwnNameEvenInOtherCase() {
        RestrictedArea area = create("Reef");

        service.update(edited(area, "REEF", SQUARE), false);

        assertEquals("REEF", area.getName());
    }

    @Test
    void updateRejectsTheNameOfAnotherArea() {
        create("Reef");
        RestrictedArea other = create("Bank");

        assertField("name", () -> service.update(edited(other, "reef", SQUARE), false));
        assertEquals("Bank", other.getName());
    }

    @Test
    void updateRejectsInvalidDetailsAndPolygons() {
        RestrictedArea area = create("Reef");

        assertField("name", () -> service.update(edited(area, " ", SQUARE), false));
        assertField("vertices", () -> service.update(edited(area, "Reef", BOW_TIE), false));
        RestrictedArea noRisk = edited(area, "Reef", SQUARE);
        noRisk.setRiskLevel(null);
        assertField("riskLevel", () -> service.update(noRisk, false));
        RestrictedArea longText = edited(area, "Reef", SQUARE);
        longText.setDescription("x".repeat(256));
        assertField("description", () -> service.update(longText, false));
        assertEquals(SQUARE, area.getVertices());
        assertEquals(1, events.published.size(), "only the creation was published");
    }

    @Test
    void updateRejectsAnAreaThatNoLongerExists() {
        RestrictedArea ghost = edited(create("Reef"), "Reef", SQUARE);
        ghost.setAreaId(99);

        assertField("areaId", () -> service.update(ghost, false));
    }

    @Test
    void updatePassesOnAConcurrentChangeAndPublishesNothing() {
        RestrictedArea area = create("Reef");
        events.published.clear();
        when(areas.save(any(RestrictedArea.class))).thenThrow(new com.fleetops.exception.ConcurrentUpdateException("RestrictedArea"));

        assertThrows(com.fleetops.exception.ConcurrentUpdateException.class, () -> service.update(edited(area, "Reef", SQUARE), false));
        assertTrue(events.published.isEmpty());
    }

    @Test
    void onlyAdministratorsUpdateAndActivate() {
        RestrictedArea area = create("Reef");
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.update(edited(area, "X", SQUARE), false));
            assertThrows(AccessDeniedException.class, () -> service.setActive(area.getAreaId(), false, false));
        }
        assertEquals("Reef", area.getName());
        assertTrue(area.isActive());
    }

    @Test
    void setActiveDeactivatesAndReactivatesAndPublishesEachChange() {
        RestrictedArea area = create("Reef");
        events.published.clear();

        service.setActive(area.getAreaId(), false, false);
        assertTrue(!area.isActive());
        assertTrue(service.getActiveAreas().isEmpty());

        service.setActive(area.getAreaId(), true, false);
        assertTrue(area.isActive());
        assertEquals(List.of(area), service.getActiveAreas());
        assertEquals(2, events.published.size());
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(1).getType());
    }

    @Test
    void setActiveDoesNothingWhenTheStateIsAlreadyRight() {
        RestrictedArea area = create("Reef");
        events.published.clear();

        service.setActive(area.getAreaId(), true, false);

        verify(areas, org.mockito.Mockito.times(1)).save(any());
        assertTrue(events.published.isEmpty());
    }

    @Test
    void setActiveRejectsAnUnknownArea() {
        assertField("areaId", () -> service.setActive(99, false, false));
    }

    @Test
    void deleteRemovesTheAreaAndPublishesTheDeletedArea() {
        RestrictedArea area = create("Reef");
        events.published.clear();
        org.mockito.Mockito.doAnswer(call -> stored.removeIf(a -> a.getAreaId() == (int) call.getArgument(0)))
                .when(areas).delete(area.getAreaId());

        service.delete(area.getAreaId());

        verify(areas).delete(area.getAreaId());
        assertTrue(stored.isEmpty());
        assertEquals(1, events.published.size());
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(0).getType());
        assertSame(area, events.published.get(0).getPayload());
    }

    @Test
    void deleteRejectsAnUnknownAreaAndPublishesNothing() {
        assertField("areaId", () -> service.delete(99));
        verify(areas, never()).delete(any());
        assertTrue(events.published.isEmpty());
    }

    @Test
    void onlyAdministratorsDelete() {
        RestrictedArea area = create("Reef");
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.delete(area.getAreaId()));
        }
        verify(areas, never()).delete(any());
    }

    @Test
    void getAreaReturnsTheAreaOrRejectsAnUnknownId() {
        RestrictedArea area = create("A");

        assertSame(area, service.getArea(area.getAreaId()));
        assertField("areaId", () -> service.getArea(99));
    }
    // FR-66: vessels inside an area that is created, edited or activated

    private final List<Vessel> fleet = new ArrayList<>();

    private void vesselsInSquare() {
        Vessel inside = new Vessel("MV-3", "Cygnus", "Oil", 1000, 500,
                1.0, 12, new GeoPoint(25.5, 55.5));
        inside.setStatus(VesselStatus.ON_VOYAGE);
        Vessel retired = new Vessel("MV-9", "Old", "Oil", 1000, 500,
                1.0, 12, new GeoPoint(25.6, 55.6));
        retired.setStatus(VesselStatus.RETIRED);
        Vessel outside = new Vessel("MV-1", "Away", "Oil", 1000, 500,
                1.0, 12, new GeoPoint(27, 57));
        outside.setStatus(VesselStatus.IDLE);
        fleet.addAll(List.of(inside, retired, outside));
        when(vessels.findAll()).thenAnswer(call -> List.copyOf(fleet));
    }

    @Test
    void createListsTheVesselsInsideAndSavesNothingWithoutConfirmation() {
        vesselsInSquare();

        VesselsInsideAreaException e = assertThrows(VesselsInsideAreaException.class,
                () -> service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, false));

        assertEquals(List.of("MV-3 Cygnus (On voyage) at 25.50 N, 55.50 E"), e.getVessels());
        assertTrue(e.getMessage().contains("restricted area Reef"), e.getMessage());
        verify(areas, never()).save(any());
        assertTrue(events.published.isEmpty());
    }

    @Test
    void createWithConfirmationSavesTheArea() {
        vesselsInSquare();

        RestrictedArea area = service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, true);

        assertTrue(area.isActive());
        assertEquals(1, events.published.size());
    }

    @Test
    void createWithoutVesselsInsideNeedsNoConfirmation() {
        vesselsInSquare();

        assertEquals(1, service.createArea("Shoal", null, RiskLevel.LOW, TRIANGLE, false).getAreaId());
    }

    @Test
    void everyEditAsksEvenOfAnInactiveAreaAndLooksAtTheNewShape() {
        RestrictedArea area = service.createArea("Shoal", null, RiskLevel.LOW, TRIANGLE, false);
        service.setActive(area.getAreaId(), false, false);
        vesselsInSquare();
        events.published.clear();

        assertThrows(VesselsInsideAreaException.class,
                () -> service.update(edited(area, "Shoal", SQUARE), false));
        assertEquals(TRIANGLE, area.getVertices());
        assertTrue(events.published.isEmpty());

        service.update(edited(area, "Shoal", SQUARE), true);
        assertEquals(SQUARE, area.getVertices());
        assertTrue(!area.isActive());
    }

    @Test
    void anEditThatOnlyRenamesAnAreaWithVesselsInsideStillAsks() {
        RestrictedArea area = service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, false);
        vesselsInSquare();

        assertThrows(VesselsInsideAreaException.class,
                () -> service.update(edited(area, "Big reef", SQUARE), false));
        assertEquals("Reef", area.getName());
    }

    @Test
    void activatingAsksButDeactivatingNever() {
        RestrictedArea area = service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, false);
        vesselsInSquare();

        service.setActive(area.getAreaId(), false, false);
        assertTrue(!area.isActive());

        assertThrows(VesselsInsideAreaException.class,
                () -> service.setActive(area.getAreaId(), true, false));
        assertTrue(!area.isActive());

        service.setActive(area.getAreaId(), true, true);
        assertTrue(area.isActive());
    }
}
