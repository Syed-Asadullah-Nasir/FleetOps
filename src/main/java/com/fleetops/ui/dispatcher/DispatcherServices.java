package com.fleetops.ui.dispatcher;

import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.SimulationService;
import com.fleetops.service.voyage.VoyageService;
import java.util.Objects;

/**
 * The services the Dispatcher screen uses. {@code Main} builds it from the application context, so the
 * screen never sees the context, a repository or Hibernate. Every rule and permission is checked by the
 * services themselves (NFR-11); the screen only shows their results.
 *
 * @param voyages planning, routing actions and the voyage list (FR-23 to FR-32, FR-68, FR-73)
 * @param vessels the vessels that can be planned (FR-23)
 * @param ports the ports for origin and destination (FR-23)
 * @param alerts the active alerts and acting on them (FR-41, FR-42)
 * @param incidents the incidents and help requests (FR-49, FR-50, FR-82)
 * @param chat the messages with the vessels (FR-48)
 * @param simulation the simulated clock (FR-57)
 * @param map the data of the live map and the fleet status table (FR-53 to FR-56)
 * @param reports the voyage reports (FR-61, FR-62)
 * @param events where the services announce changes (FR-43, NFR-02)
 */
public record DispatcherServices(VoyageService voyages, VesselService vessels, PortService ports, AlertService alerts,
        IncidentService incidents, ChatService chat, SimulationService simulation, MapService map, ReportService reports,
        FleetEventPublisher events) {

    /**
     * Checks that every service is given.
     *
     * @throws NullPointerException if a service is {@code null}
     */
    public DispatcherServices {
        Objects.requireNonNull(voyages, "voyages");
        Objects.requireNonNull(vessels, "vessels");
        Objects.requireNonNull(ports, "ports");
        Objects.requireNonNull(alerts, "alerts");
        Objects.requireNonNull(incidents, "incidents");
        Objects.requireNonNull(chat, "chat");
        Objects.requireNonNull(simulation, "simulation");
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(reports, "reports");
        Objects.requireNonNull(events, "events");
    }
}
