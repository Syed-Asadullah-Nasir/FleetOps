package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Voyage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Sort orders of the voyage list, by value rather than text. */
public final class VoyageSort {

    public static final Comparator<Voyage> NEWEST_FIRST = Comparator.comparingInt(Voyage::getVoyageId).reversed();

    private VoyageSort() {
    }

    /** The order of a column, ascending; ties are broken newest first. */
    public static Comparator<Voyage> byColumn(int column) {
        Comparator<Voyage> order = switch (column) {
            case 0 -> Comparator.comparingInt(Voyage::getVoyageId);
            case 1 -> text(v -> DispatcherText.vessel(v.getVessel()));
            case 2 -> text(DispatcherText::origin);
            case 3 -> text(v -> v.getDestination() == null ? null : v.getDestination().getName());
            case 4 -> nullsLast(Voyage::getStatus);
            case 5 -> nullsLast(v -> DispatcherText.distance(v).equals(DispatcherText.NOT_AVAILABLE) ? null : v.getDistanceNm());
            case 6 -> nullsLast(v -> DispatcherText.eta(v).equals(DispatcherText.NOT_AVAILABLE) ? null : v.getEta());
            case 7 -> nullsLast(Voyage::getEstFuelT);
            default -> throw new IllegalArgumentException("Unknown column " + column);
        };
        return order.thenComparing(NEWEST_FIRST);
    }

    /** Sorts a list. */
    public static List<Voyage> sort(List<Voyage> voyages, int column, boolean ascending) {
        List<Voyage> sorted = new ArrayList<>(voyages);
        if (column < 0) {
            sorted.sort(NEWEST_FIRST);
        } else {
            sorted.sort(ascending ? byColumn(column) : reversedKeepingMissingLast(column));
        }
        return sorted;
    }

    private static Comparator<Voyage> reversedKeepingMissingLast(int column) {
        Comparator<Voyage> base = switch (column) {
            case 5 -> nullsLastReversed(v -> DispatcherText.distance(v).equals(DispatcherText.NOT_AVAILABLE) ? null : v.getDistanceNm());
            case 6 -> nullsLastReversed(v -> DispatcherText.eta(v).equals(DispatcherText.NOT_AVAILABLE) ? null : v.getEta());
            case 7 -> nullsLastReversed(Voyage::getEstFuelT);
            default -> null;
        };
        return base == null ? byColumn(column).reversed() : base.thenComparing(NEWEST_FIRST);
    }

    private static Comparator<Voyage> text(Function<Voyage, String> value) {
        return Comparator.comparing(v -> value.apply(v) == null ? null : value.apply(v).toLowerCase(Locale.ROOT),
                Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private static <T extends Comparable<T>> Comparator<Voyage> nullsLast(Function<Voyage, T> value) {
        return Comparator.comparing(value, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private static <T extends Comparable<T>> Comparator<Voyage> nullsLastReversed(Function<Voyage, T> value) {
        return Comparator.comparing(value, Comparator.nullsLast(Comparator.<T>naturalOrder().reversed()));
    }
}
