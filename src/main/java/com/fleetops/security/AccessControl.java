package com.fleetops.security;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import java.util.Arrays;
import java.util.stream.Collectors;

/** Role checks for the service layer (NFR-11). */
public final class AccessControl {

    private AccessControl() {
    }

    /** Makes sure someone is logged in. */
    public static User requireLoggedIn(User user) {
        if (user == null) {
            throw new AuthenticationException("Please log in first.");
        }
        return user;
    }

    /** Makes sure the user is logged in and has one of the allowed roles. */
    public static User requireRole(User user, Role... allowed) {
        if (allowed == null || allowed.length == 0) {
            throw new IllegalArgumentException("At least one allowed role is needed");
        }
        requireLoggedIn(user);
        for (Role role : allowed) {
            if (user.hasRole(role)) {
                return user;
            }
        }
        String roles = Arrays.stream(allowed).map(AccessControl::describe).collect(Collectors.joining(" or "));
        throw new AccessDeniedException("This action is only allowed for the role " + roles + ".");
    }

    private static String describe(Role role) {
        return switch (role) {
            case ADMINISTRATOR -> "Administrator";
            case DISPATCHER -> "Dispatcher";
            case VESSEL_OPERATOR -> "Vessel Operator";
        };
    }
}
