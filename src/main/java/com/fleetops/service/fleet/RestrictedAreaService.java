package com.fleetops.service.fleet;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.GeoPolygon;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ValidationException;
import com.fleetops.exception.VesselsInsideAreaException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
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
 *
 * <p>FR-66: "When an Administrator creates, edits or activates a restricted area that already contains
 * one or more vessels, the system shall list the affected vessels and ask for confirmation before
 * applying the change." Creating, editing (whether the area is active or not) and activating therefore
 * take a {@code confirmed} flag. Without it, and with a vessel that is not retired inside the shape that
 * would be saved, nothing is saved and a {@link VesselsInsideAreaException} lists those vessels.
 * Deactivating and deleting never ask.
 */
public class RestrictedAreaService {

    /** Longest area name; the same as the database column. */
    public static final int MAX_NAME_LENGTH = 100;

    /** Longest description; the same as the database column. */
    public static final int MAX_DESCRIPTION_LENGTH = 255;

    private final RestrictedAreaRepository areas;
    private final VesselRepository vessels;
    private final AuthService auth;
    private final FleetEventPublisher events;

    /**
     * Creates the service.
     *
     * @param areas where restricted areas are stored
     * @param vessels used to find the vessels inside an area before it is applied (FR-66)
     * @param auth tells who is logged in
     * @param events told when an area changes, so that voyages can be re-checked
     */
    public RestrictedAreaService(RestrictedAreaRepository areas, VesselRepository vessels, AuthService auth,
            FleetEventPublisher events) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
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
     * @param confirmed {@code true} if the Administrator confirmed the vessels inside the area (FR-66)
     * @return the saved area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field is missing or too long, the name is taken or the polygon is not valid
     * @throws VesselsInsideAreaException if vessels are inside the area and {@code confirmed} is {@code false}
     */
    public RestrictedArea createArea(String name, String description, RiskLevel riskLevel, List<GeoPoint> vertices,
            boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String checkedName = checkName(name, 0);
        String checkedDescription = Inputs.optionalText(description, "description", "The description", MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(riskLevel);
        List<GeoPoint> checkedVertices = checkVertices(vertices);
        requireConfirmation(checkedName, checkedVertices, confirmed);
        RestrictedArea saved = areas.save(new RestrictedArea(checkedName, checkedDescription, checkedRisk, admin, checkedVertices));
        publishChange(saved);
        return saved;
    }

    /**
     * Changes the shape and details of a restricted area (FR-18): name, description, risk level and
     * corners. Whether the area is active is not changed here; use {@link #setActive(int, boolean, boolean)}.
     * FR-66 applies to every edit, of an active or an inactive area, and looks at the new shape.
     *
     * <p>{@code area} should be the object the user loaded and edited. Its version is used to detect
     * that someone else saved the area in the meantime (FR-83).
     *
     * @param area the edited area; its id says which area is changed
     * @param confirmed {@code true} if the Administrator confirmed the vessels inside the area (FR-66)
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException as for {@link #createArea}, or if the area no longer exists
     * @throws VesselsInsideAreaException if vessels are inside the new shape and {@code confirmed} is {@code false}
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the area meanwhile
     */
    public void update(RestrictedArea area, boolean confirmed) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(area, "area");
        RestrictedArea stored = load(area.getAreaId());
        String checkedName = checkName(area.getName(), stored.getAreaId());
        String checkedDescription = Inputs.optionalText(area.getDescription(), "description", "The description",
                MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(area.getRiskLevel());
        List<GeoPoint> checkedVertices = checkVertices(area.getVertices());
        requireConfirmation(checkedName, checkedVertices, confirmed);
        stored.setName(checkedName);
        stored.setDescription(checkedDescription);
        stored.setRiskLevel(checkedRisk);
        stored.setVertices(checkedVertices);
        stored.setVersion(area.getVersion());
        publishChange(areas.save(stored));
    }

    /**
     * Activates or deactivates a restricted area (FR-19). Only active areas are used in route calculation
     * and conflict checks. Nothing happens if the area already has the wanted state. Activating an area
     * with vessels inside needs the confirmation of FR-66; deactivating never does.
     *
     * @param areaId the id of the area
     * @param active {@code true} to activate, {@code false} to deactivate
     * @param confirmed {@code true} if the Administrator confirmed the vessels inside the area (FR-66);
     *        ignored when deactivating
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the area does not exist
     * @throws VesselsInsideAreaException if vessels are inside the area, it is being activated and
     *         {@code confirmed} is {@code false}
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the area meanwhile
     */
    public void setActive(int areaId, boolean active, boolean confirmed) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        RestrictedArea area = load(areaId);
        if (area.isActive() == active) {
            return;
        }
        if (active) {
            requireConfirmation(area.getName(), area.getVertices(), confirmed);
            area.activate();
        } else {
            area.deactivate();
        }
        publishChange(areas.save(area));
    }

    /**
     * Deletes a restricted area (FR-20). The caller is expected to have asked the user to confirm.
     * Alerts that refer to the area are kept in the history; they just no longer point to an area.
     * The published event carries the deleted area, so voyages that were blocked by it can be re-checked.
     *
     * @param areaId the id of the area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the area does not exist
     */
    public void delete(int areaId) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        RestrictedArea area = load(areaId);
        areas.delete(areaId);
        publishChange(area);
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

    /**
     * FR-66: throws if the change is not confirmed and a vessel that is not retired lies inside the shape.
     */
    private void requireConfirmation(String name, List<GeoPoint> vertices, boolean confirmed) {
        if (confirmed) {
            return;
        }
        GeoPolygon shape = new GeoPolygon(vertices);
        List<String> inside = vessels.findAll().stream()
                .filter(v -> v.getStatus() != VesselStatus.RETIRED && v.getPosition() != null)
                .filter(v -> shape.contains(v.getPosition()))
                .sorted(Comparator.comparing(Vessel::getCode, String.CASE_INSENSITIVE_ORDER))
                .map(RestrictedAreaService::describe)
                .toList();
        if (!inside.isEmpty()) {
            throw new VesselsInsideAreaException(name, inside);
        }
    }

    private static String describe(Vessel vessel) {
        GeoPoint p = vessel.getPosition();
        return String.format(Locale.ROOT, "%s %s (%s) at %.2f %s, %.2f %s", vessel.getCode(), vessel.getName(),
                statusText(vessel.getStatus()), Math.abs(p.getLat()), p.getLat() < 0 ? "S" : "N",
                Math.abs(p.getLng()), p.getLng() < 0 ? "W" : "E");
    }

    private static String statusText(VesselStatus status) {
        String words = status.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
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
