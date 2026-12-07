package com.fleetops.service.voyage;

/** Result of a fuel check for one route (FR-34, FR-35, FR-37). */
public record FuelCheck(double estimateT, double reserveT, double onBoardT) {

    /** Returns the fuel the vessel must have: the estimate plus the reserve. */
    public double requiredT() {
        return estimateT + reserveT;
    }

    /** Tells whether the fuel on board covers the estimate plus the reserve. */
    public boolean isSufficient() {
        return onBoardT >= requiredT();
    }

    /** Returns the fuel that is missing. */
    public double shortfallT() {
        return Math.max(0.0, requiredT() - onBoardT);
    }
}
