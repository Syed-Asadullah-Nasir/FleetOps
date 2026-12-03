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

/** The services the Dispatcher screen uses. */
public record DispatcherServices(VoyageService voyages, VesselService vessels, PortService ports, AlertService alerts,
        IncidentService incidents, ChatService chat, SimulationService simulation, MapService map, ReportService reports,
        FleetEventPublisher events) {

    /** Checks that every service is given. */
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
