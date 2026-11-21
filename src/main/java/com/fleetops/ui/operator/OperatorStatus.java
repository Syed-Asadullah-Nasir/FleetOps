package com.fleetops.ui.operator;

import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.ui.dispatcher.DispatcherText;
import com.fleetops.ui.map.MapFormat;

/**
 * The texts of the Operator's status panel (FR-51, FR-55): where the vessel is, its speed, fuel, destination,
 * voyage status and estimated arrival, with the same wording and docked rules the Dispatcher sees (an "At port"
 * location, the blue docked sentence, "At destination", "waiting for a route"). Pure (no Swing), unit-tested.
 *
 * @param title the vessel as in lists, for example "MV-9 Iris"
 * @param cargo the cargo type
 * @param position the position, for example "28.20°N, 50.30°E"
 * @param speed the speed, for example "13 kn"
 * @param heading the heading, for example "175°"
 * @param destination the destination port, or "No active voyage"
 * @param voyageStatus the voyage status as the Dispatcher sees it, or "No active voyage"
 * @param voyageProblem whether the voyage status is shown as a problem (red)
 * @param eta the estimated arrival, or "-"
 * @param fuel the fuel on board, for example "7,800 t"
 * @param fuelFraction the fuel as a share of the tank from 0 to 1, or -1 if the tank capacity is not known
 * @param fuelLow whether the vessel is low on fuel (the droplet on the map)
 * @param location where the vessel is, for example "At sea" or "At port Doha"
 * @param locationWarns whether the location is shown as a warning (a port inside an active restricted area)
 * @param docked the sentence that says why the vessel is docked, or {@code null}
 * @param state the colour state of the marker as in the legend, or "-" while the map has not loaded
 */
public record OperatorStatus(String title, String cargo, String position, String speed, String heading,
        String destination, String voyageStatus, boolean voyageProblem, String eta, String fuel, double fuelFraction,
        boolean fuelLow, String location, boolean locationWarns, String docked, String state) {

    /** Shown while the vessel has no active voyage. */
    public static final String NO_VOYAGE = "No active voyage";

    /**
     * Builds the status of the operator's vessel.
     *
     * @param vessel the assigned vessel
     * @param voyage its active voyage, or {@code null}
     * @param mark the vessel as the map shows it (marker colour, port, docked state), or {@code null} while the map
     *        has not loaded
     * @return the texts
     */
    public static OperatorStatus of(Vessel vessel, Voyage voyage, VesselMark mark) {
        Double capacity = vessel.getFuelCapacityT();
        double fraction = capacity == null || capacity <= 0 ? -1
                : Math.max(0, Math.min(1, vessel.getFuelCurrentT() / capacity));
        boolean finished = voyage != null && DispatcherText.finished(voyage);
        Voyage shown = finished ? null : voyage;
        return new OperatorStatus(DispatcherText.vessel(vessel), vessel.getCargoType(),
                vessel.getPosition() == null ? "-" : MapFormat.position(vessel.getPosition()),
                MapFormat.speed(vessel.getSpeedKnots()), MapFormat.heading(vessel.getHeading()),
                shown == null || shown.getDestination() == null ? NO_VOYAGE : shown.getDestination().getName(),
                shown == null ? NO_VOYAGE : DispatcherText.status(shown, mark),
                shown != null && DispatcherText.statusIsProblem(shown, mark),
                shown == null ? "-" : DispatcherText.eta(shown), MapFormat.fuel(vessel.getFuelCurrentT()), fraction,
                mark != null && mark.lowFuel(), mark == null ? "-" : MapFormat.location(mark),
                mark != null && MapFormat.locationWarns(mark), mark == null ? null : MapFormat.docked(mark),
                mark == null ? "-" : DispatcherText.state(mark.state()));
    }
}
