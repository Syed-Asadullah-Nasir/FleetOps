package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.Alert;

/** Decides which buttons of the Alerts and Incidents tabs are enabled. */
public final class CaseActions {

    private CaseActions() {
    }

    /** Tells whether a response can be sent for the selected record. */
    public static boolean canRespond(CaseRow row) {
        return row != null && !row.resolved();
    }

    /** Tells whether the selected record can be given a status. */
    public static boolean canSetStatus(CaseRow row, IncidentStatus status) {
        return row != null && !row.resolved() && row.status() != status;
    }

    /** Tells whether "Assign to me" is offered for the selected record. */
    public static boolean canAssign(CaseRow row) {
        return row != null && row.kind() == CaseRow.Kind.HELP_REQUEST && !row.resolved();
    }

    /** Tells whether the selected alert can be acknowledged. */
    public static boolean canAcknowledge(Alert alert) {
        return alert != null && alert.getStatus() == AlertStatus.OPEN;
    }

    /** Tells whether the selected alert can be resolved. */
    public static boolean canResolve(Alert alert) {
        return alert != null && alert.getStatus() != AlertStatus.RESOLVED;
    }
}
