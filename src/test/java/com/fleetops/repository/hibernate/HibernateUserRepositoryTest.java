package com.fleetops.repository.hibernate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class HibernateUserRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateUserRepository users;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        users = new HibernateUserRepository(db.sessionFactory());
    }

    @Test
    void findByUsernameReturnsTheMatchingAccount() {
        users.save(new User("dina", "h1", "Dina Dispatcher", Role.DISPATCHER));
        User admin = users.save(new User("ada", "h2", "Ada Admin", Role.ADMINISTRATOR));

        User found = users.findByUsername("ada");

        assertEquals(admin.getUserId(), found.getUserId());
        assertEquals(Role.ADMINISTRATOR, found.getRole());
        assertEquals("h2", found.getPasswordHash());
    }

    @Test
    void findByUsernameReturnsNullWhenThereIsNoSuchAccount() {
        users.save(new User("dina", "h1", "Dina Dispatcher", Role.DISPATCHER));

        assertNull(users.findByUsername("nobody"));
    }

    @Test
    void findByUsernameKeepsAccountStateForTheLockout() {
        User u = users.save(new User("dina", "h1", "Dina Dispatcher", Role.DISPATCHER));
        u.setFailedAttempts(4);
        users.save(u);

        assertEquals(4, users.findByUsername("dina").getFailedAttempts());
    }
}
