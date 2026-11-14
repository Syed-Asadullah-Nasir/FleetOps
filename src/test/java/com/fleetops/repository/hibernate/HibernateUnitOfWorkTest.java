package com.fleetops.repository.hibernate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HibernateUnitOfWorkTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateUnitOfWork unitOfWork;
    private HibernateUserRepository users;
    private HibernatePortRepository ports;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        unitOfWork = new HibernateUnitOfWork(db.sessionFactory());
        users = new HibernateUserRepository(db.sessionFactory());
        ports = new HibernatePortRepository(db.sessionFactory());
    }

    private static User user(String name) {
        return new User(name, "h", name, Role.DISPATCHER);
    }

    @Test
    void changesToSeveralTablesAreCommittedTogether() {
        String result = unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            ports.save(new com.fleetops.domain.model.Port("P-1", "Port One", null, TestData.point(25, 55)));
            assertEquals(0, db.countUnchecked("users"), "not visible before the commit");
            return "done";
        });

        assertEquals("done", result);
        assertEquals(1, db.countUnchecked("users"));
        assertEquals(1, db.countUnchecked("ports"));
    }

    @Test
    void anErrorRollsBackEverythingAndIsPassedOn() {
        IllegalStateException failure = new IllegalStateException("stop");

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            ports.save(new com.fleetops.domain.model.Port("P-1", "Port One", null, TestData.point(25, 55)));
            throw failure;
        }));

        assertSame(failure, e);
        assertEquals(0, db.countUnchecked("users"));
        assertEquals(0, db.countUnchecked("ports"));
    }

    @Test
    void aDatabaseErrorInTheMiddleRollsBackTheEarlierChanges() {
        assertThrows(RuntimeException.class, () -> unitOfWork.inTransaction(() -> {
            users.save(user("same"));
            users.save(user("other"));
            users.save(user("same"));
            return null;
        }));

        assertEquals(0, db.countUnchecked("users"));
    }

    @Test
    void anInnerUnitOfWorkJoinsTheOuterOne() {
        assertThrows(IllegalStateException.class, () -> unitOfWork.inTransaction(() -> {
            unitOfWork.inTransaction(() -> users.save(user("inner")));
            throw new IllegalStateException("outer fails after the inner one finished");
        }));

        assertEquals(0, db.countUnchecked("users"), "the inner work was rolled back with the outer");
    }

    @Test
    void theNextUnitOfWorkStartsFresh() {
        assertThrows(IllegalStateException.class, () -> unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            throw new IllegalStateException("x");
        }));

        unitOfWork.inTransaction(() -> users.save(user("b")));

        assertEquals(1, db.countUnchecked("users"));
        assertTrue(users.findByUsername("b") != null);
    }

    @Test
    void argumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new HibernateUnitOfWork(null));
        assertThrows(NullPointerException.class, () -> unitOfWork.inTransaction(null));
    }
}
