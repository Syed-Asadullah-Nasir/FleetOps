package com.fleetops.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AccessControlTest {

    private static User user(Role role) {
        return new User("u", "h", "User", role);
    }

    @Test
    void anAllowedRolePassesAndTheUserIsReturned() {
        User admin = user(Role.ADMINISTRATOR);

        assertSame(admin, AccessControl.requireRole(admin, Role.ADMINISTRATOR));
        assertSame(admin, AccessControl.requireRole(admin, Role.DISPATCHER, Role.ADMINISTRATOR));
    }

    @Test
    void aRoleThatIsNotAllowedIsDeniedWithThePermittedRolesInTheMessage() {
        AccessDeniedException e = assertThrows(AccessDeniedException.class,
                () -> AccessControl.requireRole(user(Role.VESSEL_OPERATOR), Role.ADMINISTRATOR, Role.DISPATCHER));

        assertEquals("This action is only allowed for the role Administrator or Dispatcher.", e.getMessage());
    }

    @Test
    void everyRoleIsNamedInPlainWords() {
        assertTrue(assertThrows(AccessDeniedException.class,
                () -> AccessControl.requireRole(user(Role.ADMINISTRATOR), Role.DISPATCHER)).getMessage()
                .contains("Dispatcher"));
        assertTrue(assertThrows(AccessDeniedException.class,
                () -> AccessControl.requireRole(user(Role.ADMINISTRATOR), Role.VESSEL_OPERATOR)).getMessage()
                .contains("Vessel Operator"));
        assertTrue(assertThrows(AccessDeniedException.class,
                () -> AccessControl.requireRole(user(Role.DISPATCHER), Role.ADMINISTRATOR)).getMessage()
                .contains("Administrator"));
    }

    @Test
    void nobodyLoggedInIsAnAuthenticationProblemNotAPermissionProblem() {
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> AccessControl.requireRole(null, Role.ADMINISTRATOR));

        assertEquals("Please log in first.", e.getMessage());
        assertThrows(AuthenticationException.class, () -> AccessControl.requireLoggedIn(null));
    }

    @Test
    void requireLoggedInReturnsTheUser() {
        User dispatcher = user(Role.DISPATCHER);

        assertSame(dispatcher, AccessControl.requireLoggedIn(dispatcher));
    }

    @Test
    void atLeastOneAllowedRoleIsNeeded() {
        User admin = user(Role.ADMINISTRATOR);

        assertThrows(IllegalArgumentException.class, () -> AccessControl.requireRole(admin));
        assertThrows(IllegalArgumentException.class, () -> AccessControl.requireRole(admin, (Role[]) null));
    }
}
