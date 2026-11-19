package com.fleetops.service.voyage;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The options the system offers the Dispatcher for a voyage that has no route (FR-27, FR-28, FR-79). The
 * options are in ranked order and at most one of them is {@link DiversionCategory#RECOMMENDED}. Nothing is
 * changed until the Dispatcher confirms an option (FR-27 to FR-30).
 *
 * @param situation what the system found
 * @param options the options in ranked order; empty when nothing needs to be chosen
 * @param fuelRangeNm how far the vessel can sail with the fuel on board above the reserve, in nautical miles
 * @param message a plain summary for the Dispatcher
 */
public record DiversionRecommendation(Situation situation, List<DiversionOption> options, double fuelRangeNm, String message) {

    /** What the system found when it looked for options. */
    public enum Situation {

        /** The start lies outside every active area and a route to the destination exists: recalculate (FR-30). */
        ROUTE_EXISTS,

        /** The start lies inside an area and the exit route reaches the destination: request it (FR-68). */
        EXIT_ROUTE_EXISTS,

        /** The start lies outside every active area and there is no route to the destination. */
        OUTSIDE_BLOCKED,

        /** The start lies inside an area and the destination cannot be reached after the exit leg. */
        INSIDE_BLOCKED,

        /** The start lies inside an area and there is no safe water to exit to. */
        NO_SAFE_WATER,

        /** No port can be reached, or the vessel has no fuel on board: only holding is possible. */
        NOTHING_REACHABLE,

        /**
         * The vessel is already at the voyage's destination port, within the position tolerance: there is
         * nothing to choose and no diversion is offered.
         */
        AT_DESTINATION
    }

    /**
     * Checks the recommendation.
     *
     * @throws NullPointerException if a part is missing
     * @throws IllegalArgumentException if more than one option is recommended
     */
    public DiversionRecommendation {
        Objects.requireNonNull(situation, "situation");
        Objects.requireNonNull(message, "message");
        options = List.copyOf(options);
        if (options.stream().filter(o -> o.category() == DiversionCategory.RECOMMENDED).count() > 1) {
            throw new IllegalArgumentException("At most one option can be recommended");
        }
    }

    /**
     * Returns the recommended option.
     *
     * @return the option, or empty if none is recommended
     */
    public Optional<DiversionOption> recommended() {
        return options.stream().filter(o -> o.category() == DiversionCategory.RECOMMENDED).findFirst();
    }
}
