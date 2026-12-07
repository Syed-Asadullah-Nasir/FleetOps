package com.fleetops.exception;

import java.util.List;
import java.util.Objects;

/** A restricted area that is created, edited or activated already contains one or more vessels (FR-66). */
public class VesselsInsideAreaException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final List<String> vessels;

    /** Creates the exception. */
    public VesselsInsideAreaException(String areaName, List<String> vessels) {
        super(message(areaName, vessels));
        this.vessels = List.copyOf(vessels);
    }

    /** Returns the vessels inside the area, one line each. */
    public List<String> getVessels() {
        return vessels;
    }

    private static String message(String areaName, List<String> vessels) {
        Objects.requireNonNull(vessels, "vessels");
        if (vessels.isEmpty()) {
            throw new IllegalArgumentException("vessels must not be empty");
        }
        String count = vessels.size() == 1 ? "1 vessel is" : vessels.size() + " vessels are";
        String name = areaName == null || areaName.isBlank() ? "this restricted area" : "the restricted area " + areaName;
        return count + " inside " + name + ":\n- " + String.join("\n- ", vessels)
                + "\nPlease confirm to apply the change. The vessels will get a \"vessel inside restricted area\" alert"
                + " while the area is active.";
    }
}
