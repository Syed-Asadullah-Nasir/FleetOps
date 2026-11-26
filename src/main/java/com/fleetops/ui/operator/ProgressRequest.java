package com.fleetops.ui.operator;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.ValidationException;
import com.fleetops.ui.common.UiKit;

/**
 * What the Operator typed into the progress form (FR-58), turned into the arguments of
 * {@code VoyageService.updateProgress}. The form only reads the numbers; the ranges, the water check (FR-71), the
 * active voyage and the FR-80 confirmation are the service's job. Pure (no Swing), unit-tested.
 *
 * @param position the position the operator clicked on the map (users never type coordinates)
 * @param speedKnots the speed in knots
 * @param fuelT the fuel on board in tons
 * @param status the voyage status to set, or {@code null} to keep it
 */
public record ProgressRequest(GeoPoint position, double speedKnots, double fuelT, VoyageStatus status) {

    /** The voyage status choices of the form: the service accepts In Transit or Held, or no change. */
    public enum StatusChoice {
        /** Leave the status as it is. */
        KEEP("Keep as it is", null),
        /** The vessel is under way (continues a held voyage that had started). */
        IN_TRANSIT("In transit", VoyageStatus.IN_TRANSIT),
        /** The vessel waits (holds the voyage). */
        HELD("Held", VoyageStatus.HELD);

        private final String label;
        private final VoyageStatus status;

        StatusChoice(String label, VoyageStatus status) {
            this.label = label;
            this.status = status;
        }

        /**
         * Returns the voyage status this choice sets, or {@code null} for no change.
         *
         * @return the voyage status this choice sets, or {@code null} for no change
         */
        public VoyageStatus status() {
            return status;
        }

        /**
         * Returns the words shown in the choice box.
         *
         * @return the words shown in the choice box
         */
        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * Reads the form.
     *
     * @param position the clicked position, or {@code null} if none was chosen
     * @param speedText the speed as typed
     * @param fuelText the remaining fuel as typed
     * @param choice the chosen voyage status, or {@code null} for no change
     * @return the request
     * @throws ValidationException if no position was chosen or a number is missing or is not a number; the message
     *         says what to correct (NFR-06)
     */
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
