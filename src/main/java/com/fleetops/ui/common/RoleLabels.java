package com.fleetops.ui.common;

import com.fleetops.domain.enums.Role;
import java.util.Objects;

/** The words the screens use for a role (FR-02), in one place so every window calls a role the same way. */
public final class RoleLabels {

    private RoleLabels() {
    }

    /** Returns the name of a role as people say it, for example "Vessel Operator". */
    public static String displayName(Role role) {
        return switch (Objects.requireNonNull(role, "role")) {
            case ADMINISTRATOR -> "Administrator";
            case DISPATCHER -> "Dispatcher";
            case VESSEL_OPERATOR -> "Vessel Operator";
        };
    }

    /** Returns the name of the main screen of a role, for example "Dispatcher Console". */
    public static String consoleName(Role role) {
        return displayName(role) + " Console";
    }

    /** Returns one sentence about what a role does in FleetOps, taken from the requirements. */
    public static String description(Role role) {
        return switch (Objects.requireNonNull(role, "role")) {
            case ADMINISTRATOR -> "Manage accounts, vessels and ports, import fleet data, draw restricted areas, "
                    + "set the system settings, and save snapshots and reports.";
            case DISPATCHER -> "Plan and monitor voyages, handle alerts, incidents and help requests, "
                    + "control the simulated clock and chat with the vessel operators.";
            case VESSEL_OPERATOR -> "See your assigned vessel and its voyage, update the voyage progress, "
                    + "report incidents, request assistance and chat with the dispatcher.";
        };
    }
}
