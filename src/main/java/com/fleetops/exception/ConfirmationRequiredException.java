package com.fleetops.exception;

import java.util.Locale;

/**
 * A progress update moves the vessel farther from its previous position than it could have travelled at
 * its speed in the elapsed time (FR-80). Nothing was saved; the Vessel Operator is asked to confirm the
 * position, and the update is then sent again as confirmed.
 */
public class ConfirmationRequiredException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** How far the new position is from the previous one, in nautical miles. */
    private final double distanceNm;

    /** How far the vessel could have travelled in the elapsed time, in nautical miles. */
    private final double limitNm;

    /**
     * Creates the exception.
     *
     * @param distanceNm how far the new position is from the previous one
     * @param limitNm how far the vessel could have travelled in the elapsed time
     */
    public ConfirmationRequiredException(double distanceNm, double limitNm) {
        super(String.format(Locale.ROOT, "The new position is %.1f NM from the previous one, but the vessel could only "
                + "have travelled %.1f NM since then. Please confirm that the position is correct.", distanceNm, limitNm));
        this.distanceNm = distanceNm;
        this.limitNm = limitNm;
    }

    /**
     * Returns how far the new position is from the previous one.
     *
     * @return the distance in nautical miles
     */
    public double getDistanceNm() {
        return distanceNm;
    }

    /**
     * Returns how far the vessel could have travelled in the elapsed time.
     *
     * @return the limit in nautical miles
     */
    public double getLimitNm() {
        return limitNm;
    }
}
