package com.fleetops.service.fleet;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.PortInUseException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Manages ports and the navigable water (FR-12, FR-16). */
public class PortService {

    public static final int MAX_CODE_LENGTH = 20;
    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_COUNTRY_LENGTH = 60;
    public static final int MAX_AREA_NAME_LENGTH = 100;
    public static final String ACTION_UPDATE = "UPDATE";

    private final PortRepository ports;
    private final AuthService auth;
    private final PositionCheck positions;
    private final VoyageRepository voyages;
    private final AuditService audit;
    private final UnitOfWork work;
    private final FleetEventPublisher events;

    /** Creates the service with everything a port edit needs. */
    public PortService(PortRepository ports, AuthService auth, PositionCheck positions, VoyageRepository voyages,
            AuditService audit, UnitOfWork work, FleetEventPublisher events) {
        this.ports = Objects.requireNonNull(ports, "ports");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** Adds an active port. */
    public Port addPort(Port port) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(port, "port");
        String code = Inputs.text(port.getCode(), "code", "A port ID", MAX_CODE_LENGTH);
        String name = Inputs.text(port.getName(), "name", "A port name", MAX_NAME_LENGTH);
        String country = Inputs.optionalText(port.getCountry(), "country", "The country", MAX_COUNTRY_LENGTH);
        if (port.getLocation() == null) {
            throw new ValidationException("location", "Please choose the port position on the map.");
        }
        if (ports.findByCode(code) != null) {
            throw new ValidationException("code", "A port with the ID " + code + " already exists.");
        }
        if (ports.findByName(name) != null) {
            throw new ValidationException("name", "A port named " + name + " already exists.");
        }
        return ports.save(new Port(code, name, country, port.getLocation()));
    }

    /** Changes a port's name, country and location (approved extension "Edit ports"). */
    public Port updatePort(int portId, String name, String country, GeoPoint location, boolean confirmed) {
        User actor = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Port port = ports.findById(portId)
                .orElseThrow(() -> new ValidationException("portId", "This port does not exist."));
        String newName = Inputs.text(name, "name", "A port name", MAX_NAME_LENGTH);
        String newCountry = Inputs.optionalText(country, "country", "The country", MAX_COUNTRY_LENGTH);
        if (location == null) {
            throw new ValidationException("location", "Please choose the port position on the map.");
        }
        Port sameName = ports.findByName(newName);
        if (sameName != null && sameName.getPortId() != portId) {
            throw new ValidationException("name", "A port named " + newName + " already exists.");
        }
        boolean moved = !location.equals(port.getLocation());
        if (moved) {
            requireInWater(location);
            List<String> using = voyagesUsing(portId);
            if (!using.isEmpty() && !confirmed) {
                throw new PortInUseException(newName, using);
            }
        }
        String before = describe(port);
        port.setName(newName);
        port.setCountry(newCountry);
        port.setLocation(location);
        String after = describe(port);
        Port saved = work.inTransaction(() -> {
            Port stored = ports.save(port);
            if (!before.equals(after)) {
                audit.record(actor, AuditEntityType.PORT, portId, ACTION_UPDATE, before, after);
            }
            return stored;
        });
        if (moved) {
            events.publish(new FleetEvent(FleetEventType.PORT_CHANGED, saved));
        }
        return saved;
    }

    private void requireInWater(GeoPoint location) {
        NavigableArea area = ports.getNavigableArea();
        if (area != null && !positions.isInWater(area, location, positions.toleranceNm())) {
            throw new ValidationException("location", String.format(Locale.ROOT,
                    "This position is %.1f NM outside the navigable water (tolerance %.1f NM). Please pick a "
                            + "position on the water.", positions.distanceOutsideNm(area, location), positions.toleranceNm()));
        }
    }

    private List<String> voyagesUsing(int portId) {
        return voyages.findActive().stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .filter(v -> (v.getOrigin() != null && v.getOrigin().getPortId() == portId)
                        || v.getDestination().getPortId() == portId)
                .map(PortService::line)
                .toList();
    }

    private static String line(Voyage v) {
        String from = v.getOrigin() == null ? "current position" : v.getOrigin().getName();
        String status = v.getStatus().name().charAt(0) + v.getStatus().name().substring(1).toLowerCase(Locale.ROOT)
                .replace('_', ' ');
        return "V-" + v.getVoyageId() + " " + v.getVessel().getCode() + " " + v.getVessel().getName() + ": " + from
                + " to " + v.getDestination().getName() + " (" + status + ")";
    }

    private static String describe(Port port) {
        GeoPoint at = port.getLocation();
        return port.getName() + ", " + (port.getCountry() == null ? "-" : port.getCountry()) + ", "
                + String.format(Locale.ROOT, "%.4f,%.4f", at.lat(), at.lng());
    }

    /** Returns all ports with their names and coordinates (FR-16). */
    public List<Port> listPorts() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.DISPATCHER);
        return ports.findAll().stream().sorted(Comparator.comparing(Port::getName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Returns the navigable water, for example to draw the map. */
    public NavigableArea getNavigableArea() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return ports.getNavigableArea();
    }

    /** Replaces the navigable water. */
    public void updateNavigableArea(NavigableArea navigableArea) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(navigableArea, "navigableArea");
        String name = Inputs.text(navigableArea.getName(), "name", "A name", MAX_AREA_NAME_LENGTH);
        PolygonValidator.validate(navigableArea.getVertices(), false, "vertices");
        NavigableArea stored = ports.getNavigableArea();
        NavigableArea target = stored != null && navigableArea.getAreaId() == 0 ? stored : navigableArea;
        target.setName(name);
        target.setVertices(navigableArea.getVertices());
        ports.saveNavigableArea(target);
    }
}
