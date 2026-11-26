package com.fleetops.service.voyage;

import java.util.List;
import java.util.Objects;

/**
 * What "Recalculate all" did (approved extension, see {@link VoyageService#recalculateUnfinished}).
 *
 * @param routed how many voyages got a route
 * @param stillNoRoute one line per voyage that still has no route, for example "V-5 MV-7 Gharial to Muscat"
 * @param skipped one line per unfinished voyage that was left as it is, with the reason (overridden, or held on
 *        purpose with a route)
 * @param failed one line per voyage that could not be recalculated, with the message
 */
public record RecalculationSummary(int routed, List<String> stillNoRoute, List<String> skipped, List<String> failed) {

    /**
     * Checks the summary and copies its lists.
     *
     * @throws NullPointerException if a list is {@code null}
     */
    public RecalculationSummary {
        stillNoRoute = List.copyOf(Objects.requireNonNull(stillNoRoute, "stillNoRoute"));
        skipped = List.copyOf(Objects.requireNonNull(skipped, "skipped"));
        failed = List.copyOf(Objects.requireNonNull(failed, "failed"));
    }

    /**
     * Returns how many voyages were recalculated: with a route now, or still without one.
     *
     * @return how many voyages were recalculated: with a route now, or still without one
     */
    public int recalculated() {
        return routed + stillNoRoute.size();
    }
}
