package com.fleetops.service.fleet;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Manages restricted areas (FR-17 to FR-22).
 *
 * <p>Creating, changing, activating, deactivating and deleting areas is for the Administrator. Every
 * logged-in user may read the active areas, because every role sees them on the map (FR-22). Each
 * method checks the role itself (NFR-11).
 *
 * <p>Whenever an area is created, changed, activated, deactivated or deleted, the service publishes a
 * {@link FleetEventType#ZONE_CHANGED} event with the area as payload. The conflict detection listens to
 * it and re-checks the planned and in-transit voyages (FR-21).
 */
public class RestrictedAreaService {

    /** Longest area name; the same as the database column. */
    public static final int MAX_NAME_LENGTH = 100;

    /** Longest description; the same as the database column. */
    public static final int MAX_DESCRIPTION_LENGTH = 255;

    private final RestrictedAreaRepository areas;
    private final AuthService auth;
    private final FleetEventPublisher events;

    /**
     * Creates the service.
     *
     * @param areas where restricted areas are stored
     * @param auth tells who is logged in
     * @param events told when an area changes, so that voyages can be re-checked
     */
    public RestrictedAreaService(RestrictedAreaRepository areas, AuthService auth, FleetEventPublisher events) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.events = Objects.requireNonNull(events, "events");
    }

    /**
     * Creates an active restricted area from a polygon drawn on the map (FR-17).
     *
     * @param name the unique name
     * @param description what the area is for; may be empty
     * @param riskLevel the risk level
     * @param vertices the corners of the polygon, at least 3 points, edges must not cross (FR-72)
     * @return the saved area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field is missing or too long, the name is taken or the polygon is not valid
     */
    public RestrictedArea createArea(String name, String description, RiskLevel riskLevel, List<GeoPoint> vertices) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String checkedName = checkName(name, 0);
        String checkedDescription = Inputs.optionalText(description, "description", "The description", MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(riskLevel);
        List<GeoPoint> checkedVertices = checkVertices(vertices);
        RestrictedArea saved = areas.save(new RestrictedArea(checkedName, checkedDescription, checkedRisk, admin, checkedVertices));
        publishChange(saved);
        return saved;
    }

    /**
     * Returns the active restricted areas, the only ones used in route calculation and conflict checks
     * (FR-19), with their names and risk levels for the map (FR-22).
     *
     * @return the active areas ordered by id, possibly empty
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<RestrictedArea> getActiveAreas() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return areas.findActive();
    }

    /**
     * Returns all restricted areas, active or not, so that the Administrator can edit and reactivate them.
     *
     * @return the areas ordered by name
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public List<RestrictedArea> listAreas() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return areas.findAll().stream()
                .sorted(Comparator.comparing(RestrictedArea::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Returns one restricted area.
     *
     * @param areaId the id of the area
     * @return the area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the area does not exist
     */
    public RestrictedArea getArea(int areaId) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return load(areaId);
    }

    private RestrictedArea load(int areaId) {
        return areas.findById(areaId)
                .orElseThrow(() -> new ValidationException("areaId", "The restricted area no longer exists. Please reload the list."));
    }

    private String checkName(String name, int ownId) {
        String trimmed = Inputs.text(name, "name", "An area name", MAX_NAME_LENGTH);
        boolean taken = areas.findAll().stream()
                .anyMatch(a -> a.getAreaId() != ownId && a.getName().equalsIgnoreCase(trimmed));
        if (taken) {
            throw new ValidationException("name", "A restricted area named " + trimmed + " already exists.");
        }
        return trimmed;
    }

    private static RiskLevel checkRisk(RiskLevel riskLevel) {
        if (riskLevel == null) {
            throw new ValidationException("riskLevel", "Please choose a risk level.");
        }
        return riskLevel;
    }

    private static List<GeoPoint> checkVertices(List<GeoPoint> vertices) {
        if (vertices == null) {
            throw new ValidationException("vertices", "Please draw the area on the map.");
        }
        PolygonValidator.validate(vertices, false, "vertices");
        return List.copyOf(vertices);
    }

    private void publishChange(RestrictedArea area) {
        events.publish(new FleetEvent(FleetEventType.ZONE_CHANGED, area));
    }
}
