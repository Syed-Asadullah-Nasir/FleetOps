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

/** Creates the first Administrator when the system has no account at all (FR-03). */
public class AdminBootstrap {

    public static final String FULL_NAME = "Administrator";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AuditService audit;
    private final UnitOfWork work;

    /** Creates the service. */
    public AdminBootstrap(UserRepository users, PasswordHasher hasher, AuditService audit, UnitOfWork work) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
    }

    /** Tells whether the first Administrator still has to be created. */
    public boolean isNeeded() {
        return users.findAll().isEmpty();
    }

    /** Creates the first Administrator. */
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
