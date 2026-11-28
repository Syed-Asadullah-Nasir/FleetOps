package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.fleetops.exception.OverlappingZoneException;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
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
    private com.fleetops.service.admin.AuditService audit;
    private com.fleetops.repository.UnitOfWork work;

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
        audit = mock(com.fleetops.service.admin.AuditService.class);
        work = mock(com.fleetops.repository.UnitOfWork.class);
        when(work.inTransaction(any())).thenAnswer(call -> call.<java.util.function.Supplier<?>>getArgument(0).get());
        org.mockito.Mockito.doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(work).afterCommit(any());
        service = new RestrictedAreaService(areas, vessels, auth, events, audit, work);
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
        org.mockito.Mockito.doAnswer(call -> stored.removeIf(a -> a.getAreaId() == (int) call.getArgument(0)))
                .when(areas).delete(any());
    }

    private static void assertField(String field, org.junit.jupiter.api.function.Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    /** Creates an area in a square of its own, beside the ones created before (active areas may not overlap). */
    private RestrictedArea create(String name) {
        return service.createArea(name, "desc", RiskLevel.MEDIUM, shifted(SQUARE, stored.size() * 2), false);
    }

    static List<GeoPoint> shifted(List<GeoPoint> shape, double dLng) {
        return shape.stream().map(p -> new GeoPoint(p.lat(), p.lng() + dLng)).toList();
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
        assertNull(service.createArea("B", null, RiskLevel.LOW, shifted(SQUARE, 2), false).getDescription());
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

    // --- overlap rule and merge (approved extension "Merge overlapping zones", changes FR-72) ----------------------

    private static List<GeoPoint> box(double south, double west, double north, double east) {
        return ZoneGeometryTest.box(south, west, north, east);
    }

    /** An area stored directly, as data that existed before the rule (grandfathered). */
    private RestrictedArea storedArea(String name, RiskLevel risk, String description, List<GeoPoint> shape) {
        RestrictedArea a = new RestrictedArea(name, description, risk, ADMIN, shape);
        a.setAreaId(stored.size() + 1);
        stored.add(a);
        return a;
    }

    @Test
    void aNewAreaThatOverlapsAnActiveAreaIsRefusedAndNothingIsSaved() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));

        OverlappingZoneException e = assertThrows(OverlappingZoneException.class,
                () -> service.createArea("Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), false));

        assertEquals(List.of("Reef"), e.getOverlapped());
        assertEquals(1, stored.size());
        assertTrue(events.published.isEmpty());
    }

    @Test
    void areasThatOnlyTouchAreNotOverlapping() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));

        assertEquals(2, service.createArea("Bank", null, RiskLevel.LOW, box(25, 56, 26, 57), false).getAreaId());
    }

    @Test
    void deactivatedAreasAreIgnoredUntilTheyAreActivatedAgain() {
        RestrictedArea off = storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        off.deactivate();

        RestrictedArea bank = service.createArea("Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), false);

        assertEquals(2, bank.getAreaId());
        assertThrows(OverlappingZoneException.class, () -> service.setActive(off.getAreaId(), true, true));
        assertFalse(off.isActive());
    }

    @Test
    void editingAnActiveAreaIntoAnOverlapIsRefusedButAnInactiveOneMayBeEdited() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        RestrictedArea bank = service.createArea("Bank", null, RiskLevel.LOW, box(27, 57, 28, 58), false);

        assertThrows(OverlappingZoneException.class,
                () -> service.update(edited(bank, "Bank", box(25.5, 55.5, 26.5, 56.5)), false));

        bank.deactivate();
        service.update(edited(bank, "Bank", box(25.5, 55.5, 26.5, 56.5)), false);
        assertEquals(box(25.5, 55.5, 26.5, 56.5), bank.getVertices());
    }

    @Test
    void twoOverlappingRectanglesMergeIntoOneAreaWithTheUnionAndTheHigherRisk() {
        RestrictedArea reef = storedArea("Reef", RiskLevel.HIGH, "Shallow reef", box(25, 55, 26, 56));
        List<GeoPoint> drawn = box(25.5, 55.5, 26.5, 56.5);

        RestrictedArea merged = service.mergeArea(0, 0, "Bank", "Sand bank", RiskLevel.LOW, drawn, "Reef", false);

        assertEquals(1, stored.size(), "one area instead of two");
        assertSame(merged, stored.get(0));
        assertEquals("Reef", merged.getName(), "the name of the higher-risk area");
        assertEquals(RiskLevel.HIGH, merged.getRiskLevel());
        assertEquals("Sand bank; Shallow reef", merged.getDescription());
        assertEquals(1.75, ZoneGeometry.area(merged.getVertices()), 1e-9, "the union of the two rectangles");
        assertTrue(merged.isActive());
        verify(areas).delete(reef.getAreaId());
        verify(audit).record(ADMIN, com.fleetops.domain.enums.AuditEntityType.RESTRICTED_AREA, merged.getAreaId(),
                RestrictedAreaService.ACTION_MERGE, "merged 1", "Reef");
        assertEquals(1, events.published.size(), "one zone change, so the voyages are re-checked once (FR-21)");
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(0).getType());
    }

    @Test
    void theProposalTakesTheHighestRiskItsNameAndTheEditedAreaOnATie() {
        storedArea("North", RiskLevel.MEDIUM, "a", box(25, 55, 26, 56));
        RestrictedArea edited = storedArea("South", RiskLevel.MEDIUM, "a", box(27, 57, 28, 58));

        RestrictedAreaService.MergeProposal tie = service.proposeMerge(edited.getAreaId(), "South", "a", RiskLevel.MEDIUM,
                box(25.5, 55.5, 26.5, 56.5));

        assertEquals("South", tie.name(), "a tie keeps the name of the area being edited");
        assertEquals(RiskLevel.MEDIUM, tie.riskLevel());
        assertEquals("a", tie.description(), "the same description only once");
        assertEquals(List.of("North"), tie.overlapped().stream().map(RestrictedArea::getName).toList());

        RestrictedAreaService.MergeProposal lower = service.proposeMerge(edited.getAreaId(), "South", "a", RiskLevel.LOW,
                box(25.5, 55.5, 26.5, 56.5));
        assertEquals("North", lower.name());
        assertEquals(RiskLevel.MEDIUM, lower.riskLevel(), "the risk is never lowered");
    }

    @Test
    void anEditedAreaKeepsItsIdAndTheOverlappedOnesAreRemovedEvenThroughAChain() {
        storedArea("A", RiskLevel.LOW, null, box(25, 55, 26, 56));
        storedArea("B", RiskLevel.LOW, null, box(25.5, 56.5, 26.5, 57.5));
        RestrictedArea edited = storedArea("C", RiskLevel.LOW, null, box(28, 58, 29, 59));
        // The new shape overlaps A; A plus the shape do not reach B, but the shape also overlaps B at its east end.
        List<GeoPoint> drawn = box(25.4, 55.5, 25.8, 56.8);

        RestrictedArea merged = service.mergeArea(edited.getAreaId(), edited.getVersion(), "C", null, RiskLevel.LOW, drawn,
                "C", false);

        assertEquals(edited.getAreaId(), merged.getAreaId());
        assertEquals(List.of("C"), stored.stream().map(RestrictedArea::getName).toList());
        verify(audit).record(ADMIN, com.fleetops.domain.enums.AuditEntityType.RESTRICTED_AREA, edited.getAreaId(),
                RestrictedAreaService.ACTION_MERGE, "merged 3, 1, 2", "C");
    }

    @Test
    void aMergeThatWouldLeaveAHoleIsRefused() {
        storedArea("North", RiskLevel.LOW, null, box(25.8, 55, 26, 56));
        storedArea("South", RiskLevel.LOW, null, box(25, 55, 25.2, 56));
        storedArea("West", RiskLevel.LOW, null, box(25, 55, 26, 55.2));
        // A bar on the east side closes the ring around a gap.
        assertField("vertices", () -> service.mergeArea(0, 0, "East", null, RiskLevel.LOW, box(25, 55.8, 26, 56), "East",
                false));
        assertEquals(3, stored.size());
        verify(areas, never()).delete(any());
    }

    @Test
    void theMergedNameMustNotBelongToAnAreaThatStays() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        storedArea("Far", RiskLevel.LOW, null, box(28, 58, 29, 59));

        assertField("name", () -> service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), "far",
                false));
        assertEquals("reef", service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), "reef",
                false).getName(), "the name of an area that is merged may be reused");
    }

    @Test
    void theMergedShapeAsksForConfirmationForTheVesselsInsideIt() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        Vessel inReef = new Vessel("MV-3", "Cygnus", "Oil", 1000, 500, 1, 12, new GeoPoint(25.2, 55.2));
        inReef.setStatus(VesselStatus.ON_VOYAGE);
        when(vessels.findAll()).thenReturn(List.of(inReef));

        assertThrows(VesselsInsideAreaException.class, () -> service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW,
                box(25.5, 55.5, 26.5, 56.5), "Reef", false));
        assertEquals(1, stored.size());
        service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), "Reef", true);
        assertEquals(1, stored.size());
    }

    @Test
    void areasThatAlreadyOverlapAreKeptListedAndRefusedWhenSavedAgain() {
        RestrictedArea reef = storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        storedArea("Bank", RiskLevel.LOW, null, box(25.5, 55.5, 26.5, 56.5));

        assertEquals(java.util.Map.of(1, List.of("Bank"), 2, List.of("Reef")), service.overlapsBetweenActiveAreas());
        assertThrows(OverlappingZoneException.class, () -> service.update(edited(reef, "Reef", reef.getVertices()), false));

        RestrictedArea merged = service.mergeArea(reef.getAreaId(), reef.getVersion(), "Reef", null, RiskLevel.HIGH,
                reef.getVertices(), "Reef", false);
        assertEquals(1, stored.size());
        assertEquals(1.75, ZoneGeometry.area(merged.getVertices()), 1e-9);
        assertTrue(service.overlapsBetweenActiveAreas().isEmpty());
    }

    @Test
    void aShapeThatOverlapsNothingIsSavedAsUsualByMerge() {
        RestrictedArea saved = service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW, box(25, 55, 26, 56), "Bank", false);

        assertEquals("Bank", saved.getName());
        verify(audit, never()).record(any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.eq(
                RestrictedAreaService.ACTION_MERGE), any(), any());
        verify(audit).record(ADMIN, com.fleetops.domain.enums.AuditEntityType.RESTRICTED_AREA, saved.getAreaId(),
                RestrictedAreaService.ACTION_CREATE, null, "Bank (active)");
    }

    // Audit entries for every change of an area (NFR-13, approved extension "Audit Log tab")

    private void assertAudited(int areaId, String action, String oldValue, String newValue) {
        verify(audit).record(ADMIN, com.fleetops.domain.enums.AuditEntityType.RESTRICTED_AREA, areaId, action, oldValue,
                newValue);
    }

    @Test
    void creatingAnAreaIsAuditedWithItsNameAndState() {
        RestrictedArea active = service.createArea("Bank", null, RiskLevel.LOW, SQUARE, true);
        RestrictedArea inactive = service.createArea("Draft", null, RiskLevel.LOW, shifted(SQUARE, 4), false, false);

        assertAudited(active.getAreaId(), RestrictedAreaService.ACTION_CREATE, null, "Bank (active)");
        assertAudited(inactive.getAreaId(), RestrictedAreaService.ACTION_CREATE, null, "Draft (inactive)");
    }

    @Test
    void editingAnAreaIsAuditedWithTheOldAndNewSummary() {
        RestrictedArea reef = storedArea("Reef", RiskLevel.HIGH, null, SQUARE);
        RestrictedArea edit = new RestrictedArea("Big reef", null, RiskLevel.MEDIUM, ADMIN, SQUARE);
        edit.setAreaId(reef.getAreaId());

        service.update(edit, false);

        assertAudited(reef.getAreaId(), RestrictedAreaService.ACTION_UPDATE, "Reef, HIGH, 4 corners",
                "Big reef, MEDIUM, 4 corners");
    }

    @Test
    void activatingAndDeactivatingAreAuditedAndAChangeThatChangesNothingIsNot() {
        RestrictedArea reef = storedArea("Reef", RiskLevel.HIGH, null, SQUARE);

        service.setActive(reef.getAreaId(), true, false);
        verify(audit, never()).record(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());

        service.setActive(reef.getAreaId(), false, false);
        service.setActive(reef.getAreaId(), true, false);

        assertAudited(reef.getAreaId(), RestrictedAreaService.ACTION_DEACTIVATE, "ACTIVE", "INACTIVE");
        assertAudited(reef.getAreaId(), RestrictedAreaService.ACTION_ACTIVATE, "INACTIVE", "ACTIVE");
    }

    @Test
    void deletingAnAreaIsAuditedWithItsName() {
        RestrictedArea reef = storedArea("Reef", RiskLevel.HIGH, null, SQUARE);

        service.delete(reef.getAreaId());

        assertAudited(reef.getAreaId(), RestrictedAreaService.ACTION_DELETE, "Reef", null);
    }

    @Test
    void aRefusedChangeWritesNoAuditEntry() {
        vesselsInSquare();

        assertThrows(VesselsInsideAreaException.class, () -> service.createArea("Reef", null, RiskLevel.LOW, SQUARE, false));

        verify(audit, never()).record(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any());
    }

    @Test
    void onlyAnAdministratorProposesOrMerges() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));
        when(auth.currentUser()).thenReturn(DISPATCHER);

        assertThrows(AccessDeniedException.class, () -> service.proposeMerge(0, "B", null, RiskLevel.LOW, box(25, 55, 26, 56)));
        assertThrows(AccessDeniedException.class,
                () -> service.mergeArea(0, 0, "B", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), "B", true));
        assertThrows(AccessDeniedException.class, () -> service.overlapsBetweenActiveAreas());
        assertEquals(1, stored.size());
    }

    // "Save as Inactive" and the "Vessels inside" column (approved extensions)

    @Test
    void anAreaCanBeCreatedInactiveAndIsNotUsedForOverlapChecks() {
        storedArea("Reef", RiskLevel.HIGH, null, box(25, 55, 26, 56));

        RestrictedArea saved = service.createArea("Draft", "later", RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), false, false);

        assertFalse(saved.isActive());
        assertEquals(2, stored.size());
        assertEquals(FleetEventType.ZONE_CHANGED, events.published.get(0).getType());
        assertThrows(OverlappingZoneException.class, () -> service.setActive(saved.getAreaId(), true, true));
    }

    @Test
    void anInactiveNewAreaWithVesselsInsideStillAsksForTheFr66Confirmation() {
        vesselsInSquare();

        assertThrows(VesselsInsideAreaException.class,
                () -> service.createArea("Draft", null, RiskLevel.LOW, SQUARE, false, false));
        assertTrue(stored.isEmpty());

        RestrictedArea saved = service.createArea("Draft", null, RiskLevel.LOW, SQUARE, false, true);

        assertFalse(saved.isActive());
    }

    @Test
    void theShortCreateStillCreatesAnActiveArea() {
        assertTrue(service.createArea("Bank", null, RiskLevel.LOW, SQUARE, false).isActive());
    }

    @Test
    void theVesselsInsideAreCountedForEveryAreaButNotRetiredOnes() {
        vesselsInSquare();
        RestrictedArea square = storedArea("Square", RiskLevel.HIGH, null, SQUARE);
        RestrictedArea far = storedArea("Far", RiskLevel.LOW, null, box(10, 10, 11, 11));
        far.deactivate();

        assertEquals(java.util.Map.of(square.getAreaId(), 1, far.getAreaId(), 0), service.vesselsInsideByArea());
    }

    @Test
    void onlyAnAdministratorCountsTheVesselsInside() {
        when(auth.currentUser()).thenReturn(DISPATCHER);

        assertThrows(AccessDeniedException.class, () -> service.vesselsInsideByArea());
    }
}
