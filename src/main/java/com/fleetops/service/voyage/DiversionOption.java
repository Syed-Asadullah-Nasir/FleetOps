package com.fleetops.service.voyage;

import com.fleetops.domain.model.Port;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;

/**
 * One option for a voyage that has no route (FR-27, FR-28): divert to a port, exit the restricted area and
 * hold at the nearest safe point, or hold where the vessel is. It only describes the option; nothing changes
 * until the Dispatcher confirms it.
 *
 * @param category how the option is offered
 * @param kind what the option does
 * @param port the port to divert to; {@code null} for the two hold kinds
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

        /** Hold where the vessel is (FR-27). */
        HOLD_HERE
    }

    /**
     * Checks the option.
     *
     * @throws NullPointerException if a required part is missing
     * @throws IllegalArgumentException if a port option has no port, a hold option has one, or the distance
     *         inside zones is negative
     */
    public DiversionOption {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(fuel, "fuel");
        Objects.requireNonNull(reason, "reason");
        if ((kind == Kind.PORT) != (port != null)) {
            throw new IllegalArgumentException("A port option needs a port and a hold option has none");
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
