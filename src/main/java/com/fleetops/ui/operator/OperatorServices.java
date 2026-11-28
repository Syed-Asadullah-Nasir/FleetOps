package com.fleetops.ui.operator;

import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.VoyageService;
import java.util.Objects;

/**
 * The services the Operator screen uses. {@code Main} builds it from the application context, so the screen never
 * sees the context, a repository or Hibernate. Every rule and permission is checked by the services themselves
 * (NFR-11): an operator sees and changes only the vessel linked to the account; the screen only shows results.
 *
 * @param vessels the operator's own vessel (FR-05, FR-85)
 * @param voyages the progress update and the active voyage (FR-58, FR-51)
 * @param fuel the fuel reserve and the range of the fuel above it, the same numbers the Dispatcher sees (FR-33,
 *        FR-34)
 * @param incidents reporting incidents, requesting assistance, own reports (FR-45, FR-46, FR-51)
 * @param chat the messages with the Dispatchers (FR-48)
 * @param map the data of the live map, filtered to the own vessel (FR-60)
 * @param events where the services, and the change poller for other windows, announce changes (FR-43, NFR-02)
 */
public record OperatorServices(VesselService vessels, VoyageService voyages, FuelService fuel,
        IncidentService incidents, ChatService chat, MapService map, FleetEventPublisher events) {

    /**
     * Checks that every service is given.
     *
     * @throws NullPointerException if a service is {@code null}
     */
    public OperatorServices {
        Objects.requireNonNull(vessels, "vessels");
        Objects.requireNonNull(voyages, "voyages");
        Objects.requireNonNull(fuel, "fuel");
        Objects.requireNonNull(incidents, "incidents");
        Objects.requireNonNull(chat, "chat");
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(events, "events");
    }
}
