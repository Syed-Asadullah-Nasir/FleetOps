package com.fleetops.service.alert;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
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
import java.util.Objects;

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

    /**
     * Creates the service.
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
            raiseAlert(AlertType.INCIDENT, "Incident #" + created.getIncidentId() + " from " + vessel.getName() + " ("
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
            raiseAlert(AlertType.HELP_REQUEST, "Help request #" + created.getRequestId() + " from " + vessel.getName() + " ("
                    + created.getAssistanceType() + ")", vessel, activeVoyage(vessel));
            return created;
        });
        publish(saved);
        return saved;
    }

    // --- shared steps --------------------------------------------------------------------------------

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
