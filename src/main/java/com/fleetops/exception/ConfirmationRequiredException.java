package com.fleetops.exception;

import java.util.Locale;

/** A progress update moves the vessel farther than it could have travelled (FR-80). */
public class ConfirmationRequiredException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final double distanceNm;
    private final double limitNm;

    /** Creates the exception. */
    public ConfirmationRequiredException(double distanceNm, double limitNm) {
        super(String.format(Locale.ROOT, "The new position is %.1f NM from the previous one, but the vessel could only "
                + "have travelled %.1f NM since then. Please confirm that the position is correct.", distanceNm, limitNm));
        this.distanceNm = distanceNm;
        this.limitNm = limitNm;
    }

    /** Returns how far the new position is from the previous one. */
    public double getDistanceNm() {
        return distanceNm;
    }

    /** Returns how far the vessel could have travelled in the elapsed time. */
    public double getLimitNm() {
        return limitNm;
    }
}
