package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.OverlappingZoneException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The merge of overlapping restricted areas against the database: one transaction, audit, alerts, one event. */
@Tag("integration")
class RestrictedAreaMergeIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private final List<FleetEvent> events = new ArrayList<>();
    private HibernateAuditLogRepository auditLog;
    private HibernateAlertRepository alerts;
    private RestrictedAreaService service;
    private boolean failOnSave;

    private static List<GeoPoint> box(double south, double west, double north, double east) {
        return ZoneGeometryTest.box(south, west, north, east);
    }

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        events.clear();
        failOnSave = false;
        // Fails the save of the merged area on demand, after the overlapped areas were deleted in the same transaction.
        HibernateRestrictedAreaRepository areas = new HibernateRestrictedAreaRepository(db.sessionFactory()) {
            @Override
            public RestrictedArea save(RestrictedArea area) {
                if (failOnSave) {
                    throw new IllegalStateException("database down");
                }
                return super.save(area);
            }
        };
        auditLog = new HibernateAuditLogRepository(db.sessionFactory());
        alerts = new HibernateAlertRepository(db.sessionFactory());
        User admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        AuthService auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(events::add);
        service = new RestrictedAreaService(areas, new HibernateVesselRepository(db.sessionFactory()), auth, publisher,
                new AuditService(auditLog, auth), new HibernateUnitOfWork(db.sessionFactory()));
    }

    @Test
    void aMergeReplacesTheAreasByOneWithTheUnionTheAuditEntryAndOneEvent() {
        RestrictedArea reef = service.createArea("Reef", "Shallow reef", RiskLevel.HIGH, box(25, 55, 26, 56), false);
        events.clear();

        assertThrows(OverlappingZoneException.class,
                () -> service.createArea("Bank", "Sand bank", RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5), false));
        RestrictedArea merged = service.mergeArea(0, 0, "Bank", "Sand bank", RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5),
                "Reef", false);

        List<RestrictedArea> all = service.listAreas();
        assertEquals(1, all.size());
        RestrictedArea stored = all.get(0);
        assertEquals(merged.getAreaId(), stored.getAreaId());
        assertEquals("Reef", stored.getName());
        assertEquals(RiskLevel.HIGH, stored.getRiskLevel());
        assertEquals("Sand bank; Shallow reef", stored.getDescription());
        assertEquals(1.75, ZoneGeometry.area(stored.getVertices()), 1e-9);
        List<AuditLog> entries = auditLog.findByEntity(AuditEntityType.RESTRICTED_AREA, merged.getAreaId());
        assertEquals(1, entries.size());
        assertEquals(RestrictedAreaService.ACTION_MERGE, entries.get(0).getAction());
        assertEquals("merged " + reef.getAreaId(), entries.get(0).getOldValue());
        assertEquals(1, events.size(), "the voyages are re-checked once (FR-21)");
        assertEquals(FleetEventType.ZONE_CHANGED, events.get(0).getType());
    }

    @Test
    void theAlertsOfAMergedAreaStayInTheHistory() {
        RestrictedArea reef = service.createArea("Reef", null, RiskLevel.HIGH, box(25, 55, 26, 56), false);
        RestrictedArea bank = service.createArea("Bank", null, RiskLevel.LOW, box(27, 57, 28, 58), false);
        Vessel vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        Alert alert = new Alert(AlertType.VESSEL_IN_RESTRICTED_AREA, AlertSeverity.CRITICAL, "Inside Reef", vessel);
        alert.setRestrictedArea(reef);
        int alertId = alerts.save(alert).getAlertId();

        // Bank is edited to overlap Reef and keeps its id; Reef goes.
        service.mergeArea(bank.getAreaId(), bank.getVersion(), "Bank", null, RiskLevel.LOW, box(25.5, 55.5, 26.5, 56.5),
                "Reef", true);

        Alert kept = alerts.findById(alertId).orElse(null);
        assertNotNull(kept);
        assertNull(kept.getRestrictedArea(), "as when an area is deleted (FR-20)");
        assertEquals(List.of(bank.getAreaId()), service.listAreas().stream().map(RestrictedArea::getAreaId).toList());
    }

    @Test
    void aFailureInsideTheMergeRollsEverythingBackAndAnnouncesNothing() {
        RestrictedArea reef = service.createArea("Reef", null, RiskLevel.HIGH, box(25, 55, 26, 56), false);
        events.clear();
        failOnSave = true;

        assertThrows(RuntimeException.class, () -> service.mergeArea(0, 0, "Bank", null, RiskLevel.LOW,
                box(25.5, 55.5, 26.5, 56.5), "Reef", false));

        failOnSave = false;
        List<RestrictedArea> all = service.listAreas();
        assertEquals(List.of(reef.getAreaId()), all.stream().map(RestrictedArea::getAreaId).toList(),
                "the deleted area is back: the delete was rolled back");
        assertEquals(box(25, 55, 26, 56), all.get(0).getVertices());
        assertEquals(List.of(RestrictedAreaService.ACTION_CREATE),
                auditLog.findByEntity(AuditEntityType.RESTRICTED_AREA, reef.getAreaId()).stream()
                        .map(e -> e.getAction()).toList(), "only the creation of Reef is logged, no MERGE entry");
        assertTrue(events.isEmpty(), "nothing is announced, so nothing is re-checked");
    }
}
