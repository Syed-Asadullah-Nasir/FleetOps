package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;

/**
 * The drafts the Operator screen hands to {@code IncidentService}. The service reads only the type, severity and
 * description of an incident and the kind of help and the incident of a help request; the vessel, position, time,
 * voyage and reporter come from the account (FR-45, FR-46, NFR-11). Pure (no Swing), unit-tested.
 */
public final class ReportDrafts {

    private ReportDrafts() {
    }

    /**
     * Makes the draft of an incident report (FR-45).
     *
     * @param type the incident type, or {@code null} if none was chosen (the service says so)
     * @param severity the severity, or {@code null}
     * @param description what happened
     * @return the draft
     */
    public static Incident incident(IncidentType type, IncidentSeverity severity, String description) {
        Incident draft = new Incident();
        draft.setIncidentType(type);
        draft.setSeverity(severity);
        draft.setDescription(description);
        return draft;
    }

    /**
     * Makes the draft of a help request (FR-46).
     *
     * @param type the kind of help, or {@code null} if none was chosen (the service says so)
     * @param linked the incident of this vessel the request belongs to, or {@code null}
     * @return the draft
     */
    public static AssistanceRequest request(AssistanceType type, Incident linked) {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(type);
        draft.setIncident(linked);
        return draft;
    }
}
