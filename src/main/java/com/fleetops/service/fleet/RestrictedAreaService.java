package com.fleetops.service.fleet;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.GeoPolygon;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.OverlappingZoneException;
import com.fleetops.exception.ValidationException;
import com.fleetops.exception.VesselsInsideAreaException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
 *
 * <p>Overlap rule (approved extension "Merge overlapping zones", changes FR-72, which allowed overlaps): an active
 * area may not overlap another active area (their insides meet; touching is allowed; deactivated areas are ignored).
 * Creating an area, editing an active one or activating one that would overlap throws an
 * {@link OverlappingZoneException}; {@link #mergeArea} instead joins the shape and every area it overlaps into one area
 * in one transaction. Areas that already overlap in the stored data are kept until one of them is saved again.
 */
public class RestrictedAreaService {

    /** Longest area name; the same as the database column. */
    public static final int MAX_NAME_LENGTH = 100;

    /** Longest description; the same as the database column. */
    public static final int MAX_DESCRIPTION_LENGTH = 255;

    /** Audit action of a merge; the old value lists the ids of the areas that were joined. */
    public static final String ACTION_MERGE = "MERGE";

    /** Audit action of a new area; the new value is its name and whether it is active. */
    public static final String ACTION_CREATE = "CREATE";

    /** Audit action of an edit of the shape or details; the old and new values summarise the area. */
    public static final String ACTION_UPDATE = "UPDATE";

    /** Audit action of an activation (FR-19). */
    public static final String ACTION_ACTIVATE = "ACTIVATE";

    /** Audit action of a deactivation (FR-19). */
    public static final String ACTION_DEACTIVATE = "DEACTIVATE";

    /** Audit action of a deletion (FR-20); the old value is the name of the deleted area. */
    public static final String ACTION_DELETE = "DELETE";

    private final RestrictedAreaRepository areas;
    private final VesselRepository vessels;
    private final AuthService auth;
    private final FleetEventPublisher events;
    private final AuditService audit;
    private final UnitOfWork work;

    /**
     * Creates the service.
     *
     * @param areas where restricted areas are stored
     * @param vessels used to find the vessels inside an area before it is applied (FR-66)
     * @param auth tells who is logged in
     * @param events told when an area changes, so that voyages can be re-checked
     * @param audit records a merge (NFR-13)
     * @param work runs a merge in one transaction (NFR-07)
     */
    public RestrictedAreaService(RestrictedAreaRepository areas, VesselRepository vessels, AuthService auth,
            FleetEventPublisher events, AuditService audit, UnitOfWork work) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.events = Objects.requireNonNull(events, "events");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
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
     * @throws OverlappingZoneException if the area overlaps another active area (use {@link #mergeArea})
     */
    public RestrictedArea createArea(String name, String description, RiskLevel riskLevel, List<GeoPoint> vertices,
            boolean confirmed) {
        return createArea(name, description, riskLevel, vertices, true, confirmed);
    }

    /**
     * Creates a restricted area that is active or inactive (FR-17, FR-19): "Save as Inactive" of the Administrator
     * mockup (approved extension). An inactive area is not used in route calculation or conflict checks until it is
     * activated, so it may overlap other areas for now; the overlap rule is checked when it is activated, as for an
     * edit of an inactive area. FR-66 still applies to a new area that contains vessels, active or not.
     *
     * @param name the unique name
     * @param description what the area is for; may be empty
     * @param riskLevel the risk level
     * @param vertices the corners of the polygon, at least 3 points, edges must not cross (FR-72)
     * @param active {@code true} to create it active, {@code false} to create it inactive
     * @param confirmed {@code true} if the Administrator confirmed the vessels inside the area (FR-66)
     * @return the saved area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field is missing or too long, the name is taken or the polygon is not valid
     * @throws VesselsInsideAreaException if vessels are inside the area and {@code confirmed} is {@code false}
     * @throws OverlappingZoneException if the area is active and overlaps another active area
     */
    public RestrictedArea createArea(String name, String description, RiskLevel riskLevel, List<GeoPoint> vertices,
            boolean active, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String checkedName = checkName(name, 0);
        String checkedDescription = Inputs.optionalText(description, "description", "The description", MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(riskLevel);
        List<GeoPoint> checkedVertices = checkVertices(vertices);
        if (active) {
            requireNoOverlap(checkedName, checkedVertices, 0);
        }
        requireConfirmation(checkedName, checkedVertices, confirmed);
        RestrictedArea area = new RestrictedArea(checkedName, checkedDescription, checkedRisk, admin, checkedVertices);
        if (!active) {
            area.deactivate();
        }
        return work.inTransaction(() -> {
            RestrictedArea saved = areas.save(area);
            audit.record(admin, AuditEntityType.RESTRICTED_AREA, saved.getAreaId(), ACTION_CREATE, null,
                    checkedName + (active ? " (active)" : " (inactive)"));
            work.afterCommit(() -> publishChange(saved));
            return saved;
        });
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
     * @throws OverlappingZoneException if the area is active and its new shape overlaps another active area
     */
    public void update(RestrictedArea area, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(area, "area");
        RestrictedArea stored = load(area.getAreaId());
        String checkedName = checkName(area.getName(), stored.getAreaId());
        String checkedDescription = Inputs.optionalText(area.getDescription(), "description", "The description",
                MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(area.getRiskLevel());
        List<GeoPoint> checkedVertices = checkVertices(area.getVertices());
        if (stored.isActive()) {
            requireNoOverlap(checkedName, checkedVertices, stored.getAreaId());
        }
        requireConfirmation(checkedName, checkedVertices, confirmed);
        String before = summary(stored);
        stored.setName(checkedName);
        stored.setDescription(checkedDescription);
        stored.setRiskLevel(checkedRisk);
        stored.setVertices(checkedVertices);
        stored.setVersion(area.getVersion());
        String after = summary(stored);
        work.inTransaction(() -> {
            RestrictedArea saved = areas.save(stored);
            audit.record(admin, AuditEntityType.RESTRICTED_AREA, saved.getAreaId(), ACTION_UPDATE, before, after);
            work.afterCommit(() -> publishChange(saved));
            return saved;
        });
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
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        RestrictedArea area = load(areaId);
        if (area.isActive() == active) {
            return;
        }
        if (active) {
            requireNoOverlap(area.getName(), area.getVertices(), area.getAreaId());
            requireConfirmation(area.getName(), area.getVertices(), confirmed);
            area.activate();
        } else {
            area.deactivate();
        }
        work.inTransaction(() -> {
            RestrictedArea saved = areas.save(area);
            audit.record(admin, AuditEntityType.RESTRICTED_AREA, saved.getAreaId(),
                    active ? ACTION_ACTIVATE : ACTION_DEACTIVATE, active ? "INACTIVE" : "ACTIVE",
                    active ? "ACTIVE" : "INACTIVE");
            work.afterCommit(() -> publishChange(saved));
            return saved;
        });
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
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        RestrictedArea area = load(areaId);
        work.inTransaction(() -> {
            areas.delete(areaId);
            audit.record(admin, AuditEntityType.RESTRICTED_AREA, areaId, ACTION_DELETE, area.getName(), null);
            work.afterCommit(() -> publishChange(area));
            return area;
        });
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

    /**
     * What a merge would give (approved extension "Merge overlapping zones"): the shape joined with every active area
     * it overlaps, and with the areas the joined shape then overlaps, until nothing more is overlapped. Nothing is
     * saved.
     *
     * @param overlapped the areas that would be joined into the shape and removed
     * @param name the proposed name: that of the area with the highest risk level (ties: the area being edited or
     *        drawn); the Administrator may change it
     * @param riskLevel the highest risk level of the areas involved; it cannot be lowered
     * @param description the distinct descriptions joined and cut to {@link #MAX_DESCRIPTION_LENGTH}
     * @param vertices the corners of the joined area
     */
    public record MergeProposal(List<RestrictedArea> overlapped, String name, RiskLevel riskLevel, String description,
            List<GeoPoint> vertices) {
        /**
         * Checks the proposal and copies its lists.
         *
         * @throws NullPointerException if a value is {@code null}
         */
        public MergeProposal {
            overlapped = List.copyOf(overlapped);
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(riskLevel, "riskLevel");
            vertices = List.copyOf(vertices);
        }
    }

    /**
     * Works out a merge of a drawn or edited shape with the active areas it overlaps; nothing is saved.
     *
     * @param areaId the area being edited, or 0 for a new area
     * @param name the name in the form
     * @param description the description in the form; may be empty
     * @param riskLevel the risk level in the form
     * @param vertices the shape
     * @return the proposal; its list of overlapped areas is empty when the shape overlaps nothing
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field or the shape is not valid, or the joined area would not be one polygon
     *         without holes
     */
    public MergeProposal proposeMerge(int areaId, String name, String description, RiskLevel riskLevel,
            List<GeoPoint> vertices) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String checkedName = Inputs.text(name, "name", "An area name", MAX_NAME_LENGTH);
        String checkedDescription = Inputs.optionalText(description, "description", "The description",
                MAX_DESCRIPTION_LENGTH);
        RiskLevel checkedRisk = checkRisk(riskLevel);
        List<GeoPoint> checkedVertices = checkVertices(vertices);
        if (areaId != 0) {
            load(areaId);
        }
        return proposal(areaId, checkedName, checkedDescription, checkedRisk, checkedVertices);
    }

    /**
     * Saves a drawn or edited shape merged with every active area it overlaps, as one area (approved extension
     * "Merge overlapping zones"). The merge is worked out again here, so the screen cannot change it: the risk level
     * is the highest of the areas involved, the description the distinct descriptions joined, the shape the union.
     * Only the name may be chosen; it must not belong to another area that stays. FR-66 applies to the joined shape.
     * In one transaction (NFR-07) the edited area is changed (or the new area saved) to the joined shape, the
     * overlapped areas are deleted (their alerts stay in the history, FR-20) and one audit entry {@value #ACTION_MERGE}
     * lists the ids of the areas that were joined (NFR-13). One {@link FleetEventType#ZONE_CHANGED} event is published
     * after the commit, so the voyages are re-checked once (FR-21). A failure rolls everything back and publishes
     * nothing. A shape that overlaps nothing is saved as by {@link #createArea} or {@link #update}.
     *
     * @param areaId the area being edited, or 0 for a new area
     * @param version the version of the edited area the user loaded (FR-83); ignored for a new area
     * @param name the name in the form
     * @param description the description in the form; may be empty
     * @param riskLevel the risk level in the form
     * @param vertices the shape
     * @param mergedName the name of the joined area, as chosen in the merge dialog
     * @param confirmed {@code true} if the Administrator confirmed the vessels inside the joined area (FR-66)
     * @return the saved area
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException as for {@link #proposeMerge}, or if the chosen name belongs to another area
     * @throws VesselsInsideAreaException if vessels are inside the joined area and {@code confirmed} is {@code false}
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the edited area meanwhile
     */
    public RestrictedArea mergeArea(int areaId, int version, String name, String description, RiskLevel riskLevel,
            List<GeoPoint> vertices, String mergedName, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        MergeProposal merge = proposeMerge(areaId, name, description, riskLevel, vertices);
        Set<Integer> involved = new LinkedHashSet<>();
        if (areaId != 0) {
            involved.add(areaId);
        }
        merge.overlapped().forEach(a -> involved.add(a.getAreaId()));
        String finalName = Inputs.text(mergedName, "name", "An area name", MAX_NAME_LENGTH);
        boolean taken = areas.findAll().stream()
                .anyMatch(a -> !involved.contains(a.getAreaId()) && a.getName().equalsIgnoreCase(finalName));
        if (taken) {
            throw new ValidationException("name", "A restricted area named " + finalName + " already exists.");
        }
        if (merge.overlapped().isEmpty()) {
            return saveWithoutMerge(areaId, version, finalName, merge, confirmed);
        }
        requireConfirmation(finalName, merge.vertices(), confirmed);
        RestrictedArea saved = work.inTransaction(() -> {
            // The overlapped areas go first, so the merged area may take the name of one of them.
            for (RestrictedArea old : merge.overlapped()) {
                areas.delete(old.getAreaId());
            }
            RestrictedArea target;
            if (areaId == 0) {
                target = new RestrictedArea(finalName, merge.description(), merge.riskLevel(), admin, merge.vertices());
            } else {
                target = load(areaId);
                target.setVersion(version);
                target.setName(finalName);
                target.setDescription(merge.description());
                target.setRiskLevel(merge.riskLevel());
                target.setVertices(merge.vertices());
                target.activate();
            }
            RestrictedArea stored = areas.save(target);
            audit.record(admin, AuditEntityType.RESTRICTED_AREA, stored.getAreaId(), ACTION_MERGE,
                    "merged " + ids(involved), finalName);
            work.afterCommit(() -> publishChange(stored));
            return stored;
        });
        return saved;
    }

    /**
     * The active areas that overlap other active areas in the stored data (kept as they are until one of them is
     * saved again), for the "Overlaps ..." status in the list.
     *
     * @return for each such area its id and the names of the active areas it overlaps
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public Map<Integer, List<String>> overlapsBetweenActiveAreas() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        List<RestrictedArea> active = areas.findActive();
        Map<Integer, List<String>> overlaps = new LinkedHashMap<>();
        for (RestrictedArea a : active) {
            for (RestrictedArea b : active) {
                if (a.getAreaId() != b.getAreaId() && ZoneGeometry.overlaps(a.getVertices(), b.getVertices())) {
                    overlaps.computeIfAbsent(a.getAreaId(), id -> new ArrayList<>()).add(b.getName());
                }
            }
        }
        return overlaps;
    }

    /**
     * Counts the vessels that are inside each restricted area now, for the "Vessels inside" column of the
     * Administrator's area list (approved extension). Active and inactive areas are counted; retired vessels and
     * vessels without a position are not.
     *
     * @return for every area its id and the number of vessels inside it (0 when none)
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public Map<Integer, Integer> vesselsInsideByArea() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        List<GeoPoint> positions = vessels.findAll().stream()
                .filter(v -> v.getStatus() != VesselStatus.RETIRED && v.getPosition() != null)
                .map(Vessel::getPosition)
                .toList();
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        for (RestrictedArea area : areas.findAll()) {
            GeoPolygon shape = new GeoPolygon(area.getVertices());
            counts.put(area.getAreaId(), (int) positions.stream().filter(shape::contains).count());
        }
        return counts;
    }

    private RestrictedArea saveWithoutMerge(int areaId, int version, String finalName, MergeProposal merge,
            boolean confirmed) {
        if (areaId == 0) {
            return createArea(finalName, merge.description(), merge.riskLevel(), merge.vertices(), confirmed);
        }
        RestrictedArea edit = new RestrictedArea(finalName, merge.description(), merge.riskLevel(),
                load(areaId).getCreatedBy(), merge.vertices());
        edit.setAreaId(areaId);
        edit.setVersion(version);
        update(edit, confirmed);
        return load(areaId);
    }

    /** The merge: the shape grown by every active area it overlaps, until it overlaps nothing more. */
    private MergeProposal proposal(int areaId, String name, String description, RiskLevel risk, List<GeoPoint> shape) {
        List<RestrictedArea> others = areas.findActive().stream().filter(a -> a.getAreaId() != areaId).toList();
        List<RestrictedArea> joined = new ArrayList<>();
        List<GeoPoint> union = shape;
        boolean grew = true;
        while (grew) {
            grew = false;
            for (RestrictedArea other : others) {
                if (!joined.contains(other) && ZoneGeometry.overlaps(union, other.getVertices())) {
                    joined.add(other);
                    List<List<GeoPoint>> shapes = new ArrayList<>();
                    shapes.add(shape);
                    joined.forEach(a -> shapes.add(a.getVertices()));
                    Optional<List<GeoPoint>> grown = ZoneGeometry.union(shapes);
                    if (grown.isEmpty()) {
                        throw new ValidationException("vertices", "The areas cannot be merged into one area: together "
                                + "they would form several pieces or leave a hole. Please adjust the shape.");
                    }
                    union = grown.get();
                    grew = true;
                }
            }
        }
        joined.sort(Comparator.comparingInt(RestrictedArea::getAreaId));
        RiskLevel highest = risk;
        String proposedName = name;
        for (RestrictedArea a : joined) {
            if (a.getRiskLevel().ordinal() > highest.ordinal()) {
                highest = a.getRiskLevel();
                proposedName = a.getName();
            }
        }
        Set<String> descriptions = new LinkedHashSet<>();
        if (description != null && !description.isBlank()) {
            descriptions.add(description.trim());
        }
        joined.stream().map(RestrictedArea::getDescription).filter(d -> d != null && !d.isBlank())
                .forEach(d -> descriptions.add(d.trim()));
        String joinedText = String.join("; ", descriptions);
        if (joinedText.length() > MAX_DESCRIPTION_LENGTH) {
            joinedText = joinedText.substring(0, MAX_DESCRIPTION_LENGTH);
        }
        return new MergeProposal(joined, proposedName, highest, joinedText.isEmpty() ? null : joinedText, union);
    }

    /** Overlap rule: refuses a shape that overlaps another active area. */
    private void requireNoOverlap(String name, List<GeoPoint> vertices, int ownId) {
        List<String> overlapped = areas.findActive().stream()
                .filter(a -> a.getAreaId() != ownId && ZoneGeometry.overlaps(vertices, a.getVertices()))
                .map(RestrictedArea::getName)
                .toList();
        if (!overlapped.isEmpty()) {
            throw new OverlappingZoneException(name, overlapped);
        }
    }

    private static String ids(Set<Integer> ids) {
        return String.join(", ", ids.stream().map(String::valueOf).toList());
    }

    /** A short description of an area for the audit log: name, risk level and number of corners. */
    private static String summary(RestrictedArea area) {
        return area.getName() + ", " + area.getRiskLevel().name() + ", " + area.getVertices().size() + " corners";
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
