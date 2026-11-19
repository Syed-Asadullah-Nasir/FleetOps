package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;

/**
 * Which voyage buttons the planner enables for a voyage (FR-31, FR-32). This only hides actions that would
 * be refused anyway; {@code VoyageService} checks every action again and gives the reason when it refuses one
 * (NFR-11). No Swing, unit-tested.
 *
 * @param start Start: a planned or diverted voyage with a route
 * @param hold Hold: an unfinished voyage that is not held
 * @param resume Resume: a held voyage; the route is calculated again and the voyage continues if one exists
 * @param recalculate Recalculate: any unfinished voyage (FR-30)
 * @param edit Edit: a planned voyage (FR-32)
 * @param cancel Cancel: any unfinished voyage (FR-32, FR-76)
 */
public record VoyageActions(boolean start, boolean hold, boolean resume, boolean recalculate, boolean edit,
        boolean cancel) {

    /** Nothing is enabled, for example when no voyage is selected. */
    public static final VoyageActions NONE = new VoyageActions(false, false, false, false, false, false);

    /**
     * Works out the buttons for a voyage.
     *
     * @param voyage the selected voyage, or {@code null}
     * @return the enabled buttons
     */
    public static VoyageActions of(Voyage voyage) {
        if (voyage == null || DispatcherText.finished(voyage)) {
            return NONE;
        }
        VoyageStatus status = voyage.getStatus();
        boolean hasRoute = voyage.getRouteStatus() != RouteStatus.NO_ROUTE;
        boolean held = status == VoyageStatus.HELD;
        return new VoyageActions(
                hasRoute && (status == VoyageStatus.PLANNED || status == VoyageStatus.DIVERTED),
                !held,
                held,
                true,
                status == VoyageStatus.PLANNED,
                true);
    }
}
