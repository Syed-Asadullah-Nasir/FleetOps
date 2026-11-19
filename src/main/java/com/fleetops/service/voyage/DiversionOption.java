package com.fleetops.service.voyage;

import com.fleetops.domain.model.Port;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;

/**
 * One option for a voyage that has no route (FR-27, FR-28; approved extension FR-90): divert to a port, exit
 * the restricted area and hold outside it, hold where the vessel is, stay at the port it is at, request the
 * exit route to the destination (FR-68), or proceed through the restricted area to the destination (a
 * Dispatcher override, FR-29). It only describes the option; nothing changes until the Dispatcher confirms it.
 *
 * @param category how the option is offered
 * @param kind what the option does
 * @param port the port the option names: the port to divert to, the port to stay at, or the destination of
 *        "request exit route" and "proceed through"; {@code null} for exit and hold and for holding position
 * @param route the route of the option; a hold here is the vessel's position alone
 * @param insideZonesNm how far the route sails inside active restricted areas, in nautical miles
 * @param fuel the fuel needed for the route against the fuel on board and the reserve (FR-34, FR-79)
 * @param overrideRequired whether choosing it needs a written reason (FR-29, FR-79); a recommended option
 *        may need one too
 * @param reason a plain sentence that explains the option and its category
 */
public record DiversionOption(DiversionCategory category, Kind kind, Port port, RouteResult route, double insideZonesNm,
        FuelCheck fuel, boolean overrideRequired, String reason) {

    /** What a diversion option does. */
    public enum Kind {

        /** Divert to a port. */
        PORT,

        /** Sail the exit leg out of the restricted area and hold at its end (FR-68). */
        EXIT_AND_HOLD,

        /** Hold where the vessel is (FR-27); not offered to a vessel inside a restricted area at sea. */
        HOLD_HERE,

        /** A vessel at a port stays there instead of holding position (FR-27); the port is named. */
        STAY_AT_PORT,

        /** Request the exit route to the destination (FR-68); the destination is named. Never recommended. */
        REQUEST_EXIT_ROUTE,

        /**
         * Proceed through the restricted area to the destination with the least distance inside the areas, a
         * Dispatcher override that needs a written reason (FR-29); the destination is named. Never recommended.
         */
        PROCEED_THROUGH
    }

    /**
     * Checks the option.
     *
     * @throws NullPointerException if a required part is missing
     * @throws IllegalArgumentException if an option that names a port has none, exit and hold or holding
     *         position has one, or the distance inside zones is negative
     */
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

    /**
     * Returns the total length of the option's route.
     *
     * @return the distance in nautical miles, 0 for a hold where the vessel is
     */
    public double totalNm() {
        return route.getDistanceNm();
    }

    /**
     * Tells whether the fuel on board plus the reserve covers the route (FR-79).
     *
     * @return {@code true} if the fuel is sufficient
     */
    public boolean withinFuelRange() {
        return fuel.isSufficient();
    }

    /**
     * Returns a copy with another category and reason.
     *
     * @param newCategory the new category
     * @param newReason the new reason
     * @return the copy
     */
    public DiversionOption with(DiversionCategory newCategory, String newReason) {
        return new DiversionOption(newCategory, kind, port, route, insideZonesNm, fuel, overrideRequired, newReason);
    }
}
