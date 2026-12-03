package com.fleetops.exception;

import java.util.List;
import java.util.Objects;

/** A restricted area overlaps other active areas (extension, changes FR-72). */
public class OverlappingZoneException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final List<String> overlapped;

    /** Creates the exception. */
    public OverlappingZoneException(String areaName, List<String> overlapped) {
        super(message(areaName, overlapped));
        this.overlapped = List.copyOf(overlapped);
    }

    /** Returns the names of the overlapped active areas, never empty. */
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
