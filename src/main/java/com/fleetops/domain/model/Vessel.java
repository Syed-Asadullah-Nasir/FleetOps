package com.fleetops.domain.model;

import com.fleetops.domain.enums.VesselStatus;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * A vessel of the fleet (FR-07 to FR-11).
 *
 * <p>Fuel is in tons, speed in knots and the burn rate in tons per nautical mile (NFR-25). The tank
 * capacity and the vessel's own burn rate may be unknown (null); without its own burn rate a vessel
 * uses the system default (FR-33).
 */
@Entity
@Table(name = "vessels")
public class Vessel implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the vessel is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "vessel_id")
    private int vesselId;

    /** The vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86). */
    @Column(name = "code", nullable = false, length = 20, unique = true)
    private String code;

    /** The vessel name. */
    @Column(name = "name", nullable = false, length = 80, unique = true)
    private String name;

    /** The type of cargo. */
    @Column(name = "cargo_type", nullable = false, length = 40)
    private String cargoType;

    /** The fuel tank capacity in tons, or null if it is not known. */
    @Column(name = "fuel_capacity_t")
    private Double fuelCapacityT;

    /** The fuel on board in tons. */
    @Column(name = "fuel_current_t", nullable = false)
    private double fuelCurrentT;

    /** The vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33). */
    @Column(name = "fuel_burn_t_per_nm")
    private Double fuelBurnPerNm;

    /** The speed in knots. */
    @Column(name = "speed_knots", nullable = false)
    private double speedKnots;

    /** The operational status. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private VesselStatus status = VesselStatus.IDLE;

    /** The optimistic-locking version. */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    /** The heading in degrees. */
    @Column(name = "heading_deg", nullable = false)
    private double heading;

    /** The current position. */
    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "current_lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "current_lng", nullable = false))
    private GeoPoint position;

    /** When the position last changed, or null if it never changed since the vessel was added (FR-80). */
    @Column(name = "position_updated_at")
    private LocalDateTime positionUpdatedAt;

    /** The linked vessel operator, or null if none is linked. */
    @ManyToOne
    @JoinColumn(name = "operator_id")
    private User operator;

    /**
     * Creates an empty Vessel. Needed by Hibernate; use the other constructor in code.
     */
    public Vessel() {
    }

    /**
     * Creates an idle vessel.
     *
     * @param code the vessel ID, for example MV-1
     * @param name the vessel name
     * @param cargoType the type of cargo
     * @param fuelCapacityT the tank capacity in tons
     * @param fuelCurrentT the fuel on board in tons
     * @param fuelBurnPerNm the vessel's own burn rate in tons per nautical mile
     * @param speedKnots the speed in knots
     * @param position the current position
     */
    public Vessel(String code, String name, String cargoType, double fuelCapacityT, double fuelCurrentT, double fuelBurnPerNm, double speedKnots, GeoPoint position) {
        this.code = code;
        this.name = name;
        this.cargoType = cargoType;
        this.fuelCapacityT = fuelCapacityT;
        this.fuelCurrentT = fuelCurrentT;
        this.fuelBurnPerNm = fuelBurnPerNm;
        this.speedKnots = speedKnots;
        this.position = position;
    }

    /**
     * Returns the id (0 until the vessel is saved).
     *
     * @return the id (0 until the vessel is saved)
     */
    public int getVesselId() {
        return vesselId;
    }

    /**
     * Sets the id (0 until the vessel is saved).
     *
     * @param vesselId the id (0 until the vessel is saved)
     */
    public void setVesselId(int vesselId) {
        this.vesselId = vesselId;
    }

    /**
     * Returns the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86).
     *
     * @return the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86)
     */
    public String getCode() {
        return code;
    }

    /**
     * Sets the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86).
     *
     * @param code the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86)
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Returns the vessel name.
     *
     * @return the vessel name
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the vessel name.
     *
     * @param name the vessel name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Returns the type of cargo.
     *
     * @return the type of cargo
     */
    public String getCargoType() {
        return cargoType;
    }

    /**
     * Sets the type of cargo.
     *
     * @param cargoType the type of cargo
     */
    public void setCargoType(String cargoType) {
        this.cargoType = cargoType;
    }

    /**
     * Returns the fuel tank capacity in tons, or null if it is not known.
     *
     * @return the fuel tank capacity in tons, or null if it is not known
     */
    public Double getFuelCapacityT() {
        return fuelCapacityT;
    }

    /**
     * Sets the fuel tank capacity in tons, or null if it is not known.
     *
     * @param fuelCapacityT the fuel tank capacity in tons, or null if it is not known
     */
    public void setFuelCapacityT(Double fuelCapacityT) {
        this.fuelCapacityT = fuelCapacityT;
    }

    /**
     * Returns the fuel on board in tons.
     *
     * @return the fuel on board in tons
     */
    public double getFuelCurrentT() {
        return fuelCurrentT;
    }

    /**
     * Sets the fuel on board in tons.
     *
     * @param fuelCurrentT the fuel on board in tons
     */
    public void setFuelCurrentT(double fuelCurrentT) {
        this.fuelCurrentT = fuelCurrentT;
    }

    /**
     * Returns the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33).
     *
     * @return the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33)
     */
    public Double getFuelBurnPerNm() {
        return fuelBurnPerNm;
    }

    /**
     * Sets the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33).
     *
     * @param fuelBurnPerNm the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33)
     */
    public void setFuelBurnPerNm(Double fuelBurnPerNm) {
        this.fuelBurnPerNm = fuelBurnPerNm;
    }

    /**
     * Returns the speed in knots.
     *
     * @return the speed in knots
     */
    public double getSpeedKnots() {
        return speedKnots;
    }

    /**
     * Sets the speed in knots.
     *
     * @param speedKnots the speed in knots
     */
    public void setSpeedKnots(double speedKnots) {
        this.speedKnots = speedKnots;
    }

    /**
     * Returns the operational status.
     *
     * @return the operational status
     */
    public VesselStatus getStatus() {
        return status;
    }

    /**
     * Sets the operational status.
     *
     * @param status the operational status
     */
    public void setStatus(VesselStatus status) {
        this.status = status;
    }

    /**
     * Returns the optimistic-locking version.
     *
     * @return the optimistic-locking version
     */
    public int getVersion() {
        return version;
    }

    /**
     * Sets the optimistic-locking version.
     *
     * @param version the optimistic-locking version
     */
    public void setVersion(int version) {
        this.version = version;
    }

    /**
     * Returns the heading in degrees.
     *
     * @return the heading in degrees
     */
    public double getHeading() {
        return heading;
    }

    /**
     * Sets the heading in degrees.
     *
     * @param heading the heading in degrees
     */
    public void setHeading(double heading) {
        this.heading = heading;
    }

    /**
     * Returns the current position.
     *
     * @return the current position
     */
    public GeoPoint getPosition() {
        return position;
    }

    /**
     * Sets the current position.
     *
     * @param position the current position
     */
    public void setPosition(GeoPoint position) {
        this.position = position;
    }

    /**
     * Returns the linked vessel operator, or null if none is linked.
     *
     * @return the linked vessel operator, or null if none is linked
     */
    public User getOperator() {
        return operator;
    }

    /**
     * Sets the linked vessel operator, or null if none is linked.
     *
     * @param operator the linked vessel operator, or null if none is linked
     */
    public void setOperator(User operator) {
        this.operator = operator;
    }

    /**
     * Burns fuel. The fuel on board never goes below zero (FR-78).
     *
     * @param tonnes the fuel to burn in tons, zero or more
     * @throws IllegalArgumentException if {@code tonnes} is negative or not a number
     */
    public void consumeFuel(double tonnes) {
        if (Double.isNaN(tonnes) || tonnes < 0) {
            throw new IllegalArgumentException("Fuel to consume must be zero or more but was " + tonnes);
        }
        fuelCurrentT = Math.max(0.0, fuelCurrentT - tonnes);
    }

    /**
     * Tells whether the fuel on board is below a limit such as the minimum reserve (FR-33).
     *
     * @param thresholdT the limit in tons
     * @return {@code true} if the fuel on board is less than {@code thresholdT}
     */
    public boolean isLowFuel(double thresholdT) {
        return fuelCurrentT < thresholdT;
    }

    /**
     * Puts the vessel at a new position now. The heading is not changed.
     *
     * @param target the new position
     */
    public void moveTo(GeoPoint target) {
        moveTo(target, LocalDateTime.now());
    }

    /**
     * Puts the vessel at a new position and records when that happened, so that the next progress update
     * can be compared with it (FR-80). The heading is not changed.
     *
     * @param target the new position
     * @param at when the vessel was at that position
     */
    public void moveTo(GeoPoint target, LocalDateTime at) {
        this.position = Objects.requireNonNull(target, "target");
        this.positionUpdatedAt = Objects.requireNonNull(at, "at");
    }

    /**
     * Returns when the position last changed.
     *
     * @return the time, or {@code null} if the position never changed since the vessel was added
     */
    public LocalDateTime getPositionUpdatedAt() {
        return positionUpdatedAt;
    }

    /**
     * Sets when the position last changed.
     *
     * @param positionUpdatedAt the time, or {@code null}
     */
    public void setPositionUpdatedAt(LocalDateTime positionUpdatedAt) {
        this.positionUpdatedAt = positionUpdatedAt;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Vessel objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Vessel other)) {
            return false;
        }
        return vesselId != 0 && vesselId == other.getVesselId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Vessel.class.getSimpleName().hashCode();
    }
}
