package com.fleetops.service.fleet;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Imports the navigable water, ports and vessels from the TA's fleet JSON file (FR-11 to FR-15, FR-71, FR-86). */
public class ImportService {

    public static final String SKIP = "skip";
    public static final String UPDATE = "update";

    private static final String DEFAULT_AREA_NAME = "Navigable water";
    private static final int MAX_AREA_NAME_LENGTH = 100;

    private final UnitOfWork unitOfWork;
    private final VesselRepository vessels;
    private final PortRepository ports;
    private final PositionCheck positions;
    private final AuthService auth;
    private final FleetFileReader reader = new FleetFileReader();

    /** Creates the service. */
    public ImportService(UnitOfWork unitOfWork, VesselRepository vessels, PortRepository ports, PositionCheck positions,
            AuthService auth) {
        this.unitOfWork = Objects.requireNonNull(unitOfWork, "unitOfWork");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /** Imports a fleet file. */
    public String importFleet(File file, String onDuplicate) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        boolean update = duplicateChoice(onDuplicate);

        List<String> problems = new ArrayList<>();
        FleetFile data = reader.read(file.toPath(), problems);
        if (data != null && data.water() != null) {
            problems.addAll(PolygonValidator.findProblems(data.water(), true));
        }
        Plan plan = data == null ? null : plan(data, update, problems);
        if (!problems.isEmpty()) {
            throw new ValidationException("file", "Nothing was imported from " + file.getName()
                    + ". Please fix these problems:\n- " + String.join("\n- ", problems));
        }

        double tolerance = positions.toleranceNm();
        NavigableArea area = plan.area();
        List<String> outside = new ArrayList<>();
        Map<FleetFile.VesselRecord, Boolean> invalid = new HashMap<>();
        for (PortAction action : plan.portActions()) {
            if (action.kind() != Kind.SKIP) {
                checkPosition("Port", action.record().code(), action.record().name(), action.record().position(), area,
                        tolerance, outside, "");
            }
        }
        for (VesselAction action : plan.vesselActions()) {
            if (action.kind() != Kind.SKIP) {
                boolean bad = checkPosition("Vessel", action.record().code(), action.record().name(),
                        action.record().position(), area, tolerance, outside, ": marked Position Invalid");
                invalid.put(action.record(), bad);
            }
        }

        try {
            unitOfWork.inTransaction(() -> {
                if (plan.saveArea()) {
                    ports.saveNavigableArea(area);
                }
                plan.portActions().forEach(this::apply);
                plan.vesselActions().forEach(action -> apply(action, invalid.getOrDefault(action.record(), false)));
                return null;
            });
        } catch (FleetOpsException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new FleetOpsException("The import of " + file.getName() + " failed because of a database problem. "
                    + "Nothing was changed.", e);
        }
        return summary(file, update, plan, tolerance, outside);
    }

    /** Checks a navigable-water polygon (FR-13): at least three points, no crossing edges and no spike. */
    public void validatePolygon(NavigableArea area) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(area, "area");
        PolygonValidator.validate(area.getVertices(), false, "navigableWater");
    }

    /** Lists stored ports and vessels that lie outside the navigable water (FR-14). */
    public List<String> checkPositions() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        NavigableArea area = ports.getNavigableArea();
        if (area == null) {
            return List.of("No navigable water has been imported yet, so positions cannot be checked.");
        }
        double tolerance = positions.toleranceNm();
        List<String> outside = new ArrayList<>();
        for (Port port : ports.findAll()) {
            checkPosition("Port", port.getCode(), port.getName(), port.getLocation(), area, tolerance, outside, "");
        }
        for (Vessel vessel : vessels.findAll()) {
            checkPosition("Vessel", vessel.getCode(), vessel.getName(), vessel.getPosition(), area, tolerance, outside, "");
        }
        return outside;
    }

    private enum Kind { INSERT, UPDATE, SKIP }

    private record PortAction(Kind kind, FleetFile.PortRecord record, Port existing) {
    }

    private record VesselAction(Kind kind, FleetFile.VesselRecord record, Vessel existing) {
    }

    private record Plan(NavigableArea area, boolean saveArea, String areaResult, List<PortAction> portActions,
            List<VesselAction> vesselActions) {
    }

    private static boolean duplicateChoice(String onDuplicate) {
        String choice = onDuplicate == null ? "" : onDuplicate.trim().toLowerCase(Locale.ROOT);
        if (!choice.equals(SKIP) && !choice.equals(UPDATE)) {
            throw new ValidationException("onDuplicate", "Please choose what to do with records that already exist: "
                    + SKIP + " or " + UPDATE + ".");
        }
        return choice.equals(UPDATE);
    }

    private Plan plan(FleetFile data, boolean update, List<String> problems) {
        List<PortAction> portActions = new ArrayList<>();
        for (int i = 0; i < data.ports().size(); i++) {
            FleetFile.PortRecord record = data.ports().get(i);
            Port existing = ports.findByCode(record.code());
            Port sameName = ports.findByName(record.name());
            if (sameName != null && (existing == null || sameName.getPortId() != existing.getPortId())) {
                problems.add("Port " + record.code() + ": the name " + record.name() + " already belongs to port "
                        + sameName.getCode() + " in the database.");
            }
            portActions.add(new PortAction(existing == null ? Kind.INSERT : update ? Kind.UPDATE : Kind.SKIP, record, existing));
        }

        Map<String, Vessel> vesselsByName = new HashMap<>();
        for (Vessel vessel : vessels.findAll()) {
            vesselsByName.put(vessel.getName().toLowerCase(Locale.ROOT), vessel);
        }
        List<VesselAction> vesselActions = new ArrayList<>();
        for (FleetFile.VesselRecord record : data.vessels()) {
            Vessel existing = vessels.findByCode(record.code());
            Vessel sameName = vesselsByName.get(record.name().toLowerCase(Locale.ROOT));
            if (sameName != null && (existing == null || sameName.getVesselId() != existing.getVesselId())) {
                problems.add("Vessel " + record.code() + ": the name " + record.name() + " already belongs to vessel "
                        + sameName.getCode() + " in the database.");
            }
            vesselActions.add(new VesselAction(existing == null ? Kind.INSERT : update ? Kind.UPDATE : Kind.SKIP, record, existing));
        }

        NavigableArea stored = ports.getNavigableArea();
        if (data.water() == null || !problems.isEmpty()) {
            return new Plan(stored, false, "", portActions, vesselActions);
        }
        List<GeoPoint> ring = openRing(data.water());
        String name = areaName(data.scenarioName());
        if (stored == null) {
            return new Plan(new NavigableArea(name, ring), true, "imported with " + ring.size() + " points", portActions,
                    vesselActions);
        }
        if (update) {
            stored.setName(name);
            stored.setVertices(ring);
            return new Plan(stored, true, "updated, now " + ring.size() + " points", portActions, vesselActions);
        }
        return new Plan(stored, false, "kept the stored one (duplicates are skipped)", portActions, vesselActions);
    }

    private static List<GeoPoint> openRing(List<GeoPoint> closed) {
        int last = closed.size() - 1;
        return closed.get(0).equals(closed.get(last)) ? closed.subList(0, last) : closed;
    }

    private static String areaName(String scenarioName) {
        if (scenarioName == null || scenarioName.isBlank()) {
            return DEFAULT_AREA_NAME;
        }
        String name = scenarioName.trim();
        return name.length() > MAX_AREA_NAME_LENGTH ? name.substring(0, MAX_AREA_NAME_LENGTH) : name;
    }

    private boolean checkPosition(String kind, String code, String name, GeoPoint position, NavigableArea area,
            double tolerance, List<String> outside, String consequence) {
        double distance = positions.distanceOutsideNm(area, position);
        if (distance <= tolerance) {
            return false;
        }
        outside.add(String.format(Locale.ROOT, "%s %s %s %s is %.2f NM outside the navigable water%s.", kind, code, name,
                position, distance, consequence));
        return true;
    }

    private void apply(PortAction action) {
        FleetFile.PortRecord record = action.record();
        switch (action.kind()) {
            case INSERT -> ports.save(new Port(record.code(), record.name(), null, record.position()));
            case UPDATE -> {
                Port port = action.existing();
                port.setName(record.name());
                port.setLocation(record.position());
                ports.save(port);
            }
            case SKIP -> {
                // The stored port stays as it is.
            }
        }
    }

    private void apply(VesselAction action, boolean positionInvalid) {
        FleetFile.VesselRecord record = action.record();
        switch (action.kind()) {
            case INSERT -> {
                Vessel vessel = new Vessel();
                vessel.setCode(record.code());
                copy(record, vessel);
                vessel.setStatus(positionInvalid ? VesselStatus.POSITION_INVALID : record.status());
                vessels.save(vessel);
            }
            case UPDATE -> {
                Vessel vessel = action.existing();
                copy(record, vessel);
                if (positionInvalid) {
                    vessel.setStatus(VesselStatus.POSITION_INVALID);
                } else if (vessel.getStatus() == VesselStatus.IDLE || vessel.getStatus() == VesselStatus.POSITION_INVALID) {
                    // Statuses from a voyage or an assistance request are kept.
                    vessel.setStatus(record.status());
                }
                vessels.save(vessel);
            }
            case SKIP -> {
                // The stored vessel stays as it is.
            }
        }
    }

    private static void copy(FleetFile.VesselRecord record, Vessel vessel) {
        vessel.setName(record.name());
        vessel.setCargoType(record.cargoType());
        vessel.setSpeedKnots(record.speedKnots());
        vessel.setHeading(record.heading());
        vessel.setFuelCurrentT(record.fuelT());
        vessel.setPosition(record.position());
    }

    private static String summary(File file, boolean update, Plan plan, double tolerance, List<String> outside) {
        StringBuilder text = new StringBuilder();
        text.append("Import of ").append(file.getName()).append(" finished (existing records: ")
                .append(update ? UPDATE : SKIP).append(").\n");
        text.append("Navigable water: ").append(plan.areaResult()).append(".\n");
        text.append("Ports: ").append(counts(plan.portActions().stream().map(PortAction::kind).toList())).append(".\n");
        text.append("Vessels: ").append(counts(plan.vesselActions().stream().map(VesselAction::kind).toList())).append(".\n");
        text.append(String.format(Locale.ROOT, "Positions outside the navigable water (tolerance %.2f NM): ", tolerance));
        if (outside.isEmpty()) {
            text.append("none.\n");
        } else {
            text.append(outside.size()).append("\n- ").append(String.join("\n- ", outside)).append('\n');
        }
        text.append("Vessel destinations in the file are not imported; a vessel gets its destination from a voyage.");
        return text.toString();
    }

    private static String counts(List<Kind> kinds) {
        long added = kinds.stream().filter(k -> k == Kind.INSERT).count();
        long updated = kinds.stream().filter(k -> k == Kind.UPDATE).count();
        long skipped = kinds.stream().filter(k -> k == Kind.SKIP).count();
        return added + " added, " + updated + " updated, " + skipped + " skipped";
    }
}
