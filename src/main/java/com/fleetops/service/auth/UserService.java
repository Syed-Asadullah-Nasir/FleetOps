package com.fleetops.service.auth;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.UserRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Manages user accounts (FR-03, FR-04, FR-84). Only the logged-in Administrator may use it; every
 * method checks the role itself, so the rule holds even if a screen shows a button it should not
 * (NFR-11).
 *
 * <p>Passwords are hashed before they are stored (NFR-10). Every change to an account (create, update,
 * role change, deactivate, activate) is written to the audit log with the Administrator and the time
 * (NFR-13), in the same transaction as the change (NFR-07). A password, plain or hashed, is never
 * written to the audit log.
 */
public class UserService {

    /** Longest allowed user name; the same as the database column. */
    public static final int MAX_USERNAME_LENGTH = 50;

    /** Longest allowed full name; the same as the database column. */
    public static final int MAX_FULL_NAME_LENGTH = 100;

    /** Audit action for a new account. */
    static final String ACTION_CREATE = "CREATE";

    /** Audit action for a changed user name or full name. */
    static final String ACTION_UPDATE = "UPDATE";

    /** Audit action for a changed role. */
    static final String ACTION_ROLE_CHANGE = "ROLE_CHANGE";

    /** Audit action for a deactivated account. */
    static final String ACTION_DEACTIVATE = "DEACTIVATE";

    /** Audit action for an activated account. */
    static final String ACTION_ACTIVATE = "ACTIVATE";

    /** Audit action of a password set by the Administrator; the entry never contains the password. */
    static final String ACTION_PASSWORD_SET = "PASSWORD_SET";

    private static final String STATE_ACTIVE = "ACTIVE";
    private static final String STATE_INACTIVE = "INACTIVE";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AuthService auth;
    private final AuditService audit;
    private final UnitOfWork work;

    /**
     * Creates the service.
     *
     * @param users where accounts are stored
     * @param hasher hashes new passwords
     * @param auth tells who is logged in
     * @param audit records the account changes (NFR-13)
     * @param work saves an account change and its audit entry in one transaction (NFR-07)
     */
    public UserService(UserRepository users, PasswordHasher hasher, AuthService auth, AuditService audit,
            UnitOfWork work) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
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
        User actor = requireAdministrator();
        Objects.requireNonNull(user, "user");
        String username = requireText(user.getUsername(), "username", "A user name", MAX_USERNAME_LENGTH);
        String fullName = requireText(user.getFullName(), "fullName", "A full name", MAX_FULL_NAME_LENGTH);
        if (user.getRole() == null) {
            throw new ValidationException("role", "Please choose a role.");
        }
        AccountRules.requirePassword(password);
        requireFreeUsername(username, 0);
        String passwordHash = hasher.hash(password);
        return work.inTransaction(() -> {
            User saved = users.save(new User(username, passwordHash, fullName, user.getRole()));
            audit.record(actor, AuditEntityType.USER, saved.getUserId(), ACTION_CREATE, null, saved.getRole().name());
            return saved;
        });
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
        User actor = requireAdministrator();
        String newUsername = requireText(username, "username", "A user name", MAX_USERNAME_LENGTH);
        String newFullName = requireText(fullName, "fullName", "A full name", MAX_FULL_NAME_LENGTH);
        User target = load(userId);
        requireFreeUsername(newUsername, userId);
        String before = describe(target);
        target.setUsername(newUsername);
        target.setFullName(newFullName);
        String after = describe(target);
        return work.inTransaction(() -> {
            User saved = users.save(target);
            if (!before.equals(after)) {
                audit.record(actor, AuditEntityType.USER, userId, ACTION_UPDATE, before, after);
            }
            return saved;
        });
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
        Role before = target.getRole();
        target.setRole(role);
        work.inTransaction(() -> {
            users.save(target);
            audit.record(actor, AuditEntityType.USER, userId, ACTION_ROLE_CHANGE, before.name(), role.name());
            return null;
        });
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
        work.inTransaction(() -> {
            users.save(target);
            audit.record(actor, AuditEntityType.USER, userId, ACTION_DEACTIVATE, STATE_ACTIVE, STATE_INACTIVE);
            return null;
        });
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
        User actor = requireAdministrator();
        User target = load(userId);
        if (target.isActive()) {
            return;
        }
        target.setActive(true);
        work.inTransaction(() -> {
            users.save(target);
            audit.record(actor, AuditEntityType.USER, userId, ACTION_ACTIVATE, STATE_INACTIVE, STATE_ACTIVE);
            return null;
        });
    }

    /**
     * Sets a new password for an account (FR-04: editing an account), for example when its owner forgot it. The
     * same rule and the same salted hashing as for a new account apply (NFR-10); the password is stored only as its
     * hash. A blocked account is unblocked (the failed attempts start again, NFR-27), so its owner can log in with
     * the new password. The audit entry records who set it, for which account and when, never the password.
     *
     * @param userId the id of the account
     * @param password the new password
     * @param confirmation the same password again
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator (NFR-11)
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws ValidationException if the account does not exist, the password is missing or blank, or the two
     *         passwords differ
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the account meanwhile
     */
    public void setPassword(int userId, String password, String confirmation) {
        User actor = requireAdministrator();
        User target = load(userId);
        AccountRules.requirePassword(password);
        if (!password.equals(confirmation)) {
            throw new ValidationException("confirmation", "The two passwords are not the same.");
        }
        target.setPasswordHash(hasher.hash(password));
        target.setFailedAttempts(0);
        target.setLockedUntil(null);
        work.inTransaction(() -> {
            users.save(target);
            audit.record(actor, AuditEntityType.USER, userId, ACTION_PASSWORD_SET, null, null);
            return null;
        });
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

    private static String describe(User user) {
        return user.getUsername() + " (" + user.getFullName() + ")";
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
        return AccountRules.requireText(value, field, label, maxLength);
    }

    private static boolean isActiveAdministrator(User user) {
        return user.isActive() && user.hasRole(Role.ADMINISTRATOR);
    }

    private long activeAdministrators() {
        return users.findAll().stream().filter(UserService::isActiveAdministrator).count();
    }
}
