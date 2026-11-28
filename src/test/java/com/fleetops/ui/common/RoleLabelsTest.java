package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.Role;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RoleLabelsTest {

    @Test
    void displayNamesAreReadableForEveryRole() {
        assertEquals("Administrator", RoleLabels.displayName(Role.ADMINISTRATOR));
        assertEquals("Dispatcher", RoleLabels.displayName(Role.DISPATCHER));
        assertEquals("Vessel Operator", RoleLabels.displayName(Role.VESSEL_OPERATOR));
    }

    @Test
    void consoleNamesAreUsedInTheWindowTitle() {
        assertEquals("Administrator Console", RoleLabels.consoleName(Role.ADMINISTRATOR));
        assertEquals("Dispatcher Console", RoleLabels.consoleName(Role.DISPATCHER));
        assertEquals("Vessel Operator Console", RoleLabels.consoleName(Role.VESSEL_OPERATOR));
    }

    @Test
    void everyRoleHasADescriptionAndTheyDiffer() {
        for (Role role : Role.values()) {
            assertFalse(RoleLabels.description(role).isBlank());
        }
        assertFalse(RoleLabels.description(Role.ADMINISTRATOR).equals(RoleLabels.description(Role.DISPATCHER)));
        assertFalse(RoleLabels.description(Role.DISPATCHER).equals(RoleLabels.description(Role.VESSEL_OPERATOR)));
    }

    @Test
    void nullRoleIsRejected() {
        assertThrows(NullPointerException.class, () -> RoleLabels.displayName(null));
        assertThrows(NullPointerException.class, () -> RoleLabels.description(null));
    }
}
