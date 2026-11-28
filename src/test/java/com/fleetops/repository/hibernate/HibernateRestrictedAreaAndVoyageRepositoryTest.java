package com.fleetops.repository.hibernate;

import static com.fleetops.repository.TestData.point;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class HibernateRestrictedAreaAndVoyageRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateRestrictedAreaRepository areas;
    private HibernateVoyageRepository voyages;
    private User admin;
    private Vessel vessel;
    private Port dubai;
    private Port muscat;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        areas = new HibernateRestrictedAreaRepository(db.sessionFactory());
        voyages = new HibernateVoyageRepository(db.sessionFactory());
        admin = TestData.saveUser(db.sessionFactory(), "admin", Role.ADMINISTRATOR);
        vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        dubai = TestData.savePort(db.sessionFactory(), "Dubai");
        muscat = TestData.savePort(db.sessionFactory(), "Muscat");
    }

    private RestrictedArea area(String name) {
        return new RestrictedArea(name, "test", RiskLevel.MEDIUM, admin,
                List.of(point(26, 56), point(26, 57), point(27, 57), point(27, 56)));
    }

    @Test
    void findActiveReturnsOnlyActiveAreasWithTheirShape() {
        areas.save(area("Active 1"));
        RestrictedArea off = areas.save(area("Inactive"));
        areas.save(area("Active 2"));
        off.deactivate();
        areas.save(off);

        List<RestrictedArea> active = areas.findActive();

        assertEquals(List.of("Active 1", "Active 2"), active.stream().map(RestrictedArea::getName).toList());
        assertEquals(4, active.get(0).getVertices().size());
        assertTrue(active.get(0).contains(point(26.5, 56.5)));
        assertEquals(RiskLevel.MEDIUM, active.get(0).getRiskLevel());
    }

    @Test
    void findActiveIsEmptyWhenAllAreasAreSwitchedOff() {
        RestrictedArea a = areas.save(area("Only"));
        a.deactivate();
        areas.save(a);

        assertTrue(areas.findActive().isEmpty());
    }

    @Test
    void anAreaCanBeEditedAndDeleted() {
        RestrictedArea a = areas.save(area("Zone"));

        a.setVertices(List.of(point(10, 50), point(10, 51), point(11, 51)));
        areas.save(a);
        assertEquals(3, areas.findById(a.getAreaId()).orElseThrow().getVertices().size());
        assertEquals(3, db.countUnchecked("restricted_area_points"));

        areas.delete(a.getAreaId());

        assertTrue(areas.findById(a.getAreaId()).isEmpty());
        assertEquals(0, db.countUnchecked("restricted_area_points"));
    }

    @Test
    void voyageComesBackWithRouteAndHistoryLoaded() {
        Voyage v = new Voyage(vessel, dubai, muscat, admin, java.time.LocalDateTime.of(2026, 11, 20, 8, 0));
        v.getRoute().add(new Waypoint(1, point(25, 56), false));
        v.getRoute().add(new Waypoint(2, point(24, 57), true));
        v.getHistory().add(new VoyageEvent(v, admin, VoyageEventType.CREATED, "planned"));
        voyages.save(v);

        Voyage loaded = voyages.findById(v.getVoyageId()).orElseThrow();

        // The session is closed here, so this only works if the collections were loaded.
        assertEquals(2, loaded.getRoute().size());
        assertTrue(loaded.getRoute().get(1).isExitLeg());
        assertEquals(1, loaded.getHistory().size());
        assertEquals("planned", loaded.getHistory().get(0).getNote());
    }

    @Test
    void findByVesselReturnsOnlyThatVesselsVoyagesOldestFirst() {
        Vessel other = TestData.saveVessel(db.sessionFactory(), "Borealis");
        Voyage first = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        TestData.saveVoyage(db.sessionFactory(), other, dubai, muscat, admin);
        Voyage second = TestData.saveVoyage(db.sessionFactory(), vessel, muscat, dubai, admin);

        List<Voyage> found = voyages.findByVessel(vessel.getVesselId());

        assertEquals(List.of(first.getVoyageId(), second.getVoyageId()),
                found.stream().map(Voyage::getVoyageId).toList());
        assertEquals(0, found.get(0).getHistory().size());
        assertTrue(voyages.findByVessel(999).isEmpty());
    }

    @Test
    void findActiveSkipsCompletedAndCancelledVoyages() {
        Voyage planned = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        Voyage inTransit = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        inTransit.setStatus(VoyageStatus.IN_TRANSIT);
        voyages.save(inTransit);
        Voyage held = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        held.hold();
        voyages.save(held);
        Voyage diverted = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        diverted.divert(List.of(new Waypoint(1, point(24, 57), false)));
        voyages.save(diverted);
        Voyage done = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        done.complete();
        voyages.save(done);
        Voyage cancelled = TestData.saveVoyage(db.sessionFactory(), vessel, dubai, muscat, admin);
        cancelled.setStatus(VoyageStatus.CANCELLED);
        voyages.save(cancelled);

        List<Voyage> active = voyages.findActive();

        assertEquals(List.of(planned.getVoyageId(), inTransit.getVoyageId(), held.getVoyageId(),
                diverted.getVoyageId()), active.stream().map(Voyage::getVoyageId).toList());
        assertFalse(active.stream().anyMatch(v -> v.getVoyageId() == done.getVoyageId()));
        assertEquals(1, active.get(3).getRoute().size());
    }

    @Test
    void divertingReplacesTheStoredRoute() {
        Voyage v = new Voyage(vessel, dubai, muscat, admin, java.time.LocalDateTime.of(2026, 11, 20, 8, 0));
        v.getRoute().add(new Waypoint(1, point(25, 56), false));
        v.getRoute().add(new Waypoint(2, point(24, 57), false));
        v.getRoute().add(new Waypoint(3, point(23.7, 58.5), false));
        voyages.save(v);

        Voyage loaded = voyages.findById(v.getVoyageId()).orElseThrow();
        loaded.divert(List.of(new Waypoint(1, point(25, 56), false), new Waypoint(2, point(24.2, 57.2), false)));
        voyages.save(loaded);

        assertEquals(2, voyages.findById(v.getVoyageId()).orElseThrow().getRoute().size());
        assertEquals(2, db.countUnchecked("route_waypoints"));
    }
}
