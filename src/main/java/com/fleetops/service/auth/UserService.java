package com.fleetops.service.auth;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UserRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.security.PasswordHasher;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Manages user accounts (FR-03, FR-04, FR-84). Only the logged-in Administrator may use it; every
 * method checks the role itself, so the rule holds even if a screen shows a button it should not
 * (NFR-11).
 *
 * <p>Passwords are hashed before they are stored (NFR-10). Changes to accounts are not written to
 * the audit log yet; the audit hooks come with the audit service.
 */
public class UserService {

    /** Longest allowed user name; the same as the database column. */
    public static final int MAX_USERNAME_LENGTH = 50;

    /** Longest allowed full name; the same as the database column. */
    public static final int MAX_FULL_NAME_LENGTH = 100;

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param users where accounts are stored
     * @param hasher hashes new passwords
     * @param auth tells who is logged in
     */
    public UserService(UserRepository users, PasswordHasher hasher, AuthService auth) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Creates an active account with exactly one role (FR-03). Only the user name, full name and
     * role of {@code user} are used; the id, version and other fields are ignored. The class
     * catalog has no password parameter, but the plain password is needed once to make the hash.
     *
     * @param user the new account's user name, full name and role
     * @param password the initial password; it is stored only as a salted hash
     * @return the saved account
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws ValidationException if a field is missing or too long, or the user name is taken
     */
    public User createUser(User user, String password) {
        requireAdministrator();
        Objects.requireNonNull(user, "user");
        String username = requireText(user.getUsername(), "username", "A user name", MAX_USERNAME_LENGTH);
        String fullName = requireText(user.getFullName(), "fullName", "A full name", MAX_FULL_NAME_LENGTH);
        if (user.getRole() == null) {
            throw new ValidationException("role", "Please choose a role.");
        }
        if (password == null || password.isBlank()) {
            throw new ValidationException("password", "Please enter a password.");
        }
        requireFreeUsername(username, 0);
        return users.save(new User(username, hasher.hash(password), fullName, user.getRole()));
    }

    /**
     * Changes the user name and full name of an account (FR-04).
     *
     * @param userId the id of the account
     * @param username the new user name
     * @param fullName the new full name
     * @return the saved account
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the account does not exist, a field is missing or too long, or the
     *         user name belongs to another account
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the account meanwhile
     */
    public User updateUser(int userId, String username, String fullName) {
        requireAdministrator();
        String newUsername = requireText(username, "username", "A user name", MAX_USERNAME_LENGTH);
        String newFullName = requireText(fullName, "fullName", "A full name", MAX_FULL_NAME_LENGTH);
        User target = load(userId);
        requireFreeUsername(newUsername, userId);
        target.setUsername(newUsername);
        target.setFullName(newFullName);
        return users.save(target);
    }

    /**
     * Gives an account another role (FR-03, FR-04). Nothing happens if it already has that role.
     *
     * @param userId the id of the account
     * @param role the new role
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the account does not exist, no role is given, the Administrator
     *         changes their own role, or the last active Administrator would lose the role (FR-84)
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the account meanwhile
     */
    public void changeRole(int userId, Role role) {
        User actor = requireAdministrator();
        if (role == null) {
            throw new ValidationException("role", "Please choose a role.");
        }
        User target = load(userId);
        if (target.getUserId() == actor.getUserId()) {
            throw new ValidationException("role", "You cannot change your own role.");
        }
        if (target.getRole() == role) {
            return;
        }
        if (isActiveAdministrator(target) && activeAdministrators() <= 1) {
            throw new ValidationException("role", "At least one active Administrator must remain.");
        }
        target.setRole(role);
        users.save(target);
    }

    /**
     * Deactivates an account, so its owner can no longer log in (FR-04). Nothing happens if it is
     * already deactivated.
     *
     * @param userId the id of the account
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the account does not exist, the Administrator deactivates their own
     *         account, or it is the last active Administrator (FR-84)
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the account meanwhile
     */
    public void deactivate(int userId) {
        User actor = requireAdministrator();
        User target = load(userId);
        if (target.getUserId() == actor.getUserId()) {
            throw new ValidationException("active", "You cannot deactivate your own account.");
        }
        if (!target.isActive()) {
            return;
        }
        if (isActiveAdministrator(target) && activeAdministrators() <= 1) {
            throw new ValidationException("active", "At least one active Administrator must remain.");
        }
        target.setActive(false);
        users.save(target);
    }

    /**
     * Activates an account again, so its owner can log in (FR-04). Nothing happens if it is
     * already active.
     *
     * @param userId the id of the account
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the account does not exist
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the account meanwhile
     */
    public void activate(int userId) {
        requireAdministrator();
        User target = load(userId);
        if (target.isActive()) {
            return;
        }
        target.setActive(true);
        users.save(target);
    }

    /**
     * Returns all accounts for the Administrator screen (FR-04). The catalog has no list method,
     * but the screen cannot read the repository itself.
     *
     * @return the accounts ordered by user name
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public List<User> listUsers() {
        requireAdministrator();
        return users.findAll().stream()
                .sorted(Comparator.comparing(User::getUsername, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private User requireAdministrator() {
        return AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
    }

    private User load(int userId) {
        return users.findById(userId).orElseThrow(() -> new ValidationException("userId", "This user does not exist."));
    }

    private void requireFreeUsername(String username, int ownId) {
        User existing = users.findByUsername(username);
        if (existing != null && existing.getUserId() != ownId) {
            throw new ValidationException("username", "This user name is already taken.");
        }
    }

    private static String requireText(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field, label + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ValidationException(field, label + " can have at most " + maxLength + " characters.");
        }
        return trimmed;
    }

    private static boolean isActiveAdministrator(User user) {
        return user.isActive() && user.hasRole(Role.ADMINISTRATOR);
    }

    private long activeAdministrators() {
        return users.findAll().stream().filter(UserService::isActiveAdministrator).count();
    }
}
