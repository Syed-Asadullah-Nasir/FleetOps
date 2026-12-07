package com.fleetops.exception;

import java.util.List;
import java.util.Objects;

/** A moved port is used by unfinished voyages (extension "Edit ports"). */
public class PortInUseException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final List<String> voyages;

    /** Creates the exception. */
    public PortInUseException(String portName, List<String> voyages) {
        super(message(portName, voyages));
        this.voyages = List.copyOf(voyages);
    }

    /** Returns the voyages that use the port, one line each, never empty. */
    public List<String> getVoyages() {
        return voyages;
    }

    private static String message(String portName, List<String> voyages) {
        Objects.requireNonNull(voyages, "voyages");
        if (voyages.isEmpty()) {
            throw new IllegalArgumentException("voyages must not be empty");
        }
        String count = voyages.size() == 1 ? "1 unfinished voyage uses" : voyages.size() + " unfinished voyages use";
        return count + " the port " + portName + ":\n- " + String.join("\n- ", voyages)
                + "\nPlease confirm to move the port. Their routes will be recalculated to the new position.";
    }
}
