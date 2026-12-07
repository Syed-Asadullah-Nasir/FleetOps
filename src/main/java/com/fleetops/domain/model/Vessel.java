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

/** A vessel of the fleet (FR-07 to FR-11). */
@Entity
@Table(name = "vessels")
public class Vessel implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "vessel_id")
    private int vesselId;

    @Column(name = "code", nullable = false, length = 20, unique = true)
    private String code;

    @Column(name = "name", nullable = false, length = 80, unique = true)
    private String name;

    @Column(name = "cargo_type", nullable = false, length = 40)
    private String cargoType;

    @Column(name = "fuel_capacity_t")
    private Double fuelCapacityT;

    @Column(name = "fuel_current_t", nullable = false)
    private double fuelCurrentT;

    @Column(name = "fuel_burn_t_per_nm")
    private Double fuelBurnPerNm;

    @Column(name = "speed_knots", nullable = false)
    private double speedKnots;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private VesselStatus status = VesselStatus.IDLE;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "heading_deg", nullable = false)
    private double heading;

    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "current_lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "current_lng", nullable = false))
    private GeoPoint position;

    @Column(name = "position_updated_at")
    private LocalDateTime positionUpdatedAt;

    @ManyToOne
    @JoinColumn(name = "operator_id")
    private User operator;

    /** Creates an empty Vessel. */
    public Vessel() {
    }

    /** Creates an idle vessel. */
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

    /** Returns the id (0 until the vessel is saved). */
    public int getVesselId() {
        return vesselId;
    }

    /** Sets the id (0 until the vessel is saved). */
    public void setVesselId(int vesselId) {
        this.vesselId = vesselId;
    }

    /** Returns the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86). */
    public String getCode() {
        return code;
    }

    /** Sets the vessel ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86). */
    public void setCode(String code) {
        this.code = code;
    }

    /** Returns the vessel name. */
    public String getName() {
        return name;
    }

    /** Sets the vessel name. */
    public void setName(String name) {
        this.name = name;
    }

    /** Returns the type of cargo. */
    public String getCargoType() {
        return cargoType;
    }

    /** Sets the type of cargo. */
    public void setCargoType(String cargoType) {
        this.cargoType = cargoType;
    }

    /** Returns the fuel tank capacity in tons, or null if it is not known. */
    public Double getFuelCapacityT() {
        return fuelCapacityT;
    }

    /** Sets the fuel tank capacity in tons, or null if it is not known. */
    public void setFuelCapacityT(Double fuelCapacityT) {
        this.fuelCapacityT = fuelCapacityT;
    }

    /** Returns the fuel on board in tons. */
    public double getFuelCurrentT() {
        return fuelCurrentT;
    }

    /** Sets the fuel on board in tons. */
    public void setFuelCurrentT(double fuelCurrentT) {
        this.fuelCurrentT = fuelCurrentT;
    }

    /** Returns the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33). */
    public Double getFuelBurnPerNm() {
        return fuelBurnPerNm;
    }

    /** Sets the vessel's own fuel burn in tons per nautical mile, or null to use the system default (FR-33). */
    public void setFuelBurnPerNm(Double fuelBurnPerNm) {
        this.fuelBurnPerNm = fuelBurnPerNm;
    }

    /** Returns the speed in knots. */
    public double getSpeedKnots() {
        return speedKnots;
    }

    /** Sets the speed in knots. */
    public void setSpeedKnots(double speedKnots) {
        this.speedKnots = speedKnots;
    }

    /** Returns the operational status. */
    public VesselStatus getStatus() {
        return status;
    }

    /** Sets the operational status. */
    public void setStatus(VesselStatus status) {
        this.status = status;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns the heading in degrees. */
    public double getHeading() {
        return heading;
    }

    /** Sets the heading in degrees. */
    public void setHeading(double heading) {
        this.heading = heading;
    }

    /** Returns the current position. */
    public GeoPoint getPosition() {
        return position;
    }

    /** Sets the current position. */
    public void setPosition(GeoPoint position) {
        this.position = position;
    }

    /** Returns the linked vessel operator, or null if none is linked. */
    public User getOperator() {
        return operator;
    }

    /** Sets the linked vessel operator, or null if none is linked. */
    public void setOperator(User operator) {
        this.operator = operator;
    }

    /** Burns fuel. */
    public void consumeFuel(double tonnes) {
        if (Double.isNaN(tonnes) || tonnes < 0) {
            throw new IllegalArgumentException("Fuel to consume must be zero or more but was " + tonnes);
        }
        fuelCurrentT = Math.max(0.0, fuelCurrentT - tonnes);
    }

    /** Tells whether the fuel on board is below a limit such as the minimum reserve (FR-33). */
    public boolean isLowFuel(double thresholdT) {
        return fuelCurrentT < thresholdT;
    }

    /** Puts the vessel at a new position now. */
    public void moveTo(GeoPoint target) {
        moveTo(target, LocalDateTime.now());
    }

    /** Moves the vessel and records when, for the next progress update (FR-80). */
    public void moveTo(GeoPoint target, LocalDateTime at) {
        this.position = Objects.requireNonNull(target, "target");
        this.positionUpdatedAt = Objects.requireNonNull(at, "at");
    }

    /** Returns when the position last changed. */
    public LocalDateTime getPositionUpdatedAt() {
        return positionUpdatedAt;
    }

    /** Sets when the position last changed. */
    public void setPositionUpdatedAt(LocalDateTime positionUpdatedAt) {
        this.positionUpdatedAt = positionUpdatedAt;
    }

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

    @Override
    public int hashCode() {
        return Vessel.class.getSimpleName().hashCode();
    }
}
