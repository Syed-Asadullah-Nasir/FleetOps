package com.fleetops.ui.operator;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.Vessel;

/** What the Operator screen can offer an account (FR-85): a usable vessel, no linked vessel, or a retired one. */
public record OperatorState(Kind kind, Vessel vessel, String message) {

    /** The three cases. */
    public enum Kind {
        READY,
        NOT_LINKED,
        RETIRED
    }

    /** Decides the state of an account from the vessel it is linked to. */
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

    /** Returns whether the screen shows the vessel and its actions. */
    public boolean isReady() {
        return kind == Kind.READY;
    }
}
