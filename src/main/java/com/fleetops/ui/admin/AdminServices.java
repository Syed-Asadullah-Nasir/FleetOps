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

/**
 * The services the Administrator screen uses, handed over in one piece so that {@link AdminPanel} does not
 * need a constructor with twelve parameters. The screen only calls these services; it never sees a
 * repository, Hibernate or the composition root. Every service checks the role itself (NFR-11).
 *
 * @param users user accounts (FR-03 to FR-05, FR-84)
 * @param vessels vessels (FR-07 to FR-10, FR-71, FR-76)
 * @param ports ports (FR-16)
 * @param imports the fleet file import (FR-11 to FR-15, FR-86)
 * @param areas restricted areas (FR-17 to FR-21, FR-66)
 * @param alerts alert rules (FR-40, FR-82)
 * @param fuel fuel settings (FR-33)
 * @param settings the position tolerance and settings snapshots (FR-14, FR-63 to FR-65, FR-89)
 * @param reports voyage and period reports (FR-61, FR-62, FR-65, FR-88)
 * @param voyages the voyages to choose for a voyage report (FR-61)
 * @param map what the live map draws
 * @param events the events the live map listens to while it is shown
 * @param audit the audit log, for the Audit Log tab (NFR-13)
 */
public record AdminServices(UserService users, VesselService vessels, PortService ports, ImportService imports,
        RestrictedAreaService areas, AlertService alerts, FuelService fuel, SettingsService settings,
        ReportService reports, VoyageService voyages, MapService map, FleetEventPublisher events,
        AuditService audit) {

    /**
     * Checks that every service is given.
     *
     * @throws NullPointerException if a service is {@code null}
     */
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
