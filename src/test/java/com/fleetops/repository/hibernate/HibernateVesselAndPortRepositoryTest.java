package com.fleetops.repository.hibernate;

import static com.fleetops.repository.TestData.point;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class HibernateVesselAndPortRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateVesselRepository vessels;
    private HibernatePortRepository ports;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        vessels = new HibernateVesselRepository(db.sessionFactory());
        ports = new HibernatePortRepository(db.sessionFactory());
    }

    @Test
    void findByOperatorReturnsTheLinkedVessel() {
        User op1 = TestData.saveUser(db.sessionFactory(), "op1", Role.VESSEL_OPERATOR);
        User op2 = TestData.saveUser(db.sessionFactory(), "op2", Role.VESSEL_OPERATOR);
        Vessel a = TestData.saveVessel(db.sessionFactory(), "Aurora");
        TestData.saveVessel(db.sessionFactory(), "Borealis");
        a.setOperator(op1);
        vessels.save(a);

        Vessel found = vessels.findByOperator(op1.getUserId());

        assertEquals("Aurora", found.getName());
        assertEquals("op1", found.getOperator().getUsername());
        assertNull(vessels.findByOperator(op2.getUserId()), "an operator without a vessel");
        assertNull(vessels.findByOperator(999));
    }

    @Test
    void vesselKeepsFuelPositionAndStatusAcrossUpdates() {
        Vessel v = TestData.saveVessel(db.sessionFactory(), "Aurora");

        v.consumeFuel(12.5);
        v.moveTo(point(26.5, 56.25));
        vessels.save(v);

        Vessel loaded = vessels.findById(v.getVesselId()).orElseThrow();
        assertEquals(287.5, loaded.getFuelCurrentT(), 1e-9);
        assertEquals(point(26.5, 56.25), loaded.getPosition());
        assertEquals(1, loaded.getVersion());
    }

    @Test
    void theTimeOfTheLastPositionChangeIsStored() {
        Vessel v = TestData.saveVessel(db.sessionFactory(), "Aurora");
        assertNull(vessels.findById(v.getVesselId()).orElseThrow().getPositionUpdatedAt(), "NULL until it moves");
        java.time.LocalDateTime at = java.time.LocalDateTime.of(2026, 12, 1, 9, 30, 15);

        v.moveTo(point(26.5, 56.25), at);
        vessels.save(v);

        assertEquals(at, vessels.findById(v.getVesselId()).orElseThrow().getPositionUpdatedAt());
    }

    @Test
    void findByNameReturnsThePortOrNull() {
        TestData.savePort(db.sessionFactory(), "Dubai");
        TestData.savePort(db.sessionFactory(), "Muscat");

        Port found = ports.findByName("Muscat");

        assertEquals("Muscat", found.getName());
        assertEquals(point(25.27, 55.30), found.getLocation());
        assertNull(ports.findByName("Atlantis"));
    }

    @Test
    void portNamesAreUnique() {
        TestData.savePort(db.sessionFactory(), "Dubai");

        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> TestData.savePort(db.sessionFactory(), "Dubai"));
        assertEquals(1, ports.findAll().size());
    }

    @Test
    void findByCodeReturnsTheVesselOrPortWithThatIdOrNull() {
        TestData.saveVessel(db.sessionFactory(), "Aurora");
        TestData.saveVessel(db.sessionFactory(), "Borealis");
        TestData.savePort(db.sessionFactory(), "Dubai");

        assertEquals("Borealis", vessels.findByCode("V-Borealis").getName());
        assertEquals("Dubai", ports.findByCode("P-Dubai").getName());
        assertNull(vessels.findByCode("MV-99"));
        assertNull(ports.findByCode("XXX-1"));
    }

    @Test
    void aConflictingNavigableAreaSaveIsReportedAsAConcurrentUpdate() {
        ports.saveNavigableArea(new NavigableArea("Gulf", List.of(point(24, 51), point(24, 57), point(27, 57))));
        NavigableArea first = ports.getNavigableArea();
        NavigableArea second = ports.getNavigableArea();
        first.setName("First edit");
        ports.saveNavigableArea(first);
        second.setName("Second edit");

        com.fleetops.exception.ConcurrentUpdateException e = org.junit.jupiter.api.Assertions.assertThrows(
                com.fleetops.exception.ConcurrentUpdateException.class, () -> ports.saveNavigableArea(second));

        assertEquals("navigable area", e.getEntityName());
        assertEquals("First edit", ports.getNavigableArea().getName());
    }

    @Test
    void thereIsNoNavigableAreaUntilOneIsSaved() {
        assertNull(ports.getNavigableArea());
    }

    @Test
    void saveNavigableAreaInsertsThenUpdates() {
        NavigableArea water = new NavigableArea("Gulf", List.of(point(24, 51), point(24, 57), point(27, 57)));

        NavigableArea saved = ports.saveNavigableArea(water);
        assertNotEquals(0, saved.getAreaId());
        assertEquals(0, saved.getVersion());

        NavigableArea loaded = ports.getNavigableArea();
        assertEquals("Gulf", loaded.getName());
        assertEquals(3, loaded.getVertices().size());
        assertTrue(loaded.contains(point(25, 54)));

        loaded.setVertices(List.of(point(24, 51), point(24, 58), point(28, 58), point(28, 51)));
        NavigableArea updated = ports.saveNavigableArea(loaded);

        assertEquals(1, updated.getVersion());
        assertEquals(1, db.countUnchecked("navigable_area"));
        NavigableArea reloaded = ports.getNavigableArea();
        assertEquals(4, reloaded.getVertices().size());
        assertNotNull(reloaded.getUpdatedAt());
    }
}
