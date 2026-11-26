package com.fleetops.exception;

import java.util.List;
import java.util.Objects;

/**
 * A restricted area that is created, edited or activated overlaps one or more other active areas (approved extension
 * "Merge overlapping zones", changes FR-72). Nothing was saved. The Administrator may merge the areas into one or
 * adjust the shape.
 */
public class OverlappingZoneException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** The names of the overlapped active areas. */
    private final List<String> overlapped;

    /**
     * Creates the exception.
     *
     * @param areaName the name of the area, as it would be saved
     * @param overlapped the names of the overlapped active areas; must not be empty
     */
    public OverlappingZoneException(String areaName, List<String> overlapped) {
        super(message(areaName, overlapped));
        this.overlapped = List.copyOf(overlapped);
    }

    /**
     * Returns the names of the overlapped active areas, never empty.
     *
     * @return the names of the overlapped active areas, never empty
     */
    public List<String> getOverlapped() {
        return overlapped;
    }

    private static String message(String areaName, List<String> overlapped) {
        Objects.requireNonNull(overlapped, "overlapped");
        if (overlapped.isEmpty()) {
            throw new IllegalArgumentException("overlapped must not be empty");
        }
        String name = areaName == null || areaName.isBlank() ? "This area" : "The area " + areaName;
        return name + " overlaps the active restricted area" + (overlapped.size() == 1 ? " " : "s ")
                + String.join(", ", overlapped) + ". Overlapping areas are not allowed: merge them into one area or "
                + "adjust the shape.";
    }
}
