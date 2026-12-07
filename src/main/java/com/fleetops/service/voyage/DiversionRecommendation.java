package com.fleetops.service.voyage;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The options the system offers the Dispatcher for a voyage that has no route (FR-27, FR-28, FR-79). */
public record DiversionRecommendation(Situation situation, List<DiversionOption> options, double fuelRangeNm, String message) {

    /** What the system found when it looked for options. */
    public enum Situation {

        ROUTE_EXISTS,

        EXIT_ROUTE_EXISTS,

        OUTSIDE_BLOCKED,

        INSIDE_BLOCKED,

        NO_SAFE_WATER,

        NOTHING_REACHABLE,

        AT_DESTINATION
    }

    /** Checks the recommendation. */
    public DiversionRecommendation {
        Objects.requireNonNull(situation, "situation");
        Objects.requireNonNull(message, "message");
        options = List.copyOf(options);
        if (options.stream().filter(o -> o.category() == DiversionCategory.RECOMMENDED).count() > 1) {
            throw new IllegalArgumentException("At most one option can be recommended");
        }
    }

    /** Returns the recommended option. */
    public Optional<DiversionOption> recommended() {
        return options.stream().filter(o -> o.category() == DiversionCategory.RECOMMENDED).findFirst();
    }
}
