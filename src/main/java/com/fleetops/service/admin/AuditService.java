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

/**
 * Writes and reads the audit log (NFR-13): overrides, alert actions, incident status changes and account
 * changes, each with the user and the time.
 *
 * <p>{@code record} is called by other services as part of their own work, usually inside their
 * transaction, so it does not check a role itself; the calling service already did. Reading the history
 * is for the Administrator (NFR-11).
 */
public class AuditService {

    /** Longest action text; the same as the database column. */
    public static final int MAX_ACTION_LENGTH = 40;

    /** Longest old or new value; the same as the database columns. */
    public static final int MAX_VALUE_LENGTH = 60;

    /** The most entries the Audit Log tab can list at once. */
    public static final int MAX_LISTED = 1000;

    private final AuditLogRepository log;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param log where the audit entries are stored
     * @param auth tells who is logged in
     */
    public AuditService(AuditLogRepository log, AuthService auth) {
        this.log = Objects.requireNonNull(log, "log");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Records an action without old and new values.
     *
     * @param user the user who did it
     * @param type the kind of record that was changed
     * @param id the id of that record
     * @param action what was done, for example {@code OVERRIDE}; longer text is cut
     */
    public void record(User user, AuditEntityType type, int id, String action) {
        record(user, type, id, action, null, null);
    }

    /**
     * Records an action with the value before and after, for example a status change.
     *
     * @param user the user who did it
     * @param type the kind of record that was changed
     * @param id the id of that record
     * @param action what was done; longer text is cut to {@value #MAX_ACTION_LENGTH} characters
     * @param oldValue the value before, or {@code null}; longer text is cut to {@value #MAX_VALUE_LENGTH}
     * @param newValue the value after, or {@code null}; longer text is cut to {@value #MAX_VALUE_LENGTH}
     * @throws NullPointerException if the user, type or action is {@code null}
     * @throws IllegalArgumentException if the action is blank
     */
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

    /**
     * Returns the audit entries of one record, oldest first.
     *
     * @param type the kind of record
     * @param id the id of the record
     * @return the entries, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public List<AuditLog> history(AuditEntityType type, int id) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return log.findByEntity(Objects.requireNonNull(type, "type"), id);
    }

    /**
     * Returns the newest audit entries for the Audit Log tab (NFR-13), newest first. Nothing is changed; the log
     * stays append-only.
     *
     * @param type only entries about this kind of record, or {@code null} for every kind
     * @param limit how many entries at most, from 1 to {@link #MAX_LISTED}; a larger number is cut to the maximum
     * @return the entries, newest first, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws IllegalArgumentException if {@code limit} is less than 1
     */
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
