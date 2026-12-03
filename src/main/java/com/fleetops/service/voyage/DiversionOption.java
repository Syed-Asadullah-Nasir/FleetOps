package com.fleetops.service.voyage;

import com.fleetops.domain.model.Port;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;

/** One option for a voyage without a route (FR-27, FR-28, FR-90). */
public record DiversionOption(DiversionCategory category, Kind kind, Port port, RouteResult route, double insideZonesNm,
        FuelCheck fuel, boolean overrideRequired, String reason) {

    /** What a diversion option does. */
    public enum Kind {

        PORT,

        EXIT_AND_HOLD,

        HOLD_HERE,

        STAY_AT_PORT,

        REQUEST_EXIT_ROUTE,

        PROCEED_THROUGH
    }

    /** Checks the option. */
    public DiversionOption {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(fuel, "fuel");
        Objects.requireNonNull(reason, "reason");
        boolean namesAPort = kind != Kind.EXIT_AND_HOLD && kind != Kind.HOLD_HERE;
        if (namesAPort != (port != null)) {
            throw new IllegalArgumentException("An option that names a port needs one; exit and hold and hold position have none");
        }
        if (!(insideZonesNm >= 0)) {
            throw new IllegalArgumentException("The distance inside zones must be 0 or more but was " + insideZonesNm);
        }
    }

    /** Returns the total length of the option's route. */
    public double totalNm() {
        return route.getDistanceNm();
    }

    /** Tells whether the fuel on board plus the reserve covers the route (FR-79). */
    public boolean withinFuelRange() {
        return fuel.isSufficient();
    }

    /** Returns a copy with another category and reason. */
    public DiversionOption with(DiversionCategory newCategory, String newReason) {
        return new DiversionOption(newCategory, kind, port, route, insideZonesNm, fuel, overrideRequired, newReason);
    }
}
