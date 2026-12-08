package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.service.auth.AuthService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class RestrictedAreaIntegrationTest {

    private static final List<GeoPoint> SQUARE =
            List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56), new GeoPoint(26, 55));

    private final TestDatabase db = TestDatabase.get();
    private HibernateRestrictedAreaRepository areas;
    private HibernateAlertRepository alerts;
    private RestrictedAreaService service;
    private final List<FleetEvent> events = new ArrayList<>();

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        events.clear();
        areas = new HibernateRestrictedAreaRepository(db.sessionFactory());
        alerts = new HibernateAlertRepository(db.sessionFactory());
        User admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        AuthService auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(events::add);
        service = new RestrictedAreaService(areas, new HibernateVesselRepository(db.sessionFactory()), auth, publisher,
                new com.fleetops.service.admin.AuditService(
                        new com.fleetops.repository.hibernate.HibernateAuditLogRepository(db.sessionFactory()), auth),
                new com.fleetops.repository.hibernate.HibernateUnitOfWork(db.sessionFactory()));
    }

    @Test
    void anAreaIsStoredWithItsCornersInOrderAndOnlyActiveOnesAreListedAsActive() {
        RestrictedArea reef = service.createArea("Reef", "Shallow reef", RiskLevel.HIGH, SQUARE, false);
        RestrictedArea bank = service.createArea("Bank", null, RiskLevel.LOW,
                SQUARE.stream().map(p -> new GeoPoint(p.lat(), p.lng() + 2)).toList(), false);
        service.setActive(bank.getAreaId(), false, false);

        RestrictedArea loaded = service.getArea(reef.getAreaId());
        assertEquals(SQUARE, loaded.getVertices());
        assertEquals(RiskLevel.HIGH, loaded.getRiskLevel());
        assertEquals("ada", loaded.getCreatedBy().getUsername());
        assertEquals(List.of("Reef"), service.getActiveAreas().stream().map(RestrictedArea::getName).toList());
        assertEquals(List.of("Bank", "Reef"), service.listAreas().stream().map(RestrictedArea::getName).toList());
        assertFalse(service.getArea(bank.getAreaId()).isActive());
    }

    @Test
    void everyChangeOfAnAreaIsInTheAuditLogWithTheUserAndTheDeletedAreaToo() {
        com.fleetops.repository.hibernate.HibernateAuditLogRepository log =
                new com.fleetops.repository.hibernate.HibernateAuditLogRepository(db.sessionFactory());
        RestrictedArea reef = service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, false, false);
        service.setActive(reef.getAreaId(), true, false);
        RestrictedArea edit = service.getArea(reef.getAreaId());
        edit.setName("Big reef");
        service.update(edit, false);
        service.setActive(reef.getAreaId(), false, false);
        service.delete(reef.getAreaId());

        List<String> actions = log.findByEntity(com.fleetops.domain.enums.AuditEntityType.RESTRICTED_AREA, reef.getAreaId())
                .stream().map(e -> e.getAction()).toList();

        assertEquals(List.of("CREATE", "ACTIVATE", "UPDATE", "DEACTIVATE", "DELETE"), actions);
        assertEquals("ada", log.findRecent(null, 1).get(0).getUser().getUsername());
    }

    @Test
    void anAreaCreatedInactiveIsStoredInactiveAndListedForTheAdministrator() {
        RestrictedArea draft = service.createArea("Draft", "later", RiskLevel.LOW, SQUARE, false, false);

        assertFalse(draft.isActive());
        assertFalse(service.getArea(draft.getAreaId()).isActive());
        assertEquals(List.of("Draft"), service.listAreas().stream().map(RestrictedArea::getName).toList());
        assertTrue(service.getActiveAreas().isEmpty());
    }

    @Test
    void theVesselsInsideEveryAreaAreCountedOnTheRealRepositories() {
        new HibernateVesselRepository(db.sessionFactory())
                .save(new Vessel("V-Aurora", "Aurora", "Container", 500.0, 300, 0.25, 14, new GeoPoint(25.5, 55.5)));
        RestrictedArea draft = service.createArea("Draft", null, RiskLevel.LOW, SQUARE, false, true);
        RestrictedArea far = service.createArea("Far", null, RiskLevel.LOW,
                SQUARE.stream().map(p -> new GeoPoint(p.lat() + 5, p.lng() + 5)).toList(), true);

        Map<Integer, Integer> counts = service.vesselsInsideByArea();

        assertEquals(2, counts.size());
        assertEquals(0, counts.get(far.getAreaId()));
        assertEquals(1, counts.get(draft.getAreaId()));
    }

    @Test
    void anEditedAreaKeepsItsNewShapeAndDetails() {
        RestrictedArea reef = service.createArea("Reef", "old", RiskLevel.HIGH, SQUARE, false);
        RestrictedArea edit = service.getArea(reef.getAreaId());
        edit.setName("Big reef");
        edit.setDescription(null);
        edit.setRiskLevel(RiskLevel.MEDIUM);
        edit.setVertices(List.of(new GeoPoint(24, 54), new GeoPoint(24, 55), new GeoPoint(25, 54.5)));

        service.update(edit, false);

        RestrictedArea loaded = service.getArea(reef.getAreaId());
        assertEquals("Big reef", loaded.getName());
        assertNull(loaded.getDescription());
        assertEquals(RiskLevel.MEDIUM, loaded.getRiskLevel());
        assertEquals(3, loaded.getVertices().size());
        assertTrue(loaded.isActive());
    }

    @Test
    void aDuplicateNameIsRejectedBeforeTheDatabaseIsTouched() {
        service.createArea("Reef", null, RiskLevel.LOW, SQUARE, false);

        assertThrows(ValidationException.class, () -> service.createArea("REEF", null, RiskLevel.LOW, SQUARE, false));
        assertEquals(1, db.countUnchecked("restricted_areas"));
    }

    @Test
    void theSecondOfTwoEditsOfTheSameVersionIsRejected() {
        int id = service.createArea("Reef", null, RiskLevel.LOW, SQUARE, false).getAreaId();
        RestrictedArea first = service.getArea(id);
        RestrictedArea second = service.getArea(id);
        first.setDescription("first");
        second.setDescription("second");

        service.update(first, false);

        assertThrows(ConcurrentUpdateException.class, () -> service.update(second, false));
        assertEquals("first", service.getArea(id).getDescription());
    }

    @Test
    void deletingAnAreaKeepsItsAlertsInTheHistory() {
        RestrictedArea reef = service.createArea("Reef", null, RiskLevel.HIGH, SQUARE, false);
        Vessel vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.CRITICAL, "Inside Reef", vessel);
        alert.setRestrictedArea(reef);
        int alertId = alerts.save(alert).getAlertId();

        service.delete(reef.getAreaId());

        assertEquals(0, db.countUnchecked("restricted_areas"));
        assertEquals(0, db.countUnchecked("restricted_area_points"), "the corners go with the area");
        Alert kept = alerts.findById(alertId).orElse(null);
        assertNotNull(kept, "the alert stays in the history");
        assertNull(kept.getRestrictedArea());
        assertEquals("Inside Reef", kept.getMessage());
    }

    @Test
    void everyChangeIsAnnouncedAsZoneChanged() {
        int id = service.createArea("Reef", null, RiskLevel.LOW, SQUARE, false).getAreaId();
        service.setActive(id, false, false);
        service.setActive(id, true, false);
        RestrictedArea edit = service.getArea(id);
        edit.setRiskLevel(RiskLevel.HIGH);
        service.update(edit, false);
        service.delete(id);

        assertEquals(5, events.size());
        assertTrue(events.stream().allMatch(e -> e.getType() == FleetEventType.ZONE_CHANGED));
        assertTrue(events.stream().allMatch(e -> e.getPayload() instanceof RestrictedArea a && a.getAreaId() == id));
    }
}
