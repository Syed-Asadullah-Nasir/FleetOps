package com.fleetops.security;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Role checks for the service layer (NFR-11). Every service method that only some roles may use
 * starts with {@link #requireRole(User, Role...)}, so a permission is enforced even if the user
 * interface shows a button it should have hidden.
 */
public final class AccessControl {

    private AccessControl() {
    }

    /**
     * Makes sure someone is logged in.
     *
     * @param user the current user, or {@code null} if nobody is logged in
     * @return the same user, for convenience
     * @throws AuthenticationException if {@code user} is {@code null}
     */
    public static User requireLoggedIn(User user) {
        if (user == null) {
            throw new AuthenticationException("Please log in first.");
        }
        return user;
    }

    /**
     * Makes sure the user is logged in and has one of the allowed roles.
     *
     * @param user the current user, or {@code null} if nobody is logged in
     * @param allowed the roles that may do the action, at least one
     * @return the same user, for convenience
     * @throws AuthenticationException if nobody is logged in
     * @throws AccessDeniedException if the user's role is not one of {@code allowed}
     * @throws IllegalArgumentException if no role is given
     */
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
