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

/**
 * Manages ports and the navigable water (FR-12, FR-16), and lets the Administrator edit a port (approved extension
 * "Edit ports": name, country and location; the port ID stays).
 *
 * <p>Adding ports and changing the navigable water is for the Administrator; Administrators and
 * Dispatchers may list the ports; every logged-in user may read the navigable water, because every
 * role sees the map. Each method checks the role itself (NFR-11).
 */
public class PortService {

    /** Longest port ID; the same as the database column. */
    public static final int MAX_CODE_LENGTH = 20;

    /** Longest port name; the same as the database column. */
    public static final int MAX_NAME_LENGTH = 80;

    /** Longest country name; the same as the database column. */
    public static final int MAX_COUNTRY_LENGTH = 60;

    /** Longest name of the navigable area; the same as the database column. */
    public static final int MAX_AREA_NAME_LENGTH = 100;

    /** Audit action of a port edit. */
    public static final String ACTION_UPDATE = "UPDATE";

    private final PortRepository ports;
    private final AuthService auth;
    private final PositionCheck positions;
    private final VoyageRepository voyages;
    private final AuditService audit;
    private final UnitOfWork work;
    private final FleetEventPublisher events;

    /**
     * Creates the service with everything a port edit needs.
     *
     * @param ports where ports and the navigable water are stored
     * @param auth tells who is logged in
     * @param positions checks that a moved port lies in the navigable water (FR-14 tolerance)
     * @param voyages finds the unfinished voyages that use a port
     * @param audit records each edit (NFR-13)
     * @param work saves an edit and its audit entry together (NFR-07)
     * @param events announces a moved port, so voyages and the map follow ({@link FleetEventType#PORT_CHANGED})
     */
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

    /**
     * Adds an active port. Only the code, name, country and location of {@code port} are used.
     *
     * @param port the new port; the country may be empty
     * @return the saved port
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field is missing or too long, or the ID or name is taken
     */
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

    /**
     * Changes a port's name, country and location (approved extension "Edit ports"). The port ID cannot be changed,
     * so it stays unique. The name must stay unique and the location must lie in the navigable water within the
     * position tolerance (FR-14), as for an imported port; without navigable water any position is accepted. If the
     * port moves and unfinished voyages use it as origin or destination, nothing is saved unless {@code confirmed}:
     * a {@link PortInUseException} lists them (the same pattern as FR-66). A saved move is announced with
     * {@link FleetEventType#PORT_CHANGED}, so those voyages are recalculated and the map is drawn again. Each edit is
     * audited with the old and new values (NFR-13).
     *
     * @param portId the port
     * @param name the new name
     * @param country the new country, or empty
     * @param location the new location, picked on the map
     * @param confirmed {@code true} when the Administrator confirmed moving a port that voyages use
     * @return the saved port
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator (NFR-11)
     * @throws ValidationException if the port does not exist, a field is missing or too long, the name is taken, or
     *         the location is outside the navigable water
     * @throws PortInUseException if the port moves, voyages use it and the move is not confirmed
     */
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

    /** The unfinished voyages that start or end at a port, one line each. */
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

    /** For the audit log, for example "Doha, Qatar, 25.46,51.95" (cut to the column size by the audit service). */
    private static String describe(Port port) {
        GeoPoint at = port.getLocation();
        return port.getName() + ", " + (port.getCountry() == null ? "-" : port.getCountry()) + ", "
                + String.format(Locale.ROOT, "%.4f,%.4f", at.lat(), at.lng());
    }

    /**
     * Returns all ports with their names and coordinates (FR-16).
     *
     * @return the ports ordered by name
     * @throws com.fleetops.exception.AccessDeniedException if the current user is neither Administrator nor Dispatcher
     */
    public List<Port> listPorts() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.DISPATCHER);
        return ports.findAll().stream().sorted(Comparator.comparing(Port::getName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /**
     * Returns the navigable water, for example to draw the map.
     *
     * @return the navigable area, or {@code null} if none has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public NavigableArea getNavigableArea() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return ports.getNavigableArea();
    }

    /**
     * Replaces the navigable water. There is only one: if one is already stored, it is updated with
     * the name and corners of {@code navigableArea}. The polygon must have at least three points, no
     * crossing edges and no spike (FR-13).
     *
     * @param navigableArea the new name and corners
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the name is missing or the polygon is not valid
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the area meanwhile
     */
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
