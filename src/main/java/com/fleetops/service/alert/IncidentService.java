package com.fleetops.service.alert;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.UserRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Incidents and help requests of the Vessel Operators and the Dispatchers' answers (FR-45 to FR-52).
 *
 * <p>A Vessel Operator reports incidents and sends help requests for the vessel their account is linked
 * to; the vessel is never taken from the input, so an operator can only act for the assigned vessel. The
 * vessel's position, the time and the vessel's active voyage are added automatically (FR-45). Each new
 * incident or help request is saved together with its alert for the dispatchers in one transaction
 * (FR-47, NFR-07). Dispatchers view the records, respond and change their status; every status change is
 * written to the audit log with old status, new status, user and time (FR-52, NFR-13).
 *
 * <p>After each change an {@link FleetEventType#INCIDENT_REPORTED} event is published. Its payload is the
 * {@link Incident} or the {@link AssistanceRequest} that was reported or changed. Each method checks the
 * role itself (NFR-11).
 */
public class IncidentService {

    /** Longest description or response text accepted. */
    public static final int MAX_TEXT_LENGTH = 2000;

    private final IncidentRepository incidents;
    private final AssistanceRequestRepository requests;
    private final VesselRepository vessels;
    private final VoyageRepository voyages;
    private final UserRepository users;
    private final AlertService alerts;
    private final AuditService audit;
    private final UnitOfWork work;
    private final FleetEventPublisher events;
    private final AuthService auth;
    /** Tells when a Dispatcher was last present before this login (FR-82); empty means every open request counts. */
    private final java.util.function.Supplier<java.util.Optional<LocalDateTime>> previousPresence;

    /**
     * Creates the service. Without a record of when a Dispatcher was last present, the login notice counts every
     * open help request.
     *
     * @param incidents where incidents are stored
     * @param requests where help requests are stored
     * @param vessels finds the vessel of an operator
     * @param voyages finds the active voyage of a vessel
     * @param users finds the Dispatcher a request is assigned to
     * @param alerts raises the alerts for new incidents and help requests, and resolves them
     * @param audit records status changes (FR-52)
     * @param work saves a record and its alert in one transaction (NFR-07)
     * @param events told about new and changed records
     * @param auth tells who is logged in
     */
    public IncidentService(IncidentRepository incidents, AssistanceRequestRepository requests, VesselRepository vessels,
            VoyageRepository voyages, UserRepository users, AlertService alerts, AuditService audit, UnitOfWork work,
            FleetEventPublisher events, AuthService auth) {
        this(incidents, requests, vessels, voyages, users, alerts, audit, work, events, auth,
                java.util.Optional::empty);
    }

    /**
     * Creates the service with the time a Dispatcher was last present, for the login notice (FR-82).
     *
     * @param incidents where incidents are stored
     * @param requests where help requests are stored
     * @param vessels finds the vessel of an operator
     * @param voyages finds the active voyage of a vessel
     * @param users finds the Dispatcher a request is assigned to
     * @param alerts raises the alerts for new incidents and help requests, and resolves them
     * @param audit records status changes (FR-52)
     * @param work saves a record and its alert in one transaction (NFR-07)
     * @param events told about new and changed records
     * @param auth tells who is logged in
     * @param previousPresence the latest time a Dispatcher was present before the current one logged in, or
     *        empty if there is none ({@code PresenceService::previousPresence})
     */
    public IncidentService(IncidentRepository incidents, AssistanceRequestRepository requests, VesselRepository vessels,
            VoyageRepository voyages, UserRepository users, AlertService alerts, AuditService audit, UnitOfWork work,
            FleetEventPublisher events, AuthService auth,
            java.util.function.Supplier<java.util.Optional<LocalDateTime>> previousPresence) {
        this.previousPresence = Objects.requireNonNull(previousPresence, "previousPresence");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.users = Objects.requireNonNull(users, "users");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Reports an incident for the Vessel Operator's vessel (FR-45). Only the type, severity and
     * description of {@code incident} are used; the vessel, its position, the time, the active voyage and the
     * reporter are added by the system. A new alert for the dispatchers is raised in the same transaction
     * (FR-47).
     *
     * @param incident the draft with type, severity and description
     * @return the saved incident
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if the type, severity or description is missing, the description is too
     *         long, or the account is not linked to a vessel or the vessel is retired (FR-85)
     */
    public Incident reportIncident(Incident incident) {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        Objects.requireNonNull(incident, "incident");
        if (incident.getIncidentType() == null) {
            throw new ValidationException("incidentType", "Please choose the incident type.");
        }
        if (incident.getSeverity() == null) {
            throw new ValidationException("severity", "Please choose the severity.");
        }
        String description = Texts.required(incident.getDescription(), "description", "The description", MAX_TEXT_LENGTH);
        Incident saved = work.inTransaction(() -> {
            Vessel vessel = ownVessel(operator);
            Voyage voyage = activeVoyage(vessel);
            Incident created = incidents.save(new Incident(vessel, voyage, operator, incident.getIncidentType(), description,
                    vessel.getPosition(), incident.getSeverity()));
            raiseAlert(AlertType.INCIDENT, incidentPrefix(created.getIncidentId()) + "from " + vessel.getName() + " ("
                    + created.getIncidentType() + ", " + created.getSeverity() + ")", vessel, voyage);
            return created;
        });
        publish(saved);
        return saved;
    }

    /**
     * Sends a help request for the Vessel Operator's vessel, optionally linked to an incident of that vessel
     * (FR-46). Only the assistance type and the incident of {@code request} are used. A new alert for the
     * dispatchers is raised in the same transaction (FR-47).
     *
     * @param request the draft with the assistance type and, optionally, the incident
     * @return the saved help request
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if the assistance type is missing, the incident does not exist or belongs
     *         to another vessel, or the account is not linked to a vessel or the vessel is retired (FR-85)
     */
    public AssistanceRequest requestAssistance(AssistanceRequest request) {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        Objects.requireNonNull(request, "request");
        if (request.getAssistanceType() == null) {
            throw new ValidationException("assistanceType", "Please choose the kind of help you need.");
        }
        AssistanceRequest saved = work.inTransaction(() -> {
            Vessel vessel = ownVessel(operator);
            Incident linked = request.getIncident() == null ? null : ownIncident(vessel, request.getIncident().getIncidentId());
            AssistanceRequest created = requests.save(new AssistanceRequest(vessel, linked, operator, request.getAssistanceType()));
            raiseAlert(AlertType.HELP_REQUEST, requestPrefix(created.getRequestId()) + "from " + vessel.getName() + " ("
                    + created.getAssistanceType() + ")", vessel, activeVoyage(vessel));
            return created;
        });
        publish(saved);
        return saved;
    }

    /**
     * Assigns a help request to a Dispatcher.
     *
     * @param requestId the help request
     * @param expectedVersion the version of the request the Dispatcher saw; if it changed since, the action is
     *        rejected (FR-83)
     * @param dispatcherId the id of an active Dispatcher account
     * @return the saved help request
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the request does not exist or is resolved, or the account is not an
     *         active Dispatcher
     * @throws ConcurrentUpdateException if someone else changed the request meanwhile
     */
    public AssistanceRequest assign(int requestId, int expectedVersion, int dispatcherId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        User assignee = users.findById(dispatcherId).filter(u -> u.isActive() && u.hasRole(Role.DISPATCHER))
                .orElseThrow(() -> new ValidationException("dispatcherId", "Please choose an active Dispatcher."));
        AssistanceRequest saved = work.inTransaction(() -> {
            AssistanceRequest request = loadRequest(requestId, expectedVersion);
            requireNotResolved(request.getStatus(), "help request");
            request.setAssignedTo(assignee);
            return requests.save(request);
        });
        publish(saved);
        return saved;
    }

    /**
     * Assigns a help request to the logged-in Dispatcher ("Assign to me"). Incidents have no assignee
     * (the {@code incidents} table has no such column), so only help requests can be assigned.
     *
     * @param requestId the help request
     * @param expectedVersion the version of the request the Dispatcher saw; if it changed since, the action is
     *        rejected (FR-83)
     * @return the saved help request
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the request does not exist or is resolved
     * @throws ConcurrentUpdateException if someone else changed the request meanwhile
     */
    public AssistanceRequest assignToMe(int requestId, int expectedVersion) {
        User me = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return assign(requestId, expectedVersion, me.getUserId());
    }

    /**
     * Counts the help requests that were created while no Dispatcher was logged in and that no Dispatcher has
     * answered yet (status Open), for the notice shown at Dispatcher login (FR-82). "While no Dispatcher was
     * logged in" means after the latest time a Dispatcher was present before this login (see
     * {@code PresenceService}); if no such time is known, every open help request counts.
     *
     * @return the number of help requests to highlight
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public int countWaitingHelpRequests() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        java.util.Optional<LocalDateTime> lastSeen = previousPresence.get();
        return (int) requests.findOpen().stream()
                .filter(r -> r.getStatus() == IncidentStatus.OPEN)
                .filter(r -> lastSeen.isEmpty() || r.getCreatedAt().isAfter(lastSeen.get()))
                .count();
    }

    /**
     * Answers an incident with a response text (FR-50). An open incident becomes Acknowledged, because it
     * has now been answered.
     *
     * @param incidentId the incident
     * @param expectedVersion the version the Dispatcher saw; if it changed since, the action is rejected (FR-83)
     * @param text the response, required
     * @return the saved incident
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the incident does not exist or is resolved, or the text is missing or too long
     * @throws ConcurrentUpdateException if someone else changed the incident meanwhile
     */
    public Incident respondToIncident(int incidentId, int expectedVersion, String text) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String response = Texts.required(text, "response", "The response", MAX_TEXT_LENGTH);
        Incident saved = work.inTransaction(() -> {
            Incident incident = loadIncident(incidentId, expectedVersion);
            requireNotResolved(incident.getStatus(), "incident");
            IncidentStatus before = incident.getStatus();
            incident.setResponse(response);
            if (before == IncidentStatus.OPEN) {
                incident.setStatus(IncidentStatus.ACKNOWLEDGED);
            }
            Incident result = incidents.save(incident);
            if (before == IncidentStatus.OPEN) {
                auditStatus(dispatcher, AuditEntityType.INCIDENT, incidentId, before, IncidentStatus.ACKNOWLEDGED);
            }
            return result;
        });
        followAlerts(dispatcher, saved);
        publish(saved);
        return saved;
    }

    /**
     * Answers a help request with a response text (FR-50). An open request becomes Acknowledged, because it
     * has now been answered; the reminder for unanswered requests (FR-82) then stops.
     *
     * @param requestId the help request
     * @param expectedVersion the version the Dispatcher saw; if it changed since, the action is rejected (FR-83)
     * @param text the response, required
     * @return the saved help request
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the request does not exist or is resolved, or the text is missing or too long
     * @throws ConcurrentUpdateException if someone else changed the request meanwhile
     */
    public AssistanceRequest respondToRequest(int requestId, int expectedVersion, String text) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String response = Texts.required(text, "response", "The response", MAX_TEXT_LENGTH);
        AssistanceRequest saved = work.inTransaction(() -> {
            AssistanceRequest request = loadRequest(requestId, expectedVersion);
            requireNotResolved(request.getStatus(), "help request");
            IncidentStatus before = request.getStatus();
            request.setResponse(response);
            if (before == IncidentStatus.OPEN) {
                request.setStatus(IncidentStatus.ACKNOWLEDGED);
            }
            AssistanceRequest result = requests.save(request);
            if (before == IncidentStatus.OPEN) {
                auditStatus(dispatcher, AuditEntityType.ASSISTANCE_REQUEST, requestId, before, IncidentStatus.ACKNOWLEDGED);
            }
            return result;
        });
        followAlerts(dispatcher, saved);
        publish(saved);
        return saved;
    }

    /**
     * Changes the status of an incident (FR-50). Any status can be chosen except the one it already has;
     * a resolved incident cannot be changed. Resolving also resolves its alert (FR-81). The change is written
     * to the audit log with old status, new status, user and time (FR-52).
     *
     * @param incidentId the incident
     * @param expectedVersion the version the Dispatcher saw; if it changed since, the action is rejected (FR-83)
     * @param status the new status
     * @return the saved incident
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the incident does not exist or is resolved, or the status is missing or
     *         unchanged
     * @throws ConcurrentUpdateException if someone else changed the incident meanwhile
     */
    public Incident updateIncidentStatus(int incidentId, int expectedVersion, IncidentStatus status) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        requireStatus(status);
        Incident saved = work.inTransaction(() -> {
            Incident incident = loadIncident(incidentId, expectedVersion);
            requireChange(incident.getStatus(), status, "incident");
            IncidentStatus before = incident.getStatus();
            incident.setStatus(status);
            if (status == IncidentStatus.RESOLVED) {
                incident.setResolvedAt(LocalDateTime.now());
            }
            Incident result = incidents.save(incident);
            auditStatus(dispatcher, AuditEntityType.INCIDENT, incidentId, before, status);
            return result;
        });
        followAlerts(dispatcher, saved);
        publish(saved);
        return saved;
    }

    /**
     * Changes the status of a help request (FR-50), under the same rules as
     * {@link #updateIncidentStatus(int, int, IncidentStatus)}.
     *
     * @param requestId the help request
     * @param expectedVersion the version the Dispatcher saw; if it changed since, the action is rejected (FR-83)
     * @param status the new status
     * @return the saved help request
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the request does not exist or is resolved, or the status is missing or
     *         unchanged
     * @throws ConcurrentUpdateException if someone else changed the request meanwhile
     */
    public AssistanceRequest updateRequestStatus(int requestId, int expectedVersion, IncidentStatus status) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        requireStatus(status);
        AssistanceRequest saved = work.inTransaction(() -> {
            AssistanceRequest request = loadRequest(requestId, expectedVersion);
            requireChange(request.getStatus(), status, "help request");
            IncidentStatus before = request.getStatus();
            request.setStatus(status);
            if (status == IncidentStatus.RESOLVED) {
                request.setClosedAt(LocalDateTime.now());
            }
            AssistanceRequest result = requests.save(request);
            auditStatus(dispatcher, AuditEntityType.ASSISTANCE_REQUEST, requestId, before, status);
            return result;
        });
        followAlerts(dispatcher, saved);
        publish(saved);
        return saved;
    }

    /**
     * Lists incidents for the Dispatcher, newest first, optionally filtered (FR-49).
     *
     * @param status only this status, or {@code null} for all
     * @param severity only this severity, or {@code null} for all
     * @param vesselId only incidents of this vessel, or {@code null} for all
     * @return the matching incidents, resolved ones included
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public List<Incident> listIncidents(IncidentStatus status, IncidentSeverity severity, Integer vesselId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return incidents.findAll().stream()
                .filter(i -> status == null || i.getStatus() == status)
                .filter(i -> severity == null || i.getSeverity() == severity)
                .filter(i -> vesselId == null || i.getVessel().getVesselId() == vesselId)
                .sorted(Comparator.comparing(Incident::getReportedAt).reversed().thenComparing(Incident::getIncidentId, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * Lists help requests for the Dispatcher, newest first, optionally filtered (FR-49). Help requests have
     * no severity, so they cannot be filtered by it.
     *
     * @param status only this status, or {@code null} for all
     * @param vesselId only requests of this vessel, or {@code null} for all
     * @return the matching help requests, resolved ones included
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public List<AssistanceRequest> listRequests(IncidentStatus status, Integer vesselId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return requests.findAll().stream()
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> vesselId == null || r.getVessel().getVesselId() == vesselId)
                .sorted(Comparator.comparing(AssistanceRequest::getCreatedAt).reversed()
                        .thenComparing(AssistanceRequest::getRequestId, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * Returns the incidents of the Vessel Operator's own vessel with their status and the Dispatchers'
     * responses (FR-51).
     *
     * @return the incidents, newest first
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if the account is not linked to a vessel or the vessel is retired (FR-85)
     */
    public List<Incident> myIncidents() {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        return incidents.findByVessel(ownVessel(operator).getVesselId());
    }

    /**
     * Returns the help requests of the Vessel Operator's own vessel with their status and the Dispatchers'
     * responses (FR-51).
     *
     * @return the help requests, newest first
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if the account is not linked to a vessel or the vessel is retired (FR-85)
     */
    public List<AssistanceRequest> myRequests() {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        return requests.findByVessel(ownVessel(operator).getVesselId());
    }

    // --- shared steps --------------------------------------------------------------------------------

    private Incident loadIncident(int incidentId, int expectedVersion) {
        Incident incident = incidents.findById(incidentId)
                .orElseThrow(() -> new ValidationException("incidentId", "The incident no longer exists. Please reload the list."));
        if (incident.getVersion() != expectedVersion) {
            throw new ConcurrentUpdateException("incident");
        }
        return incident;
    }

    private AssistanceRequest loadRequest(int requestId, int expectedVersion) {
        AssistanceRequest request = requests.findById(requestId)
                .orElseThrow(() -> new ValidationException("requestId", "The help request no longer exists. Please reload the list."));
        if (request.getVersion() != expectedVersion) {
            throw new ConcurrentUpdateException("help request");
        }
        return request;
    }

    private static void requireStatus(IncidentStatus status) {
        if (status == null) {
            throw new ValidationException("status", "Please choose a status.");
        }
    }

    private static void requireNotResolved(IncidentStatus current, String what) {
        if (current == IncidentStatus.RESOLVED) {
            throw new ValidationException("status", "This " + what + " is already resolved and cannot be changed.");
        }
    }

    /** A resolved record is closed, and setting the same status again is not a change. */
    private static void requireChange(IncidentStatus current, IncidentStatus wanted, String what) {
        requireNotResolved(current, what);
        if (current == wanted) {
            throw new ValidationException("status", "This " + what + " already has the status "
                    + wanted.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ".");
        }
    }

    /** FR-52: old status, new status, user and time in the audit log. */
    private void auditStatus(User user, AuditEntityType type, int id, IncidentStatus before, IncidentStatus after) {
        audit.record(user, type, id, "STATUS", before.name(), after.name());
    }

    /**
     * Brings the alert of an incident in line with its status: Acknowledged or In Progress acknowledges the
     * open alert, Resolved resolves it (FR-42, FR-81, NFR-13). Runs after the record is saved.
     */
    private void followAlerts(User dispatcher, Incident incident) {
        follow(dispatcher, incident.getVessel(), incident.getStatus(),
                a -> a.getType() == AlertType.INCIDENT && a.getMessage().startsWith(incidentPrefix(incident.getIncidentId())));
    }

    /**
     * Brings the alert of a help request in line with its status, as for incidents. When the vessel has no
     * other help request that is still Open, its reminder for unanswered requests (FR-82) no longer holds
     * and is resolved too, so the "help requested" marker clears as soon as every request is resolved.
     */
    private void followAlerts(User dispatcher, AssistanceRequest request) {
        Vessel vessel = request.getVessel();
        follow(dispatcher, vessel, request.getStatus(),
                a -> a.getType() == AlertType.HELP_REQUEST && a.getMessage().startsWith(requestPrefix(request.getRequestId())));
        boolean anyOpen = requests.findByVessel(vessel.getVesselId()).stream()
                .anyMatch(r -> r.getStatus() == IncidentStatus.OPEN);
        if (!anyOpen) {
            alerts.resolveFor(dispatcher, vessel, a -> a.getType() == AlertType.HELP_REQUEST_REMINDER);
        }
    }

    private void follow(User dispatcher, Vessel vessel, IncidentStatus status, Predicate<Alert> belongs) {
        switch (status) {
            case ACKNOWLEDGED, IN_PROGRESS -> alerts.acknowledgeFor(dispatcher, vessel, belongs);
            case RESOLVED -> alerts.resolveFor(dispatcher, vessel, belongs);
            case OPEN -> { /* reopening leaves the alert as it is */ }
        }
    }

    /** The start of the message of an incident's alert; the space keeps #1 apart from #12. */
    static String incidentPrefix(int incidentId) {
        return "Incident #" + incidentId + " ";
    }

    /** The start of the message of a help request's alert and its reminder. */
    static String requestPrefix(int requestId) {
        return "Help request #" + requestId + " ";
    }

    /** The vessel the operator's account is linked to (FR-85). */
    private Vessel ownVessel(User operator) {
        Vessel vessel = vessels.findByOperator(operator.getUserId());
        if (vessel == null) {
            throw new ValidationException("vessel", "Your account is not linked to a vessel. Please ask an Administrator.");
        }
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            throw new ValidationException("vessel", "Your vessel " + vessel.getName()
                    + " is retired. Please ask an Administrator.");
        }
        return vessel;
    }

    private Incident ownIncident(Vessel vessel, int incidentId) {
        return incidents.findById(incidentId)
                .filter(i -> i.getVessel().getVesselId() == vessel.getVesselId())
                .orElseThrow(() -> new ValidationException("incident", "That incident was not found for your vessel."));
    }

    private Voyage activeVoyage(Vessel vessel) {
        return voyages.findByVessel(vessel.getVesselId()).stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .findFirst().orElse(null);
    }

    private void raiseAlert(AlertType type, String message, Vessel vessel, Voyage voyage) {
        Alert alert = new Alert(type, AlertSeverity.WARNING, message, vessel);
        alert.setVoyage(voyage);
        alerts.raise(alert);
    }

    private void publish(Object record) {
        events.publish(new FleetEvent(FleetEventType.INCIDENT_REPORTED, record));
    }
}
