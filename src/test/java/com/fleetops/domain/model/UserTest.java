package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UserTest {

    /** A fixed moment, so no test reads the real clock. */
    private static final LocalDateTime T = LocalDateTime.of(2026, 3, 2, 9, 0);

    private static User user() {
        return new User("dina", "salt:hash", "Dina Dispatcher", Role.DISPATCHER);
    }

    @Test
    void newAccountIsActiveAndNotLocked() {
        User u = user();

        assertTrue(u.isActive());
        assertFalse(u.isLocked(T));
        assertEquals(0, u.getFailedAttempts());
        assertNotNull(u.getCreatedAt());
        assertEquals("dina", u.getUsername());
        assertEquals("Dina Dispatcher", u.getFullName());
    }

    @Test
    void hasRoleMatchesOnlyTheOwnRole() {
        User u = user();

        assertTrue(u.hasRole(Role.DISPATCHER));
        assertFalse(u.hasRole(Role.ADMINISTRATOR));
        assertFalse(u.hasRole(Role.VESSEL_OPERATOR));
    }

    @Test
    void isLockedWhileLockedUntilIsInTheFuture() {
        User u = user();

        u.setLockedUntil(T.plusMinutes(5));

        assertTrue(u.isLocked(T));
        assertTrue(u.isLocked(T.plusMinutes(5).minusNanos(1)));
    }

    @Test
    void isNotLockedOnceLockedUntilHasPassed() {
        User u = user();

        u.setLockedUntil(T.plusMinutes(5));

        assertFalse(u.isLocked(T.plusMinutes(5)), "the block ends exactly at lockedUntil");
        assertFalse(u.isLocked(T.plusMinutes(6)));
    }

    @Test
    void equalsUsesTheSavedId() {
        User a = user();
        User b = user();
        assertNotEquals(a, b, "unsaved users are only equal to themselves");
        assertEquals(a, a);

        a.setUserId(7);
        b.setUserId(7);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());

        b.setUserId(8);
        assertNotEquals(a, b);
        assertNotEquals(a, null);
        assertNotEquals(a, "dina");
    }

    @Test
    void hashCodeDoesNotChangeWhenTheIdIsAssigned() {
        User u = user();
        int before = u.hashCode();

        u.setUserId(42);

        assertEquals(before, u.hashCode());
    }

    @Test
    void serializationKeepsTheDataButLeavesOutThePasswordHash() throws Exception {
        User u = user();
        u.setUserId(3);
        u.setFailedAttempts(2);
        u.setVersion(4);
        u.setLockedUntil(LocalDateTime.of(2030, 1, 1, 12, 0));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(u);
        }
        User copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (User) in.readObject();
        }

        assertNull(copy.getPasswordHash());
        assertFalse(new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1).contains("salt:hash"));
        assertEquals(3, copy.getUserId());
        assertEquals("dina", copy.getUsername());
        assertEquals("Dina Dispatcher", copy.getFullName());
        assertEquals(Role.DISPATCHER, copy.getRole());
        assertEquals(2, copy.getFailedAttempts());
        assertEquals(4, copy.getVersion());
        assertEquals(LocalDateTime.of(2030, 1, 1, 12, 0), copy.getLockedUntil());
        assertEquals(u.getCreatedAt(), copy.getCreatedAt());
        assertTrue(copy.isActive());
    }
}
