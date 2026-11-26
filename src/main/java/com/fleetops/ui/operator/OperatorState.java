package com.fleetops.ui.operator;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.Vessel;

/**
 * What the Operator screen can offer an account (FR-85): a usable vessel, no linked vessel, or a retired one. For
 * the last two the operator can log in but sees an explanation and no actions. Pure (no Swing), unit-tested.
 *
 * @param kind which of the three cases applies
 * @param vessel the assigned vessel, {@code null} unless {@link Kind#READY}
 * @param message the explanation to show instead of the screen, {@code null} if {@link Kind#READY}
 */
public record OperatorState(Kind kind, Vessel vessel, String message) {

    /** The three cases. */
    public enum Kind {
        /** The account is linked to a vessel that is not retired. */
        READY,
        /** The account is not linked to any vessel. */
        NOT_LINKED,
        /** The account is linked to a retired vessel. */
        RETIRED
    }

    /**
     * Decides the state of an account from the vessel it is linked to.
     *
     * @param vessel the vessel of the account ({@code VesselService.vesselOfOperator}), or {@code null} if none
     * @return the state
     */
    public static OperatorState of(Vessel vessel) {
        if (vessel == null) {
            return new OperatorState(Kind.NOT_LINKED, null, "Your account is not linked to a vessel yet. "
                    + "Please ask an Administrator to link your account to your vessel. Until then there is nothing "
                    + "to show and no action is available.");
        }
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            return new OperatorState(Kind.RETIRED, null, "Your vessel " + vessel.getName() + " is retired. "
                    + "Please ask an Administrator to link your account to another vessel. Until then there is nothing "
                    + "to show and no action is available.");
        }
        return new OperatorState(Kind.READY, vessel, null);
    }

    /**
     * Returns whether the screen shows the vessel and its actions.
     *
     * @return whether the screen shows the vessel and its actions
     */
    public boolean isReady() {
        return kind == Kind.READY;
    }
}
