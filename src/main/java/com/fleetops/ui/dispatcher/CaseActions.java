package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.Alert;

/**
 * Decides which buttons of the Alerts and Incidents tabs are enabled. The services check the same rules again
 * (NFR-11); this only keeps buttons that would be refused from being offered. Pure (no Swing), unit-tested.
 */
public final class CaseActions {

    private CaseActions() {
    }

    /**
     * Tells whether a response can be sent for the selected record.
     *
     * @param row the selected row, or {@code null}
     * @return whether a response can be sent (FR-50): not for a resolved record
     */
    public static boolean canRespond(CaseRow row) {
        return row != null && !row.resolved();
    }

    /**
     * Tells whether the selected record can be given a status.
     *
     * @param row the selected row, or {@code null}
     * @param status the status of the button
     * @return whether the record can get this status (FR-50): any other status, unless it is resolved
     */
    public static boolean canSetStatus(CaseRow row, IncidentStatus status) {
        return row != null && !row.resolved() && row.status() != status;
    }

    /**
     * Tells whether "Assign to me" is offered for the selected record.
     *
     * @param row the selected row, or {@code null}
     * @return whether "Assign to me" is offered: only for a help request that is not resolved
     */
    public static boolean canAssign(CaseRow row) {
        return row != null && row.kind() == CaseRow.Kind.HELP_REQUEST && !row.resolved();
    }

    /**
     * Tells whether the selected alert can be acknowledged.
     *
     * @param alert the selected alert, or {@code null}
     * @return whether it can be acknowledged (FR-42): only an open alert
     */
    public static boolean canAcknowledge(Alert alert) {
        return alert != null && alert.getStatus() == AlertStatus.OPEN;
    }

    /**
     * Tells whether the selected alert can be resolved.
     *
     * @param alert the selected alert, or {@code null}
     * @return whether it can be resolved (FR-42): an open or acknowledged alert
     */
    public static boolean canResolve(Alert alert) {
        return alert != null && alert.getStatus() != AlertStatus.RESOLVED;
    }
}
