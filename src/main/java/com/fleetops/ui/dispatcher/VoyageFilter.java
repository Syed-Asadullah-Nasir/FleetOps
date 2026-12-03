package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** Status, vessel and text filters of the voyage list. */
public record VoyageFilter(Status status, Integer vesselId, String text) {

    public static final VoyageFilter DEFAULT = new VoyageFilter(Status.ACTIVE, null, "");

    /** Checks the status and the search text. */
    public VoyageFilter {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(text, "text");
    }

    /** The status entries of the filter, in the order of the dropdown. */
    public enum Status {
        ALL("All"),
        ACTIVE("Active"),
        PLANNED("Planned"),
        IN_TRANSIT("In transit"),
        DIVERTED("Diverted"),
        HELD("Held"),
        NO_ROUTE("No route"),
        COMPLETED("Completed"),
        CANCELLED("Cancelled"),
        OVERRIDDEN("Overridden"),
        NEEDS_ATTENTION("Needs attention");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        /** Returns the entry's name, for example "In transit". */
        public String label() {
            return label;
        }

        /** Tells whether a voyage belongs to this entry. */
        public boolean matches(Voyage voyage, boolean hasActiveAlert) {
            VoyageStatus s = voyage.getStatus();
            boolean finished = s == VoyageStatus.COMPLETED || s == VoyageStatus.CANCELLED;
            boolean noRoute = voyage.getRouteStatus() == RouteStatus.NO_ROUTE;
            return switch (this) {
                case ALL -> true;
                case ACTIVE -> !finished;
                case PLANNED -> s == VoyageStatus.PLANNED;
                case IN_TRANSIT -> s == VoyageStatus.IN_TRANSIT;
                case DIVERTED -> s == VoyageStatus.DIVERTED;
                case HELD -> s == VoyageStatus.HELD;
                case NO_ROUTE -> !finished && noRoute;
                case COMPLETED -> s == VoyageStatus.COMPLETED;
                case CANCELLED -> s == VoyageStatus.CANCELLED;
                case OVERRIDDEN -> voyage.getRouteStatus() == RouteStatus.OVERRIDDEN;
                case NEEDS_ATTENTION -> !finished && (s == VoyageStatus.HELD || noRoute || hasActiveAlert);
            };
        }

        /** Writes the label of the entry with the number of voyages it shows. */
        public String label(int count) {
            return label + " (" + count + ")";
        }
    }

    /** Tells whether a voyage passes all three filters. */
    public boolean test(Voyage voyage, boolean hasActiveAlert) {
        return status.matches(voyage, hasActiveAlert) && matchesVesselAndText(voyage);
    }

    /** Keeps the voyages that pass all three filters, in their order. */
    public List<Voyage> apply(List<Voyage> voyages, Predicate<Voyage> hasActiveAlert) {
        return voyages.stream().filter(v -> test(v, hasActiveAlert.test(v))).toList();
    }

    /** Counts the voyages each status entry would show. */
    public Map<Status, Integer> counts(List<Voyage> voyages, Predicate<Voyage> hasActiveAlert) {
        Map<Status, Integer> counts = new EnumMap<>(Status.class);
        for (Status s : Status.values()) {
            counts.put(s, 0);
        }
        for (Voyage voyage : voyages) {
            if (!matchesVesselAndText(voyage)) {
                continue;
            }
            boolean alert = hasActiveAlert.test(voyage);
            for (Status s : Status.values()) {
                if (s.matches(voyage, alert)) {
                    counts.merge(s, 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    /** Changes the status entry. */
    public VoyageFilter withStatus(Status newStatus) {
        return new VoyageFilter(newStatus, vesselId, text);
    }

    /** Changes the vessel. */
    public VoyageFilter withVessel(Integer newVesselId) {
        return new VoyageFilter(status, newVesselId, text);
    }

    /** Changes the search text. */
    public VoyageFilter withText(String newText) {
        return new VoyageFilter(status, vesselId, newText == null ? "" : newText);
    }

    /** Returns whether this is the default filter (nothing to clear). */
    public boolean isDefault() {
        return status == DEFAULT.status && vesselId == null && text.isBlank();
    }

    private boolean matchesVesselAndText(Voyage voyage) {
        Vessel vessel = voyage.getVessel();
        if (vesselId != null && (vessel == null || vessel.getVesselId() != vesselId)) {
            return false;
        }
        String needle = text.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return true;
        }
        return contains(vessel == null ? null : vessel.getCode(), needle)
                || contains(vessel == null ? null : vessel.getName(), needle)
                || contains(name(voyage.getOrigin()), needle)
                || contains(name(voyage.getDestination()), needle);
    }

    private static String name(Port port) {
        return port == null ? null : port.getName();
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }
}
