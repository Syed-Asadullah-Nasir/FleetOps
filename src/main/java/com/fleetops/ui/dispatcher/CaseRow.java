package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import java.time.LocalDateTime;
import java.util.Objects;

/** One incident or help request row of the Incidents tab (FR-49). */
public record CaseRow(Kind kind, int id, int version, Vessel vessel, Enum<?> type, IncidentSeverity severity,
        IncidentStatus status, User assignee, User reportedBy, LocalDateTime created, LocalDateTime closed,
        String description, String response, Integer linkedIncident) {

    /** Incident or help request. */
    public enum Kind {
        INCIDENT("Incident"),
        HELP_REQUEST("Help request");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        /** Returns for example "Help request". */
        public String label() {
            return label;
        }
    }

    /** Checks the required parts. */
    public CaseRow {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(vessel, "vessel");
        Objects.requireNonNull(status, "status");
    }

    /** Makes the row of an incident. */
    public static CaseRow of(Incident incident) {
        return new CaseRow(Kind.INCIDENT, incident.getIncidentId(), incident.getVersion(), incident.getVessel(),
                incident.getIncidentType(), incident.getSeverity(), incident.getStatus(), null, incident.getReportedBy(),
                incident.getReportedAt(), incident.getResolvedAt(), incident.getDescription(), incident.getResponse(), null);
    }

    /** Makes the row of a help request. */
    public static CaseRow of(AssistanceRequest request) {
        return new CaseRow(Kind.HELP_REQUEST, request.getRequestId(), request.getVersion(), request.getVessel(),
                request.getAssistanceType(), null, request.getStatus(), request.getAssignedTo(), request.getRequestedBy(),
                request.getCreatedAt(), request.getClosedAt(), null, request.getResponse(),
                request.getIncident() == null ? null : request.getIncident().getIncidentId());
    }

    /** Returns for example "Help request #2". */
    public String label() {
        return kind.label() + " #" + id;
    }

    /** Returns whether this is a help request no Dispatcher has answered yet, highlighted for FR-82. */
    public boolean waiting() {
        return kind == Kind.HELP_REQUEST && status == IncidentStatus.OPEN;
    }

    /** Returns whether the record is resolved and can no longer be changed. */
    public boolean resolved() {
        return status == IncidentStatus.RESOLVED;
    }

    /** Tells whether another row is the same record, whatever its version. */
    public boolean sameRecord(CaseRow other) {
        return other != null && other.kind == kind && other.id == id;
    }
}
