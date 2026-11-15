package com.fleetops.service.fleet;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.UserRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Manages the vessels of the fleet (FR-05, FR-07 to FR-10, FR-71, FR-76).
 *
 * <p>Adding, editing and retiring vessels and linking operators is for the Administrator. A Vessel
 * Operator may update the position of their own vessel; the Administrator may correct any position.
 * Administrators and Dispatchers may search the fleet. Every method checks the role itself (NFR-11).
 *
 * <p>A position entered by a user must lie in the navigable water, within the configured tolerance
 * (FR-71). If no navigable water has been imported yet, positions cannot be checked and are accepted.
 */
public class VesselService {

    /** Longest vessel ID; the same as the database column. */
    public static final int MAX_CODE_LENGTH = 20;

    /** Longest vessel name; the same as the database column. */
    public static final int MAX_NAME_LENGTH = 80;

    /** Longest cargo type; the same as the database column. */
    public static final int MAX_CARGO_LENGTH = 40;

    /** Largest speed the database column can hold, in knots. */
    public static final double MAX_SPEED_KNOTS = 999.99;

    /** Largest amount of fuel the database columns can hold, in tons. */
    public static final double MAX_FUEL_T = 99_999_999.99;

    /** Largest own burn rate the database column can hold, in tons per nautical mile. */
    public static final double MAX_BURN_T_PER_NM = 9999.9999;

    /** Statuses an Administrator may give a new vessel; the others are set by the system. */
    private static final Set<VesselStatus> MANUAL_STATUSES = Set.of(VesselStatus.IDLE, VesselStatus.RETIRED);

    private final VesselRepository vessels;
    private final VoyageRepository voyages;
    private final UserRepository users;
    private final PortRepository ports;
    private final PositionCheck positions;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param vessels where vessels are stored
     * @param voyages used to find unfinished voyages before a vessel is retired (FR-76)
     * @param users used to check the operator that is linked to a vessel (FR-05)
     * @param ports gives the navigable water for position checks
     * @param positions decides whether a position lies in the navigable water
     * @param auth tells who is logged in
     */
    public VesselService(VesselRepository vessels, VoyageRepository voyages, UserRepository users, PortRepository ports,
            PositionCheck positions, AuthService auth) {
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.users = Objects.requireNonNull(users, "users");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Adds a vessel with an ID, name, cargo type, speed, fuel on board, position, heading and status
     * (FR-07). The tank capacity and the vessel's own burn rate are optional; without its own burn rate
     * the vessel uses the system default (FR-33). Only those fields of {@code vessel} are used.
     *
     * @param vessel the new vessel; status {@code null} means {@code IDLE}
     * @return the saved vessel
     * @throws AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a field is missing or out of range, the ID or name is taken, the
     *         status is one only the system sets, or the position is outside the navigable water
     */
    public Vessel addVessel(Vessel vessel) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(vessel, "vessel");
        VesselStatus status = vessel.getStatus() == null ? VesselStatus.IDLE : vessel.getStatus();
        if (!MANUAL_STATUSES.contains(status)) {
            throw new ValidationException("status", "A new vessel can only be Idle or Retired; the system sets the other statuses.");
        }
        Vessel created = new Vessel();
        copyDetails(vessel, created, 0);
        created.setStatus(status);
        return vessels.save(created);
    }

    /**
     * Changes the details of a vessel (FR-08): ID, name, cargo type, speed, fuel, tank capacity, own
     * burn rate, heading and position. The status is not changed here, except that a vessel marked
     * Position Invalid becomes Idle once it gets a position in the navigable water (FR-71).
     *
     * @param vesselId the id of the vessel
     * @param changes the new details
     * @return the saved vessel
     * @throws AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException as for {@link #addVessel(Vessel)}, or if the vessel does not exist
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the vessel meanwhile
     */
    public Vessel updateVessel(int vesselId, Vessel changes) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(changes, "changes");
        Vessel vessel = load(vesselId);
        copyDetails(changes, vessel, vesselId);
        if (vessel.getStatus() == VesselStatus.POSITION_INVALID) {
            vessel.setStatus(VesselStatus.IDLE);
        }
        return vessels.save(vessel);
    }

    /**
     * Links a Vessel Operator account to a vessel, or removes the link (FR-05). Each operator is linked
     * to at most one vessel and each vessel has at most one operator.
     *
     * @param vesselId the id of the vessel
     * @param userId the id of an active Vessel Operator account, or {@code 0} to remove the link
     * @throws AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the vessel or user does not exist, the user is not an active Vessel
     *         Operator, the vessel is retired, or the operator is already linked to another vessel
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the vessel meanwhile
     */
    public void assignOperator(int vesselId, int userId) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Vessel vessel = load(vesselId);
        if (userId == 0) {
            vessel.setOperator(null);
            vessels.save(vessel);
            return;
        }
        User operator = users.findById(userId)
                .orElseThrow(() -> new ValidationException("userId", "This user does not exist."));
        if (!operator.hasRole(Role.VESSEL_OPERATOR)) {
            throw new ValidationException("userId", "Only a Vessel Operator account can be linked to a vessel.");
        }
        if (!operator.isActive()) {
            throw new ValidationException("userId", "This account is deactivated.");
        }
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            throw new ValidationException("vesselId", "A retired vessel cannot get an operator.");
        }
        Vessel current = vessels.findByOperator(userId);
        if (current != null && current.getVesselId() != vesselId) {
            throw new ValidationException("userId", operator.getUsername() + " is already linked to vessel "
                    + current.getCode() + " " + current.getName() + ".");
        }
        vessel.setOperator(operator);
        vessels.save(vessel);
    }

    /**
     * Updates the position of a vessel. A Vessel Operator may only update their own vessel; the
     * Administrator may correct any vessel. The position must lie in the navigable water (FR-71); a
     * vessel marked Position Invalid becomes Idle once it gets a valid position.
     *
     * @param vesselId the id of the vessel
     * @param position the new position
     * @throws AccessDeniedException if the user may not update this vessel
     * @throws ValidationException if the vessel does not exist or is retired, or the position is
     *         missing or outside the navigable water
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the vessel meanwhile
     */
    public void updatePosition(int vesselId, GeoPoint position) {
        User actor = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.VESSEL_OPERATOR);
        Vessel vessel = load(vesselId);
        if (actor.hasRole(Role.VESSEL_OPERATOR)
                && (vessel.getOperator() == null || vessel.getOperator().getUserId() != actor.getUserId())) {
            throw new AccessDeniedException("You can only update the position of your own vessel.");
        }
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            throw new ValidationException("vesselId", "This vessel is retired.");
        }
        if (position == null) {
            throw new ValidationException("position", "Please choose the position on the map.");
        }
        requireInWater(position);
        vessel.moveTo(position);
        if (vessel.getStatus() == VesselStatus.POSITION_INVALID) {
            vessel.setStatus(VesselStatus.IDLE);
        }
        vessels.save(vessel);
    }

    /**
     * Retires a vessel (FR-09). It is kept for the history and can no longer be assigned to voyages.
     * Nothing happens if it is already retired.
     *
     * @param vesselId the id of the vessel
     * @throws AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the vessel does not exist or still has an unfinished voyage (FR-76)
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the vessel meanwhile
     */
    public void retire(int vesselId) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Vessel vessel = load(vesselId);
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            return;
        }
        boolean unfinished = voyages.findByVessel(vesselId).stream()
                .anyMatch(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED);
        if (unfinished) {
            throw new ValidationException("vesselId", "This vessel still has a voyage that is not completed or cancelled. "
                    + "Complete or cancel it first.");
        }
        vessel.setStatus(VesselStatus.RETIRED);
        vessels.save(vessel);
    }

    /**
     * Searches the fleet (FR-10). Every filter that is {@code null} or blank is ignored.
     *
     * @param name part of the vessel name, any letter case
     * @param status the exact status
     * @param cargoType part of the cargo type, any letter case
     * @return the matching vessels ordered by name
     * @throws AccessDeniedException if the current user is neither Administrator nor Dispatcher
     */
    public List<Vessel> searchVessels(String name, VesselStatus status, String cargoType) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.DISPATCHER);
        return vessels.findAll().stream()
                .filter(v -> contains(v.getName(), name))
                .filter(v -> status == null || v.getStatus() == status)
                .filter(v -> contains(v.getCargoType(), cargoType))
                .sorted(Comparator.comparing(Vessel::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Returns the vessel a Vessel Operator is linked to, so the operator screen can show it or explain
     * that there is none or that it is retired (FR-85).
     *
     * @param userId the id of the operator
     * @return the vessel, or {@code null} if the operator is not linked to one
     * @throws AccessDeniedException if an operator asks about another operator
     */
    public Vessel vesselOfOperator(int userId) {
        User actor = AccessControl.requireLoggedIn(auth.currentUser());
        if (actor.hasRole(Role.VESSEL_OPERATOR) && actor.getUserId() != userId) {
            throw new AccessDeniedException("You can only see your own vessel.");
        }
        return vessels.findByOperator(userId);
    }

    private Vessel load(int vesselId) {
        return vessels.findById(vesselId)
                .orElseThrow(() -> new ValidationException("vesselId", "This vessel does not exist."));
    }

    /** Checks the editable details of {@code source} and copies them to {@code target}. */
    private void copyDetails(Vessel source, Vessel target, int ownId) {
        String code = Inputs.text(source.getCode(), "code", "A vessel ID", MAX_CODE_LENGTH);
        String name = Inputs.text(source.getName(), "name", "A vessel name", MAX_NAME_LENGTH);
        String cargo = Inputs.text(source.getCargoType(), "cargoType", "A cargo type", MAX_CARGO_LENGTH);
        double fuel = Inputs.range(source.getFuelCurrentT(), "fuelCurrentT", "The fuel on board", 0, MAX_FUEL_T);
        double speed = Inputs.range(source.getSpeedKnots(), "speedKnots", "The speed", 0, MAX_SPEED_KNOTS);
        double heading = Inputs.range(source.getHeading(), "heading", "The heading", 0, 360);
        Double capacity = source.getFuelCapacityT();
        if (capacity != null) {
            Inputs.range(capacity, "fuelCapacityT", "The tank capacity", 0, MAX_FUEL_T);
            if (fuel > capacity) {
                throw new ValidationException("fuelCurrentT", "The fuel on board cannot be more than the tank capacity.");
            }
        }
        Double burn = source.getFuelBurnPerNm();
        if (burn != null && (Double.isNaN(burn) || burn <= 0 || burn > MAX_BURN_T_PER_NM)) {
            throw new ValidationException("fuelBurnPerNm", "The vessel's own burn rate must be more than 0 and at most "
                    + MAX_BURN_T_PER_NM + " tons per nautical mile, or empty to use the system default.");
        }
        if (source.getPosition() == null) {
            throw new ValidationException("position", "Please choose the vessel position on the map.");
        }
        requireInWater(source.getPosition());
        Vessel sameCode = vessels.findByCode(code);
        if (sameCode != null && sameCode.getVesselId() != ownId) {
            throw new ValidationException("code", "A vessel with the ID " + code + " already exists.");
        }
        Vessel sameName = vessels.findAll().stream()
                .filter(v -> v.getName().equalsIgnoreCase(name) && v.getVesselId() != ownId).findFirst().orElse(null);
        if (sameName != null) {
            throw new ValidationException("name", "A vessel named " + name + " already exists (" + sameName.getCode() + ").");
        }
        target.setCode(code);
        target.setName(name);
        target.setCargoType(cargo);
        target.setFuelCurrentT(fuel);
        target.setSpeedKnots(speed);
        target.setHeading(heading);
        target.setFuelCapacityT(capacity);
        target.setFuelBurnPerNm(burn);
        target.setPosition(source.getPosition());
    }

    private void requireInWater(GeoPoint position) {
        NavigableArea area = ports.getNavigableArea();
        if (area == null) {
            return;
        }
        double tolerance = positions.toleranceNm();
        double outside = positions.distanceOutsideNm(area, position);
        if (outside > tolerance) {
            throw new ValidationException("position", String.format(Locale.ROOT,
                    "The position %s is %.2f NM outside the navigable water (allowed: %.2f NM).", position, outside, tolerance));
        }
    }

    private static boolean contains(String value, String part) {
        return part == null || part.isBlank()
                || (value != null && value.toLowerCase(Locale.ROOT).contains(part.trim().toLowerCase(Locale.ROOT)));
    }
}
