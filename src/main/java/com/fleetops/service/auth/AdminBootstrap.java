package com.fleetops.service.auth;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.UserRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates the first Administrator when the system has no account at all (FR-03).
 *
 * <p>Without any account nobody can log in, and only an Administrator can create accounts, so the
 * first one has to be made before the login. The person who starts FleetOps for the first time
 * chooses the user name and the password; there is no default password anywhere in the program.
 * The password follows the same rules as every other new account (see {@link AccountRules}), is
 * stored only as a salted hash (NFR-10), and is never logged. The account and its audit entry are
 * saved in one transaction (NFR-07, NFR-13); the new Administrator is the user of that entry.
 *
 * <p>This is not a login, so it needs no permission. It refuses to do anything once an account exists.
 */
public class AdminBootstrap {

    /** The full name given to the first Administrator. */
    public static final String FULL_NAME = "Administrator";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AuditService audit;
    private final UnitOfWork work;

    /**
     * Creates the service.
     *
     * @param users where accounts are stored
     * @param hasher hashes the new password
     * @param audit records the creation of the account (NFR-13)
     * @param work saves the account and its audit entry in one transaction (NFR-07)
     */
    public AdminBootstrap(UserRepository users, PasswordHasher hasher, AuditService audit, UnitOfWork work) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
    }

    /**
     * Tells whether the first Administrator still has to be created.
     *
     * @return {@code true} if there is no account at all
     */
    public boolean isNeeded() {
        return users.findAll().isEmpty();
    }

    /**
     * Creates the first Administrator. Nothing is created if an account already exists.
     *
     * @param username the user name of the new account
     * @param password the chosen password; it is stored only as a salted hash
     * @param confirmation the password typed a second time; it must be the same
     * @return the new account, or empty if an account already existed and nothing was done
     * @throws ValidationException if the user name or the password is missing or too long or empty, or the
     *         two passwords differ
     */
    public Optional<User> createFirstAdministrator(String username, String password, String confirmation) {
        String name = AccountRules.requireText(username, "username", "A user name", UserService.MAX_USERNAME_LENGTH);
        AccountRules.requirePassword(password);
        if (!password.equals(confirmation)) {
            throw new ValidationException("confirmation", "The two passwords are not the same.");
        }
        String passwordHash = hasher.hash(password);
        return work.inTransaction(() -> {
            if (!isNeeded()) {
                return Optional.empty();
            }
            User saved = users.save(new User(name, passwordHash, FULL_NAME, Role.ADMINISTRATOR));
            audit.record(saved, AuditEntityType.USER, saved.getUserId(), UserService.ACTION_CREATE, null,
                    Role.ADMINISTRATOR.name());
            return Optional.of(saved);
        });
    }
}
