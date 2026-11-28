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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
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
        assertThrows(NullPointerException.class, () -> unitOfWork.afterCommit(null));
    }

    // --- afterCommit ---------------------------------------------------------------------------------

    @Test
    void anAfterCommitActionRunsOnlyOnceTheDataIsCommitted() {
        java.util.List<Integer> seenByAction = new java.util.ArrayList<>();

        unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            unitOfWork.afterCommit(() -> seenByAction.add(db.countUnchecked("users")));
            assertTrue(seenByAction.isEmpty(), "not run inside the transaction");
            return null;
        });

        assertEquals(java.util.List.of(1), seenByAction, "ran once, and the row was already committed");
    }

    @Test
    void anAfterCommitActionIsDroppedOnRollback() {
        java.util.List<String> ran = new java.util.ArrayList<>();

        assertThrows(IllegalStateException.class, () -> unitOfWork.inTransaction(() -> {
            unitOfWork.afterCommit(() -> ran.add("should not run"));
            throw new IllegalStateException("rollback");
        }));
        unitOfWork.inTransaction(() -> users.save(user("b")));

        assertTrue(ran.isEmpty(), "dropped, and not run by the next unit of work either");
    }

    @Test
    void anActionFromAnInnerUnitOfWorkWaitsForTheOuterCommit() {
        java.util.List<String> order = new java.util.ArrayList<>();

        unitOfWork.inTransaction(() -> {
            new HibernateUnitOfWork(db.sessionFactory()).inTransaction(() -> {
                unitOfWork.afterCommit(() -> order.add("inner action"));
                return null;
            });
            order.add("outer work ends");
            return null;
        });

        assertEquals(java.util.List.of("outer work ends", "inner action"), order);
    }

    @Test
    void actionsRunInOrderAndAFailingOneDoesNotStopTheOthersOrUndoTheCommit() {
        java.util.List<String> order = new java.util.ArrayList<>();

        unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            unitOfWork.afterCommit(() -> order.add("first"));
            unitOfWork.afterCommit(() -> {
                throw new IllegalStateException("listener failed");
            });
            unitOfWork.afterCommit(() -> order.add("third"));
            return null;
        });

        assertEquals(java.util.List.of("first", "third"), order);
        assertEquals(1, db.countUnchecked("users"));
    }

    @Test
    void anActionMayStartANewUnitOfWork() {
        unitOfWork.inTransaction(() -> {
            users.save(user("a"));
            unitOfWork.afterCommit(() -> unitOfWork.inTransaction(() -> users.save(user("b"))));
            return null;
        });

        assertEquals(2, db.countUnchecked("users"));
    }

    @Test
    void outsideAUnitOfWorkTheActionRunsAtOnce() {
        java.util.List<String> ran = new java.util.ArrayList<>();

        unitOfWork.afterCommit(() -> ran.add("now"));

        assertEquals(java.util.List.of("now"), ran);
    }
}
