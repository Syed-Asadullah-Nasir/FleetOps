package com.fleetops.service.alert;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.security.AccessControl;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Raises, lists and handles alerts and manages the alert rules (FR-38 to FR-44, FR-81 to FR-83).
 *
 * <p>An alert is only raised if the rule of its type is enabled; its severity comes from that rule
 * (FR-40). No second alert is raised while an alert for the same condition (type, vessel, voyage and
 * restricted area) is still open or acknowledged (FR-44). Every new or changed alert is announced with a
 * {@link FleetEventType#ALERT_RAISED} event so that the dashboard and the map update without a reload
 * (FR-43).
 *
 * <p>Without a stored rule a type is enabled, with these defaults: critical for "no route", "vessel inside
 * restricted area" and "unanswered help request" (FR-26, FR-67, FR-82), warning for the others; an
 * approach distance of {@value #DEFAULT_APPROACH_NM} NM and a reminder after
 * {@value #DEFAULT_REMINDER_MINUTES} minutes.
 */
public class AlertService {

    /** Longest message or note; the same as the database columns. */
    public static final int MAX_TEXT_LENGTH = 255;

    /** Approach distance used when no rule is stored, in nautical miles. */
    public static final double DEFAULT_APPROACH_NM = 5.0;

    /** Largest approach distance an Administrator may set, in nautical miles. */
    public static final double MAX_APPROACH_NM = 500.0;

    /** Minutes after which an unanswered help request gets a reminder when no rule is stored (FR-82). */
    public static final double DEFAULT_REMINDER_MINUTES = 15.0;

    /** Largest reminder time an Administrator may set, in minutes (one day). */
    public static final double MAX_REMINDER_MINUTES = 1440.0;

    /** The note of an alert that the system resolved because its condition is gone (FR-81). */
    public static final String AUTO_RESOLVED = "auto-resolved";

    /** Types where every record (incident, help request) is its own condition (FR-47). */
    private static final Set<AlertType> PER_RECORD_TYPES = EnumSet.of(AlertType.INCIDENT, AlertType.HELP_REQUEST);

    /** Types that are critical unless a rule says otherwise. */
    private static final Set<AlertType> CRITICAL_BY_DEFAULT =
            EnumSet.of(AlertType.NO_ROUTE, AlertType.VESSEL_IN_RESTRICTED_AREA, AlertType.HELP_REQUEST_REMINDER);

    private final AlertRepository alerts;
    private final SettingsRepository settings;
    private final AssistanceRequestRepository requests;
    private final AuditService audit;
    private final UnitOfWork work;
    private final FleetEventPublisher events;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param alerts where alerts are stored
     * @param settings where the alert rules are stored
     * @param requests where help requests are stored, for the reminders (FR-82)
     * @param audit records alert actions (NFR-13)
     * @param work runs the duplicate check and the save in one transaction
     * @param events told about new and changed alerts
     * @param auth tells who is logged in
     */
    public AlertService(AlertRepository alerts, SettingsRepository settings, AssistanceRequestRepository requests,
            AuditService audit, UnitOfWork work, FleetEventPublisher events, AuthService auth) {
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Raises an alert (FR-38, FR-39). Any logged-in user's action may lead to an alert, for example an
     * operator's incident report, so only a login is needed.
     *
     * @param alert the new alert with type, message, vessel and, where they apply, voyage and restricted
     *        area; its severity is replaced by the severity of the rule
     * @return the saved alert, or empty if the rule of its type is disabled or an alert for the same
     *         condition is still open (FR-44)
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the type, message or vessel is missing
     */
    public Optional<Alert> raise(Alert alert) {
        return raiseWith(alert, null);
    }

    /**
     * Raises an alert that the SRS requires to be critical whatever its rule says, for example when a
     * vessel runs out of fuel (FR-78). The rule still decides whether alerts of the type are raised at all.
     * An open alert of the same type with another severity is a different condition, so an open warning
     * does not hide the critical alert (FR-44).
     *
     * @param alert the new alert with type, message, vessel and, where they apply, voyage and restricted area
     * @return the saved alert, or empty if the rule of its type is disabled or the same critical alert is
     *         still open
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the type, message or vessel is missing
     */
    public Optional<Alert> raiseCritical(Alert alert) {
        return raiseWith(alert, AlertSeverity.CRITICAL);
    }

    /** Raises with the rule's severity, or with {@code forced} if it is given; announced after the commit. */
    private Optional<Alert> raiseWith(Alert alert, AlertSeverity forced) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(alert, "alert");
        if (alert.getType() == null || alert.getVessel() == null || alert.getMessage() == null || alert.getMessage().isBlank()) {
            throw new IllegalArgumentException("An alert needs a type, a message and a vessel");
        }
        AlertRule rule = rule(alert.getType());
        if (!rule.isEnabled()) {
            return Optional.empty();
        }
        return work.inTransaction(() -> {
            alert.setSeverity(forced != null ? forced : rule.getSeverity());
            if (alerts.findByVessel(alert.getVessel().getVesselId()).stream().anyMatch(open -> sameCondition(open, alert))) {
                return Optional.<Alert>empty();
            }
            alert.setStatus(AlertStatus.OPEN);
            alert.setMessage(cut(alert.getMessage().trim()));
            Alert saved = alerts.save(alert);
            work.afterCommit(() -> announce(saved));
            return Optional.of(saved);
        });
    }

    /**
     * Acknowledges an open alert with an optional comment (FR-42). The Dispatcher and the time are kept on
     * the alert and in the audit log (NFR-13).
     *
     * @param alertId the alert
     * @param expectedVersion the version of the alert the Dispatcher saw; if it changed since, the action is
     *        rejected (FR-83)
     * @param comment an optional comment, at most {@value #MAX_TEXT_LENGTH} characters
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the alert does not exist or is not open, or the comment is too long
     * @throws ConcurrentUpdateException if someone else changed the alert meanwhile
     */
    public void acknowledge(int alertId, int expectedVersion, String comment) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String text = optionalComment(comment);
        work.inTransaction(() -> {
            Alert alert = load(alertId, expectedVersion);
            if (alert.getStatus() != AlertStatus.OPEN) {
                throw new ValidationException("status", "This alert is already " + describe(alert.getStatus())
                        + ". Please reload the list.");
            }
            alert.acknowledge(dispatcher);
            alert.setResolutionNote(appendNote(alert.getResolutionNote(), "Acknowledged", text));
            Alert result = alerts.save(alert);
            audit.record(dispatcher, AuditEntityType.ALERT, alertId, "ACKNOWLEDGE", AlertStatus.OPEN.name(),
                    AlertStatus.ACKNOWLEDGED.name());
            work.afterCommit(() -> announce(result));
            return result;
        });
    }

    /**
     * Resolves an open or acknowledged alert with an optional comment (FR-42). It stays in the history.
     * The Dispatcher and the time are kept on the alert and in the audit log (NFR-13).
     *
     * @param alertId the alert
     * @param expectedVersion the version of the alert the Dispatcher saw; if it changed since, the action is
     *        rejected (FR-83)
     * @param comment an optional comment, at most {@value #MAX_TEXT_LENGTH} characters
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the alert does not exist or is already resolved, or the comment is too
     *         long
     * @throws ConcurrentUpdateException if someone else changed the alert meanwhile
     */
    public void resolve(int alertId, int expectedVersion, String comment) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String text = optionalComment(comment);
        work.inTransaction(() -> {
            Alert alert = load(alertId, expectedVersion);
            AlertStatus before = alert.getStatus();
            if (before == AlertStatus.RESOLVED) {
                throw new ValidationException("status", "This alert is already resolved. Please reload the list.");
            }
            alert.resolve(dispatcher, appendNote(alert.getResolutionNote(), "Resolved", text));
            Alert result = alerts.save(alert);
            audit.record(dispatcher, AuditEntityType.ALERT, alertId, "RESOLVE", before.name(), AlertStatus.RESOLVED.name());
            work.afterCommit(() -> announce(result));
            return result;
        });
    }

    /**
     * Resolves the open alerts of a vessel whose condition no longer holds (FR-81). They get the note
     * {@value #AUTO_RESOLVED} and stay in the history. An alert that someone else changed at the same time
     * is skipped.
     *
     * @param vessel the vessel whose alerts are checked
     * @param noLongerHolds tells for an open alert whether its condition is gone
     * @return the alerts that were resolved
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<Alert> autoResolve(Vessel vessel, Predicate<Alert> noLongerHolds) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(vessel, "vessel");
        Objects.requireNonNull(noLongerHolds, "noLongerHolds");
        List<Alert> resolved = new ArrayList<>();
        for (Alert alert : alerts.findByVessel(vessel.getVesselId())) {
            if (alert.getStatus() == AlertStatus.RESOLVED || !noLongerHolds.test(alert)) {
                continue;
            }
            try {
                Alert saved = work.inTransaction(() -> {
                    alert.resolve(null, appendNote(alert.getResolutionNote(), null, AUTO_RESOLVED));
                    Alert result = alerts.save(alert);
                    work.afterCommit(() -> announce(result));
                    return result;
                });
                resolved.add(saved);
            } catch (ConcurrentUpdateException handledMeanwhile) {
                // someone else acknowledged or resolved it at the same time; their change stands
            }
        }
        return resolved;
    }

    /**
     * Acknowledges the open alerts of a vessel that belong to a record a Dispatcher has just answered or
     * taken up, for example the alert of an incident that became Acknowledged (FR-42). The Dispatcher and
     * the time are kept on the alert and in the audit log (NFR-13). Acknowledged and resolved alerts are left
     * as they are; an alert that someone else changed at the same time is skipped.
     *
     * @param dispatcher the Dispatcher who changed the record
     * @param vessel the vessel of the record
     * @param belongs tells for an alert whether it belongs to the record
     * @return the alerts that were acknowledged
     */
    List<Alert> acknowledgeFor(User dispatcher, Vessel vessel, Predicate<Alert> belongs) {
        return followRecord(vessel, a -> a.getStatus() == AlertStatus.OPEN && belongs.test(a), alert -> {
            alert.acknowledge(dispatcher);
            Alert result = alerts.save(alert);
            audit.record(dispatcher, AuditEntityType.ALERT, alert.getAlertId(), "ACKNOWLEDGE", AlertStatus.OPEN.name(),
                    AlertStatus.ACKNOWLEDGED.name());
            return result;
        });
    }

    /**
     * Resolves the open or acknowledged alerts of a vessel whose record a Dispatcher has just resolved, so
     * their condition no longer holds (FR-81). They get the note {@value #AUTO_RESOLVED}, stay in the history,
     * and the Dispatcher and the time are kept on the alert and in the audit log (NFR-13). An alert that
     * someone else changed at the same time is skipped.
     *
     * @param dispatcher the Dispatcher who resolved the record
     * @param vessel the vessel of the record
     * @param belongs tells for an alert whether it belongs to the record
     * @return the alerts that were resolved
     */
    List<Alert> resolveFor(User dispatcher, Vessel vessel, Predicate<Alert> belongs) {
        return followRecord(vessel, a -> a.getStatus() != AlertStatus.RESOLVED && belongs.test(a), alert -> {
            AlertStatus before = alert.getStatus();
            alert.resolve(dispatcher, appendNote(alert.getResolutionNote(), null, AUTO_RESOLVED));
            Alert result = alerts.save(alert);
            audit.record(dispatcher, AuditEntityType.ALERT, alert.getAlertId(), "RESOLVE", before.name(),
                    AlertStatus.RESOLVED.name());
            return result;
        });
    }

    /** Applies a change to each matching alert of a vessel in its own transaction; stale copies are skipped. */
    private List<Alert> followRecord(Vessel vessel, Predicate<Alert> matches, UnaryOperator<Alert> change) {
        Objects.requireNonNull(vessel, "vessel");
        List<Alert> changed = new ArrayList<>();
        for (Alert alert : alerts.findByVessel(vessel.getVesselId())) {
            if (!matches.test(alert)) {
                continue;
            }
            try {
                changed.add(work.inTransaction(() -> {
                    Alert result = change.apply(alert);
                    work.afterCommit(() -> announce(result));
                    return result;
                }));
            } catch (ConcurrentUpdateException handledMeanwhile) {
                // someone else acknowledged or resolved it at the same time; their change stands
            }
        }
        return changed;
    }

    /**
     * Raises a critical reminder for help requests that are still open (not yet acknowledged by a
     * Dispatcher) for longer than the configured time, default {@value #DEFAULT_REMINDER_MINUTES} minutes
     * (FR-82). There is at most one open reminder per vessel (FR-44). Reminders of vessels that no longer
     * have such a request are resolved automatically (FR-81). Meant to be called regularly, for example by
     * the simulated clock.
     *
     * @param now the current time
     * @return the reminders that were raised
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<Alert> remindUnansweredHelpRequests(LocalDateTime now) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(now, "now");
        LocalDateTime limit = now.minusSeconds(Math.round(reminderMinutes() * 60));
        List<AssistanceRequest> overdue = requests.findOpen().stream()
                .filter(r -> r.getStatus() == IncidentStatus.OPEN && r.getCreatedAt().isBefore(limit))
                .toList();
        List<Alert> raised = new ArrayList<>();
        for (AssistanceRequest request : overdue) {
            long waited = Duration.between(request.getCreatedAt(), now).toMinutes();
            Alert reminder = new Alert(AlertType.HELP_REQUEST_REMINDER, AlertSeverity.CRITICAL,
                    "Help request #" + request.getRequestId() + " from " + request.getVessel().getName()
                            + " has not been answered for " + waited + " minutes.", request.getVessel());
            raise(reminder).ifPresent(raised::add);
        }
        Set<Integer> stillWaiting = overdue.stream().map(r -> r.getVessel().getVesselId()).collect(Collectors.toSet());
        alerts.findOpen().stream()
                .filter(a -> a.getType() == AlertType.HELP_REQUEST_REMINDER && !stillWaiting.contains(a.getVessel().getVesselId()))
                .map(Alert::getVessel)
                .distinct()
                .forEach(vessel -> autoResolve(vessel, a -> a.getType() == AlertType.HELP_REQUEST_REMINDER));
        return raised;
    }

    /**
     * Lists alerts for the Dispatcher (FR-41), most severe first and then newest first. Without a status
     * filter only the active alerts (open or acknowledged) are listed; with the status Resolved the history
     * is listed.
     *
     * @param type only this type, or {@code null} for all
     * @param severity only this severity, or {@code null} for all
     * @param vesselId only alerts of this vessel, or {@code null} for all
     * @param status only this status, or {@code null} for the active alerts
     * @return the matching alerts
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public List<Alert> listAlerts(AlertType type, AlertSeverity severity, Integer vesselId, AlertStatus status) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        List<Alert> source = status == AlertStatus.RESOLVED ? alerts.findAll() : alerts.findOpen();
        return source.stream()
                .filter(a -> type == null || a.getType() == type)
                .filter(a -> severity == null || a.getSeverity() == severity)
                .filter(a -> vesselId == null || a.getVessel().getVesselId() == vesselId)
                .filter(a -> status == null ? a.getStatus() != AlertStatus.RESOLVED : a.getStatus() == status)
                .sorted(Comparator.comparing(Alert::getSeverity).reversed()
                        .thenComparing(Alert::getCreatedAt, Comparator.reverseOrder())
                        .thenComparing(Alert::getAlertId, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * Returns the rule of every alert type (FR-40); types without a stored rule show the defaults.
     *
     * @return one rule per type, in the order of {@link AlertType}
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public List<AlertRule> listRules() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return Arrays.stream(AlertType.values()).map(this::rule).toList();
    }

    /**
     * Changes the rule of an alert type (FR-40): whether it is raised, its severity and, for the types that
     * have one, its threshold. The threshold of "approaching restricted area" is the approach distance in
     * nautical miles; the threshold of "unanswered help request" is the waiting time in minutes (FR-82).
     * Other types have no threshold and a given value is ignored.
     *
     * @param type the alert type
     * @param enabled whether alerts of this type are raised
     * @param severity the severity of new alerts of this type
     * @param threshold the threshold, or {@code null} to keep the default
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the type or severity is missing or the threshold is out of range
     */
    public void updateRule(AlertType type, boolean enabled, AlertSeverity severity, Double threshold) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        if (type == null) {
            throw new ValidationException("type", "Please choose an alert type.");
        }
        if (severity == null) {
            throw new ValidationException("severity", "Please choose a severity.");
        }
        Double checked = checkThreshold(type, threshold);
        AlertRule rule = storedRule(type).orElseGet(() -> new AlertRule(type, null, true, severity, admin));
        rule.setEnabled(enabled);
        rule.setSeverity(severity);
        rule.setThreshold(checked);
        rule.setUpdatedBy(admin);
        settings.saveRule(rule);
    }

    /**
     * Returns the distance at which a vessel counts as approaching a restricted area (FR-40).
     *
     * @return the distance in nautical miles
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public double approachDistanceNm() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return rule(AlertType.APPROACHING_RESTRICTED_AREA).getThreshold();
    }

    /**
     * Returns how long a help request may stay unanswered before a reminder is raised (FR-82).
     *
     * @return the time in minutes
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public double reminderMinutes() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return rule(AlertType.HELP_REQUEST_REMINDER).getThreshold();
    }

    // --- shared steps --------------------------------------------------------------------------------

    private Alert load(int alertId, int expectedVersion) {
        Alert alert = alerts.findById(alertId)
                .orElseThrow(() -> new ValidationException("alertId", "The alert no longer exists. Please reload the list."));
        if (alert.getVersion() != expectedVersion) {
            throw new ConcurrentUpdateException("alert");
        }
        return alert;
    }

    private static String optionalComment(String comment) {
        if (comment == null || comment.isBlank()) {
            return null;
        }
        String text = comment.trim();
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new ValidationException("comment", "The comment can have at most " + MAX_TEXT_LENGTH + " characters.");
        }
        return text;
    }

    /** Adds a part to the note, for example "Acknowledged: on it; Resolved: tug arrived", cut to the column. */
    private static String appendNote(String existing, String label, String text) {
        if (text == null) {
            return existing;
        }
        String part = label == null ? text : label + ": " + text;
        return cut(existing == null || existing.isBlank() ? part : existing + "; " + part);
    }

    private static String describe(AlertStatus status) {
        return status.name().toLowerCase(Locale.ROOT);
    }

    /** The stored rule of a type, or the default rule; a stored rule without threshold gets the default one. */
    private AlertRule rule(AlertType type) {
        AlertRule rule = storedRule(type).orElseGet(() -> new AlertRule(type, null, true, defaultSeverity(type), null));
        if (rule.getThreshold() == null) {
            rule.setThreshold(defaultThreshold(type));
        }
        return rule;
    }

    private Optional<AlertRule> storedRule(AlertType type) {
        return settings.getRules().stream().filter(r -> r.getAlertType() == type).findFirst();
    }

    private static AlertSeverity defaultSeverity(AlertType type) {
        return CRITICAL_BY_DEFAULT.contains(type) ? AlertSeverity.CRITICAL : AlertSeverity.WARNING;
    }

    private static Double defaultThreshold(AlertType type) {
        return switch (type) {
            case APPROACHING_RESTRICTED_AREA -> DEFAULT_APPROACH_NM;
            case HELP_REQUEST_REMINDER -> DEFAULT_REMINDER_MINUTES;
            default -> null;
        };
    }

    /**
     * Checks the threshold of an alert rule against the allowed range of its type (FR-40, FR-89). It is
     * used for new rules and for rules in a restored settings snapshot, so both follow the same limits.
     *
     * @param type the alert type
     * @param threshold the threshold, or {@code null}
     * @return the threshold if it is allowed, or {@code null} if there is none or the type has no threshold
     * @throws ValidationException if the type has a threshold and the value is out of range
     */
    public static Double checkThreshold(AlertType type, Double threshold) {
        if (threshold == null) {
            return null;
        }
        return switch (type) {
            case APPROACHING_RESTRICTED_AREA -> range(threshold, 0, MAX_APPROACH_NM, "The approach distance", "NM");
            case HELP_REQUEST_REMINDER -> range(threshold, 1, MAX_REMINDER_MINUTES, "The reminder time", "minutes");
            default -> null;
        };
    }

    private static Double range(double value, double min, double max, String label, String unit) {
        boolean ok = !Double.isNaN(value) && value <= max && (min == 0 ? value > 0 : value >= min);
        if (!ok) {
            throw new ValidationException("threshold", label + " must be " + (min == 0 ? "greater than 0" : "at least " + min)
                    + " and at most " + max + " " + unit + ".");
        }
        return value;
    }

    /**
     * FR-44: an open or acknowledged alert of the same type and severity for the same vessel, voyage and
     * area. A critical alert is a different condition from a warning of the same type (FR-78). For
     * incidents and help requests each record is its own condition (FR-47), so the message, which names the
     * record number, must be the same too. The candidate's severity is already set when this is checked.
     */
    private static boolean sameCondition(Alert existing, Alert candidate) {
        return existing.getStatus() != AlertStatus.RESOLVED
                && existing.getType() == candidate.getType()
                && existing.getSeverity() == candidate.getSeverity()
                && voyageId(existing) == voyageId(candidate)
                && areaId(existing) == areaId(candidate)
                && (!PER_RECORD_TYPES.contains(candidate.getType())
                        || Objects.equals(existing.getMessage(), cut(candidate.getMessage().trim())));
    }

    private static int voyageId(Alert alert) {
        return alert.getVoyage() == null ? 0 : alert.getVoyage().getVoyageId();
    }

    private static int areaId(Alert alert) {
        return alert.getRestrictedArea() == null ? 0 : alert.getRestrictedArea().getAreaId();
    }

    private static String cut(String text) {
        return text == null || text.length() <= MAX_TEXT_LENGTH ? text : text.substring(0, MAX_TEXT_LENGTH);
    }

    private void announce(Alert alert) {
        events.publish(new FleetEvent(FleetEventType.ALERT_RAISED, alert));
    }
}
