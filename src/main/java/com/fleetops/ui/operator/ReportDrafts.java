package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;

/** The drafts the Operator screen hands to IncidentService. */
public final class ReportDrafts {

    private ReportDrafts() {
    }

    /** Makes the draft of an incident report (FR-45). */
    public static Incident incident(IncidentType type, IncidentSeverity severity, String description) {
        Incident draft = new Incident();
        draft.setIncidentType(type);
        draft.setSeverity(severity);
        draft.setDescription(description);
        return draft;
    }

    /** Makes the draft of a help request (FR-46). */
    public static AssistanceRequest request(AssistanceType type, Incident linked) {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(type);
        draft.setIncident(linked);
        return draft;
    }
}
