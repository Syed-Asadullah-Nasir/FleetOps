package com.fleetops.service.voyage;

/**
 * The result of a fuel check for one route (FR-34, FR-35, FR-37): how much fuel the route needs, how much
 * must stay in the tanks as reserve, and what the vessel has on board.
 *
 * <p>The fuel is sufficient when the fuel on board covers the estimate plus the reserve. Otherwise the
 * shortfall says how many tons are missing.
 *
 * @param estimateT the estimated fuel for the route in tons
 * @param reserveT the required minimum reserve in tons
 * @param onBoardT the fuel on board in tons
 */
public record FuelCheck(double estimateT, double reserveT, double onBoardT) {

    /**
     * Returns the fuel the vessel must have: the estimate plus the reserve.
     *
     * @return the required fuel in tons
     */
    public double requiredT() {
        return estimateT + reserveT;
    }

    /**
     * Tells whether the fuel on board covers the estimate plus the reserve.
     *
     * @return {@code true} if the fuel is sufficient
     */
    public boolean isSufficient() {
        return onBoardT >= requiredT();
    }

    /**
     * Returns the fuel that is missing.
     *
     * @return the shortfall in tons, 0 if the fuel is sufficient
     */
    public double shortfallT() {
        return Math.max(0.0, requiredT() - onBoardT);
    }
}
