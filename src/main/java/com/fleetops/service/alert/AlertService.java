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

/** Raises, lists and handles alerts and manages the alert rules (FR-38 to FR-44, FR-81 to FR-83). */
public class AlertService {

    public static final int MAX_TEXT_LENGTH = 255;
    public static final double DEFAULT_APPROACH_NM = 5.0;
    public static final double MAX_APPROACH_NM = 500.0;
    public static final double DEFAULT_REMINDER_MINUTES = 15.0;
    public static final double MAX_REMINDER_MINUTES = 1440.0;
    public static final String AUTO_RESOLVED = "auto-resolved";
    private static final Set<AlertType> PER_RECORD_TYPES = EnumSet.of(AlertType.INCIDENT, AlertType.HELP_REQUEST);

    private static final Set<AlertType> CRITICAL_BY_DEFAULT =
            EnumSet.of(AlertType.NO_ROUTE, AlertType.VESSEL_IN_RESTRICTED_AREA, AlertType.HELP_REQUEST_REMINDER);

    private final AlertRepository alerts;
    private final SettingsRepository settings;
    private final AssistanceRequestRepository requests;
    private final AuditService audit;
    private final UnitOfWork work;
    private final FleetEventPublisher events;
    private final AuthService auth;

    /** Creates the service. */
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

    /** Raises an alert (FR-38, FR-39). */
    public Optional<Alert> raise(Alert alert) {
        return raiseWith(alert, null);
    }

    /** Raises an alert that is always critical, whatever its rule says (FR-78). */
    public Optional<Alert> raiseCritical(Alert alert) {
        return raiseWith(alert, AlertSeverity.CRITICAL);
    }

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

    /** Acknowledges an open alert with an optional comment (FR-42). */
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

    /** Resolves an open or acknowledged alert with an optional comment (FR-42). */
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

    /** Resolves the open alerts of a vessel whose condition no longer holds (FR-81). */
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
                // Someone else changed the alert at the same time; their change stands.
            }
        }
        return resolved;
    }

    List<Alert> acknowledgeFor(User dispatcher, Vessel vessel, Predicate<Alert> belongs) {
        return followRecord(vessel, a -> a.getStatus() == AlertStatus.OPEN && belongs.test(a), alert -> {
            alert.acknowledge(dispatcher);
            Alert result = alerts.save(alert);
            audit.record(dispatcher, AuditEntityType.ALERT, alert.getAlertId(), "ACKNOWLEDGE", AlertStatus.OPEN.name(),
                    AlertStatus.ACKNOWLEDGED.name());
            return result;
        });
    }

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
                // Someone else changed the alert at the same time; their change stands.
            }
        }
        return changed;
    }

    /** Raises a critical reminder for help requests left open too long (FR-82). */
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

    /** Lists alerts for the Dispatcher (FR-41), most severe first and then newest first. */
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

    /** Returns the rule of every alert type (FR-40); types without a stored rule show the defaults. */
    public List<AlertRule> listRules() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return Arrays.stream(AlertType.values()).map(this::rule).toList();
    }

    /** Changes the rule of an alert type: enabled, severity and threshold (FR-40). */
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

    /** Returns the distance at which a vessel counts as approaching a restricted area (FR-40). */
    public double approachDistanceNm() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return rule(AlertType.APPROACHING_RESTRICTED_AREA).getThreshold();
    }

    /** Returns how long a help request may stay unanswered before a reminder is raised (FR-82). */
    public double reminderMinutes() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return rule(AlertType.HELP_REQUEST_REMINDER).getThreshold();
    }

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

    /** Checks the threshold of an alert rule against the allowed range of its type (FR-40, FR-89). */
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
