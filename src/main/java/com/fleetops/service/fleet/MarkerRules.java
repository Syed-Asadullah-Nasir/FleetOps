package com.fleetops.service.fleet;

import com.fleetops.service.fleet.MapSnapshot.VesselState;

/** Decides the colour and badges of a vessel's map marker (FR-54). */
public final class MarkerRules {

    private MarkerRules() {
    }

    /** What is known about a vessel for its marker. */
    public record Facts(boolean helpRequested, boolean insideActiveZone, boolean lowFuel, boolean blocked,
            boolean atPort, boolean atDestinationPort, boolean voyageWaiting) {
    }

    /** The marker of a vessel. */
    public record Marker(VesselState state, boolean anchor, boolean droplet) {
    }

    /** Works out a marker. */
    public static Marker marker(Facts facts) {
        return new Marker(state(facts), facts.atPort(), facts.lowFuel());
    }

    /** Works out the colour state alone; see the class description for the order. */
    public static VesselState state(Facts facts) {
        if (facts.helpRequested()) {
            return VesselState.HELP_REQUESTED;
        }
        if (facts.insideActiveZone()) {
            return VesselState.ROUTE_BLOCKED;
        }
        if (facts.lowFuel()) {
            return VesselState.LOW_FUEL;
        }
        if (facts.atPort() && !facts.atDestinationPort() && facts.voyageWaiting()) {
            return VesselState.SHELTERING;
        }
        if (facts.blocked() && !facts.atDestinationPort()) {
            return VesselState.ROUTE_BLOCKED;
        }
        return VesselState.NORMAL;
    }

    /** How urgent a colour state is for the Dispatcher; higher is more urgent. */
    public static int urgency(VesselState state) {
        return switch (state) {
            case HELP_REQUESTED -> 4;
            case ROUTE_BLOCKED -> 3;
            case LOW_FUEL -> 2;
            case SHELTERING -> 1;
            case NORMAL -> 0;
        };
    }

    /** The most urgent of several colour states, for example the states of all vessels at one port. */
    public static VesselState mostUrgent(java.util.Collection<VesselState> states) {
        VesselState best = VesselState.NORMAL;
        for (VesselState state : states) {
            if (urgency(state) > urgency(best)) {
                best = state;
            }
        }
        return best;
    }
}
