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

/** Manages user accounts (FR-03, FR-04, FR-84). */
public class UserService {

    public static final int MAX_USERNAME_LENGTH = 50;
    public static final int MAX_FULL_NAME_LENGTH = 100;
    static final String ACTION_CREATE = "CREATE";
    static final String ACTION_UPDATE = "UPDATE";
    static final String ACTION_ROLE_CHANGE = "ROLE_CHANGE";
    static final String ACTION_DEACTIVATE = "DEACTIVATE";
    static final String ACTION_ACTIVATE = "ACTIVATE";
    static final String ACTION_PASSWORD_SET = "PASSWORD_SET";

    private static final String STATE_ACTIVE = "ACTIVE";
    private static final String STATE_INACTIVE = "INACTIVE";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AuthService auth;
    private final AuditService audit;
    private final UnitOfWork work;

    /** Creates the service. */
    public UserService(UserRepository users, PasswordHasher hasher, AuthService auth, AuditService audit,
            UnitOfWork work) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
    }

    /** Creates an active account with exactly one role (FR-03). */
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

    /** Changes the user name and full name of an account (FR-04). */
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

    /** Gives an account another role (FR-03, FR-04). */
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

    /** Deactivates an account, so its owner can no longer log in (FR-04). */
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

    /** Activates an account again, so its owner can log in (FR-04). */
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

    /** Sets a new password for an account (FR-04: editing an account), for example when its owner forgot it. */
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

    /** Returns all accounts for the Administrator screen (FR-04). */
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
