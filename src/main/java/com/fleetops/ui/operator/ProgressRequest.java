package com.fleetops.ui.operator;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.ValidationException;
import com.fleetops.ui.common.UiKit;

/** Input of the progress form (FR-58). */
public record ProgressRequest(GeoPoint position, double speedKnots, double fuelT, VoyageStatus status) {

    /** The voyage status choices of the form: the service accepts In Transit or Held, or no change. */
    public enum StatusChoice {
        KEEP("Keep as it is", null),
        IN_TRANSIT("In transit", VoyageStatus.IN_TRANSIT),
        HELD("Held", VoyageStatus.HELD);

        private final String label;
        private final VoyageStatus status;

        StatusChoice(String label, VoyageStatus status) {
            this.label = label;
            this.status = status;
        }

        /** Returns the voyage status this choice sets, or null for no change. */
        public VoyageStatus status() {
            return status;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** Reads the form. */
    public static ProgressRequest parse(GeoPoint position, String speedText, String fuelText, StatusChoice choice) {
        if (position == null) {
            throw new ValidationException("position",
                    "Please click the position of your vessel on the map, or use its current position.");
        }
        double speed = UiKit.number(speedText, "The speed");
        double fuel = UiKit.number(fuelText, "The remaining fuel");
        return new ProgressRequest(position, speed, fuel, choice == null ? null : choice.status());
    }
}
