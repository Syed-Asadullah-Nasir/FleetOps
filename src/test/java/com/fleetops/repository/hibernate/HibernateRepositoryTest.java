package com.fleetops.repository.hibernate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.repository.TestDatabase;
import jakarta.persistence.OptimisticLockException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.StaleStateException;
import org.hibernate.Transaction;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tests the behaviour every Hibernate repository inherits, using {@link HibernateUserRepository}. */
@Tag("integration")
class HibernateRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private final SessionFactory sessionFactory = db.sessionFactory();
    private HibernateUserRepository users;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        users = new HibernateUserRepository(sessionFactory);
    }

    private static User newUser(String username) {
        return new User(username, "salt:hash", "Full " + username, Role.DISPATCHER);
    }

    @Test
    void savingANewObjectAssignsItsIdAndReturnsTheSameObject() {
        User u = newUser("dina");

        User saved = users.save(u);

        assertSame(u, saved);
        assertNotEquals(0, saved.getUserId());
        assertEquals(1, db.countUnchecked("users"));
    }

    @Test
    void savedObjectsCanBeFoundByIdWithAllTheirData() {
        User saved = users.save(newUser("dina"));

        Optional<User> found = users.findById(saved.getUserId());

        assertTrue(found.isPresent());
        assertEquals("dina", found.get().getUsername());
        assertEquals("Full dina", found.get().getFullName());
        assertEquals(Role.DISPATCHER, found.get().getRole());
        assertEquals(saved, found.get());
    }

    @Test
    void findByIdOfAnUnknownIdIsEmpty() {
        assertTrue(users.findById(999).isEmpty());
    }

    @Test
    void findAllReturnsEverything() {
        users.save(newUser("a"));
        users.save(newUser("b"));
        users.save(newUser("c"));

        List<User> all = users.findAll();

        assertEquals(3, all.size());
        assertEquals(List.of("a", "b", "c"), all.stream().map(User::getUsername).sorted().toList());
    }

    @Test
    void findAllOnAnEmptyTableIsEmpty() {
        assertTrue(users.findAll().isEmpty());
    }

    @Test
    void savingASavedObjectUpdatesItAndRaisesTheVersion() {
        User saved = users.save(newUser("dina"));
        assertEquals(0, saved.getVersion());

        saved.setFullName("Dina Dispatcher");
        User updated = users.save(saved);

        assertEquals(1, updated.getVersion());
        assertEquals(1, db.countUnchecked("users"));
        assertEquals("Dina Dispatcher", users.findById(saved.getUserId()).orElseThrow().getFullName());
    }

    @Test
    void updatingADetachedCopyWorksAndReturnsTheStoredObject() {
        User saved = users.save(newUser("dina"));
        User copy = users.findById(saved.getUserId()).orElseThrow();

        copy.setActive(false);
        User updated = users.save(copy);

        assertFalse(users.findById(saved.getUserId()).orElseThrow().isActive());
        assertEquals(saved.getUserId(), updated.getUserId());
    }

    @Test
    void theSecondOfTwoConcurrentUpdatesIsRejected() {
        User saved = users.save(newUser("dina"));
        User first = users.findById(saved.getUserId()).orElseThrow();
        User second = users.findById(saved.getUserId()).orElseThrow();

        first.setFullName("First");
        users.save(first);
        second.setFullName("Second");

        ConcurrentUpdateException e = assertThrows(ConcurrentUpdateException.class, () -> users.save(second));
        assertEquals("User", e.getEntityName());
        assertTrue(e.getMessage().contains("reload"), e.getMessage());
        assertTrue(e.getCause() instanceof OptimisticLockException || e.getCause() instanceof StaleStateException,
                String.valueOf(e.getCause()));
        assertEquals("First", users.findById(saved.getUserId()).orElseThrow().getFullName());
    }

    @Test
    void deleteRemovesTheObject() {
        User saved = users.save(newUser("dina"));

        users.delete(saved.getUserId());

        assertTrue(users.findById(saved.getUserId()).isEmpty());
        assertEquals(0, db.countUnchecked("users"));
    }

    @Test
    void deleteOfAnUnknownIdDoesNothing() {
        users.save(newUser("dina"));

        users.delete(999);

        assertEquals(1, db.countUnchecked("users"));
    }

    @Test
    void aFailedSaveRollsBackAndTheNextCallStillWorks() {
        users.save(newUser("same"));

        assertThrows(ConstraintViolationException.class, () -> users.save(newUser("same")));

        users.save(newUser("other"));
        assertEquals(2, db.countUnchecked("users"));
    }

    @Test
    void severalRepositoryCallsCommitTogetherInAnOuterTransaction() {
        Session session = sessionFactory.getCurrentSession();
        Transaction outer = session.beginTransaction();

        users.save(newUser("a"));
        users.save(newUser("b"));
        assertEquals(0, db.countUnchecked("users"), "nothing is committed before the outer commit");
        outer.commit();

        assertEquals(2, db.countUnchecked("users"));
    }

    @Test
    void severalRepositoryCallsRollBackTogetherInAnOuterTransaction() {
        Session session = sessionFactory.getCurrentSession();
        Transaction outer = session.beginTransaction();
        users.save(newUser("a"));
        users.save(newUser("b"));

        outer.rollback();

        assertEquals(0, db.countUnchecked("users"));
        assertNull(users.findByUsername("a"));
    }

    @Test
    void anErrorInsideAnOuterTransactionLeavesItOpenForTheCallerToRollBack() {
        Session session = sessionFactory.getCurrentSession();
        Transaction outer = session.beginTransaction();
        users.save(newUser("same"));

        assertThrows(RuntimeException.class, () -> users.save(newUser("same")));
        assertTrue(outer.isActive(), "the repository does not end a transaction it did not start");
        outer.rollback();

        assertEquals(0, db.countUnchecked("users"));
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> users.findById(null));
        assertThrows(NullPointerException.class, () -> users.save(null));
        assertThrows(NullPointerException.class, () -> users.delete(null));
        assertThrows(NullPointerException.class, () -> new HibernateUserRepository(null));
    }
}
