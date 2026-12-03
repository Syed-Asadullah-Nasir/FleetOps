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

/** Manages restricted areas (FR-17 to FR-22). */
public class RestrictedAreaService {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_DESCRIPTION_LENGTH = 255;
    public static final String ACTION_MERGE = "MERGE";
    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_ACTIVATE = "ACTIVATE";
    public static final String ACTION_DEACTIVATE = "DEACTIVATE";
    public static final String ACTION_DELETE = "DELETE";

    private final RestrictedAreaRepository areas;
    private final VesselRepository vessels;
    private final AuthService auth;
    private final FleetEventPublisher events;
    private final AuditService audit;
    private final UnitOfWork work;

    /** Creates the service. */
    public RestrictedAreaService(RestrictedAreaRepository areas, VesselRepository vessels, AuthService auth,
            FleetEventPublisher events, AuditService audit, UnitOfWork work) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.events = Objects.requireNonNull(events, "events");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.work = Objects.requireNonNull(work, "work");
    }

    /** Creates an active restricted area from a polygon drawn on the map (FR-17). */
    public RestrictedArea createArea(String name, String description, RiskLevel riskLevel, List<GeoPoint> vertices,
            boolean confirmed) {
        return createArea(name, description, riskLevel, vertices, true, confirmed);
    }

    /** Creates an active or inactive restricted area (FR-17, FR-19). */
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

    /** Changes the shape and details of a restricted area (FR-18): name, description, risk level and corners. */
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

    /** Activates or deactivates a restricted area (FR-19). */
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

    /** Deletes a restricted area (FR-20). */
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

    /** Returns the active restricted areas (FR-19, FR-22). */
    public List<RestrictedArea> getActiveAreas() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return areas.findActive();
    }

    /** Returns all restricted areas, active or not, so that the Administrator can edit and reactivate them. */
    public List<RestrictedArea> listAreas() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return areas.findAll().stream()
                .sorted(Comparator.comparing(RestrictedArea::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Returns one restricted area. */
    public RestrictedArea getArea(int areaId) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        return load(areaId);
    }

    /** Previews the merge of a shape with every active area it overlaps. */
    public record MergeProposal(List<RestrictedArea> overlapped, String name, RiskLevel riskLevel, String description,
            List<GeoPoint> vertices) {
        /** Checks the proposal and copies its lists. */
        public MergeProposal {
            overlapped = List.copyOf(overlapped);
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(riskLevel, "riskLevel");
            vertices = List.copyOf(vertices);
        }
    }

    /** Works out a merge of a drawn or edited shape with the active areas it overlaps; nothing is saved. */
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

    /** Saves a shape merged with every active area it overlaps. */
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
            // Delete the overlapped areas first, so the merged area can reuse a name.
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

    /** Returns the active areas that overlap each other in the stored data. */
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

    /** Counts the vessels inside each restricted area. */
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

    private static String summary(RestrictedArea area) {
        return area.getName() + ", " + area.getRiskLevel().name() + ", " + area.getVertices().size() + " corners";
    }

    private RestrictedArea load(int areaId) {
        return areas.findById(areaId)
                .orElseThrow(() -> new ValidationException("areaId", "The restricted area no longer exists. Please reload the list."));
    }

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
