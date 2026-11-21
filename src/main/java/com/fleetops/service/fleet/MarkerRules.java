package com.fleetops.service.fleet;

import com.fleetops.service.fleet.MapSnapshot.VesselState;

/**
 * Decides how a vessel's map marker looks: its colour says what the Dispatcher must do (FR-54), and two small
 * badges add facts that the colour cannot show. Pure, unit-tested; {@link MapService} gathers the facts.
 *
 * <p>Colour, the first rule that applies wins:
 * <ol>
 *   <li>help requested (blue);</li>
 *   <li>inside an active restricted area, docked or at sea: the blocked colour (red), because FR-67 takes
 *       precedence over the other marker colours;</li>
 *   <li>low fuel (orange);</li>
 *   <li>sheltering (violet): at a port that is not its destination, with a voyage that still has to go there
 *       and is waiting (no route, held or diverted);</li>
 *   <li>route blocked (red): a voyage without a route or an open route or zone alert, unless the vessel is
 *       already at its destination port;</li>
 *   <li>normal (green), which includes a vessel that has arrived at its destination port.</li>
 * </ol>
 * Badges: an anchor when the vessel is at a port, a droplet whenever it is low on fuel, inside or outside a
 * zone. Nothing here changes alerts or service statuses; it is display only.
 */
public final class MarkerRules {

    private MarkerRules() {
    }

    /**
     * What is known about a vessel for its marker.
     *
     * @param helpRequested an open help request or help-request alert
     * @param insideActiveZone its position lies inside an active restricted area
     * @param lowFuel a failed fuel check, an open low-fuel alert or no fuel on board
     * @param blocked a voyage without a route, or an open no-route, zone-conflict or inside-zone alert
     * @param atPort it is within the position tolerance of a port
     * @param atDestinationPort that port is the destination of its active voyage
     * @param voyageWaiting it has an active voyage that waits: no route, held or diverted
     */
    public record Facts(boolean helpRequested, boolean insideActiveZone, boolean lowFuel, boolean blocked,
            boolean atPort, boolean atDestinationPort, boolean voyageWaiting) {
    }

    /**
     * The marker of a vessel.
     *
     * @param state the colour state
     * @param anchor whether the anchor badge is drawn (the vessel is at a port)
     * @param droplet whether the low-fuel droplet badge is drawn
     */
    public record Marker(VesselState state, boolean anchor, boolean droplet) {
    }

    /**
     * Works out a marker.
     *
     * @param facts what is known about the vessel
     * @return its colour state and badges
     */
    public static Marker marker(Facts facts) {
        return new Marker(state(facts), facts.atPort(), facts.lowFuel());
    }

    /**
     * Works out the colour state alone; see the class description for the order.
     *
     * @param facts what is known about the vessel
     * @return the colour state
     */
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

    /**
     * How urgent a colour state is for the Dispatcher; higher is more urgent. Help requested, then red (inside
     * an active area or blocked), low fuel, waiting at a port, then normal. This is the order of
     * {@link #state(Facts)}, applied to finished states, and it colours the border of a port's chip on the
     * zoomed-out map.
     *
     * @param state a colour state
     * @return the urgency, 0 for normal
     */
    public static int urgency(VesselState state) {
        return switch (state) {
            case HELP_REQUESTED -> 4;
            case ROUTE_BLOCKED -> 3;
            case LOW_FUEL -> 2;
            case SHELTERING -> 1;
            case NORMAL -> 0;
        };
    }

    /**
     * The most urgent of several colour states, for example the states of all vessels at one port.
     *
     * @param states the states
     * @return the most urgent state; {@link VesselState#NORMAL} for none
     */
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
