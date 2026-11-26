package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * One row of the Dispatcher's Incidents tab: an incident or a help request, so both can be shown in one list
 * (FR-49). Pure (no Swing). Help requests have no severity and incidents no assignee, because the tables have
 * no such columns.
 *
 * @param kind whether the row is an incident or a help request
 * @param id the incident or request number
 * @param version the version the Dispatcher saw, sent back with every action (FR-83)
 * @param vessel the vessel the record is about
 * @param type the incident type or the kind of help
 * @param severity the incident's severity, {@code null} for a help request
 * @param status the status (FR-50)
 * @param assignee the Dispatcher a help request is assigned to, {@code null} if none or for an incident
 * @param reportedBy the operator who reported or requested it
 * @param created when it was reported or requested
 * @param closed when it was resolved, or {@code null}
 * @param description the incident's description, {@code null} for a help request
 * @param response the Dispatcher's response, or {@code null}
 * @param linkedIncident the incident a help request belongs to, or {@code null}
 */
public record CaseRow(Kind kind, int id, int version, Vessel vessel, Enum<?> type, IncidentSeverity severity,
        IncidentStatus status, User assignee, User reportedBy, LocalDateTime created, LocalDateTime closed,
        String description, String response, Integer linkedIncident) {

    /** Incident or help request. */
    public enum Kind {
        /** An incident reported by a Vessel Operator (FR-45). */
        INCIDENT("Incident"),
        /** A help request sent by a Vessel Operator (FR-46). */
        HELP_REQUEST("Help request");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        /**
         * Returns for example "Help request".
         *
         * @return for example "Help request"
         */
        public String label() {
            return label;
        }
    }

    /**
     * Checks the required parts.
     */
    public CaseRow {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(vessel, "vessel");
        Objects.requireNonNull(status, "status");
    }

    /**
     * Makes the row of an incident.
     *
     * @param incident the incident
     * @return its row
     */
    public static CaseRow of(Incident incident) {
        return new CaseRow(Kind.INCIDENT, incident.getIncidentId(), incident.getVersion(), incident.getVessel(),
                incident.getIncidentType(), incident.getSeverity(), incident.getStatus(), null, incident.getReportedBy(),
                incident.getReportedAt(), incident.getResolvedAt(), incident.getDescription(), incident.getResponse(), null);
    }

    /**
     * Makes the row of a help request.
     *
     * @param request the help request
     * @return its row
     */
    public static CaseRow of(AssistanceRequest request) {
        return new CaseRow(Kind.HELP_REQUEST, request.getRequestId(), request.getVersion(), request.getVessel(),
                request.getAssistanceType(), null, request.getStatus(), request.getAssignedTo(), request.getRequestedBy(),
                request.getCreatedAt(), request.getClosedAt(), null, request.getResponse(),
                request.getIncident() == null ? null : request.getIncident().getIncidentId());
    }

    /**
     * Returns for example "Help request #2".
     *
     * @return for example "Help request #2"
     */
    public String label() {
        return kind.label() + " #" + id;
    }

    /**
     * Returns whether this is a help request no Dispatcher has answered yet, highlighted for FR-82.
     *
     * @return whether this is a help request no Dispatcher has answered yet, highlighted for FR-82
     */
    public boolean waiting() {
        return kind == Kind.HELP_REQUEST && status == IncidentStatus.OPEN;
    }

    /**
     * Returns whether the record is resolved and can no longer be changed.
     *
     * @return whether the record is resolved and can no longer be changed
     */
    public boolean resolved() {
        return status == IncidentStatus.RESOLVED;
    }

    /**
     * Tells whether another row is the same record, whatever its version.
     *
     * @param other the other row, or {@code null}
     * @return {@code true} for the same kind and number
     */
    public boolean sameRecord(CaseRow other) {
        return other != null && other.kind == kind && other.id == id;
    }
}
