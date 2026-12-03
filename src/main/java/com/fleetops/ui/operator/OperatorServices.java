package com.fleetops.ui.operator;

import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.VoyageService;
import java.util.Objects;

/** The services the Operator screen uses. */
public record OperatorServices(VesselService vessels, VoyageService voyages, FuelService fuel,
        IncidentService incidents, ChatService chat, MapService map, FleetEventPublisher events) {

    /** Checks that every service is given. */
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
