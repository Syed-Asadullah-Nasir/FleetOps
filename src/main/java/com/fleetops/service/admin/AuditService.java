package com.fleetops.service.admin;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.User;
import com.fleetops.repository.AuditLogRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.List;
import java.util.Objects;

/** Writes and reads the audit log (NFR-13). */
public class AuditService {

    public static final int MAX_ACTION_LENGTH = 40;
    public static final int MAX_VALUE_LENGTH = 60;
    public static final int MAX_LISTED = 1000;

    private final AuditLogRepository log;
    private final AuthService auth;

    /** Creates the service. */
    public AuditService(AuditLogRepository log, AuthService auth) {
        this.log = Objects.requireNonNull(log, "log");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /** Records an action without old and new values. */
    public void record(User user, AuditEntityType type, int id, String action) {
        record(user, type, id, action, null, null);
    }

    /** Records an action with the value before and after, for example a status change. */
    public void record(User user, AuditEntityType type, int id, String action, String oldValue, String newValue) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(action, "action");
        if (action.isBlank()) {
            throw new IllegalArgumentException("An audit entry needs an action");
        }
        log.save(new AuditLog(user, type, id, cut(action.trim(), MAX_ACTION_LENGTH),
                cut(oldValue, MAX_VALUE_LENGTH), cut(newValue, MAX_VALUE_LENGTH)));
    }

    /** Returns the audit entries of one record, oldest first. */
    public List<AuditLog> history(AuditEntityType type, int id) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return log.findByEntity(Objects.requireNonNull(type, "type"), id);
    }

    /** Returns the newest audit entries for the Audit Log tab (NFR-13), newest first. */
    public List<AuditLog> recent(AuditEntityType type, int limit) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        return log.findRecent(type, Math.min(limit, MAX_LISTED));
    }

    private static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }
}
