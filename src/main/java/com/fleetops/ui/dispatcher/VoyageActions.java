package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;

/** Which voyage buttons the planner enables for a voyage (FR-31, FR-32). */
public record VoyageActions(boolean start, boolean hold, boolean resume, boolean recalculate, boolean edit,
        boolean cancel) {

    public static final VoyageActions NONE = new VoyageActions(false, false, false, false, false, false);

    /** Works out the buttons for a voyage. */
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
