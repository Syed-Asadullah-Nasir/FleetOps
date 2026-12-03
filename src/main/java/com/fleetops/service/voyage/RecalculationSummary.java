package com.fleetops.service.voyage;

import java.util.List;
import java.util.Objects;

/** What "Recalculate all" did (approved extension, see VoyageService.recalculateUnfinished). */
public record RecalculationSummary(int routed, List<String> stillNoRoute, List<String> skipped, List<String> failed) {

    /** Checks the summary and copies its lists. */
    public RecalculationSummary {
        stillNoRoute = List.copyOf(Objects.requireNonNull(stillNoRoute, "stillNoRoute"));
        skipped = List.copyOf(Objects.requireNonNull(skipped, "skipped"));
        failed = List.copyOf(Objects.requireNonNull(failed, "failed"));
    }

    /** Returns how many voyages were recalculated: with a route now, or still without one. */
    public int recalculated() {
        return routed + stillNoRoute.size();
    }
}
