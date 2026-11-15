package com.fleetops.service.fleet;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Manages ports and the navigable water (FR-12, FR-16).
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

    private final PortRepository ports;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param ports where ports and the navigable water are stored
     * @param auth tells who is logged in
     */
    public PortService(PortRepository ports, AuthService auth) {
        this.ports = Objects.requireNonNull(ports, "ports");
        this.auth = Objects.requireNonNull(auth, "auth");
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
