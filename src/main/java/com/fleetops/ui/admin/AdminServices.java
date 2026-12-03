package com.fleetops.ui.admin;

import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.UserService;
import com.fleetops.service.fleet.ImportService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.VoyageService;
import java.util.Objects;

/** The services used by the Administrator screen. */
public record AdminServices(UserService users, VesselService vessels, PortService ports, ImportService imports,
        RestrictedAreaService areas, AlertService alerts, FuelService fuel, SettingsService settings,
        ReportService reports, VoyageService voyages, MapService map, FleetEventPublisher events,
        AuditService audit) {

    /** Checks that every service is given. */
    public AdminServices {
        Objects.requireNonNull(users, "users");
        Objects.requireNonNull(vessels, "vessels");
        Objects.requireNonNull(ports, "ports");
        Objects.requireNonNull(imports, "imports");
        Objects.requireNonNull(areas, "areas");
        Objects.requireNonNull(alerts, "alerts");
        Objects.requireNonNull(fuel, "fuel");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(reports, "reports");
        Objects.requireNonNull(voyages, "voyages");
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(events, "events");
        Objects.requireNonNull(audit, "audit");
    }
}
