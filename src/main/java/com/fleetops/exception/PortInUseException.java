package com.fleetops.exception;

import java.util.List;
import java.util.Objects;

/**
 * A port that is moved is the origin or destination of one or more unfinished voyages (approved extension "Edit
 * ports", the same pattern as FR-66). Nothing was saved. The Administrator is shown the affected voyages and asked to
 * confirm; the change is then sent again as confirmed, and those voyages are recalculated.
 */
public class PortInUseException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** One line per affected voyage, for example "V-5 MV-7 Gharial: Doha to Muscat (Planned)". */
    private final List<String> voyages;

    /**
     * Creates the exception.
     *
     * @param portName the name of the port, as it would be saved
     * @param voyages one line per voyage that uses the port; must not be empty
     */
    public PortInUseException(String portName, List<String> voyages) {
        super(message(portName, voyages));
        this.voyages = List.copyOf(voyages);
    }

    /**
     * Returns the voyages that use the port, one line each, never empty.
     *
     * @return the voyages that use the port, one line each, never empty
     */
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
