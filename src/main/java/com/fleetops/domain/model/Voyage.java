package com.fleetops.domain.model;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A planned or running voyage of one vessel from an origin to a destination port (FR-23 to FR-32).
 *
 * <p>The state changes below follow the voyage statuses of FR-31. Starting and cancelling a voyage
 * is done by the voyage service.
 */
@Entity
@Table(name = "voyages")
public class Voyage implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the voyage is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "voyage_id")
    private int voyageId;

    /** The optimistic-locking version. */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    /** The voyage status. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private VoyageStatus status = VoyageStatus.PLANNED;

    /** Whether a route exists, is missing or was overridden. */
    @Enumerated(EnumType.STRING)
    @Column(name = "route_status", nullable = false)
    private RouteStatus routeStatus = RouteStatus.NO_ROUTE;

    /** The planned departure time. */
    @Column(name = "departure_time", nullable = false)
    private LocalDateTime departureTime;

    /** The estimated arrival time, or null if there is no route. */
    @Column(name = "eta")
    private LocalDateTime eta;

    /** The route length in nautical miles, or null if there is no route. */
    @Column(name = "distance_nm")
    private Double distanceNm;

    /** The estimated fuel need in tons, or null if not yet calculated. */
    @Column(name = "est_fuel_t")
    private Double estFuelT;

    /** The written reason for an override, or null. */
    @Column(name = "override_reason", length = 255)
    private String overrideReason;

    /** The starting position (a port or the vessel's position). */
    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "origin_lat"))
    @AttributeOverride(name = "lng", column = @Column(name = "origin_lng"))
    private GeoPoint originPoint;

    /** Whether the fuel on board plus the reserve is enough, or null if not yet checked. */
    @Column(name = "fuel_sufficient")
    private Boolean fuelSufficient;

    /** The missing fuel in tons, or null if not yet checked. */
    @Column(name = "fuel_shortfall_t")
    private Double fuelShortfallT;

    /** The vessel that sails the voyage. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "vessel_id", nullable = false)
    private Vessel vessel;

    /** The origin port, or null if the voyage starts at the vessel's position. */
    @ManyToOne
    @JoinColumn(name = "origin_port_id")
    private Port origin;

    /** The destination port. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "destination_port_id", nullable = false)
    private Port destination;

    /** The dispatcher who planned the voyage. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "planned_by", nullable = false)
    private User plannedBy;

    /** The route waypoints in travel order. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "voyage_id", nullable = false)
    @OrderBy("seq")
    private List<Waypoint> route = new ArrayList<>();

    /** The events of the voyage. */
    @OneToMany(mappedBy = "voyage", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("eventTime")
    private List<VoyageEvent> history = new ArrayList<>();

    /**
     * The message of the last route calculation, for example why no route is available (FR-26, FR-75).
     * Not stored in the database; it is set by the voyage service for the planner and the alerts.
     */
    private transient String routeMessage;

    /**
     * Creates an empty Voyage. Needed by Hibernate; use the other constructor in code.
     */
    public Voyage() {
    }

    /**
     * Creates a planned voyage without a route.
     *
     * @param vessel the vessel
     * @param origin the origin port, or null
     * @param destination the destination port
     * @param plannedBy the planning dispatcher
     * @param departureTime the planned departure time
     */
    public Voyage(Vessel vessel, Port origin, Port destination, User plannedBy, LocalDateTime departureTime) {
        this.vessel = vessel;
        this.origin = origin;
        this.destination = destination;
        this.plannedBy = plannedBy;
        this.departureTime = departureTime;
    }

    /**
     * Returns the id (0 until the voyage is saved).
     *
     * @return the id (0 until the voyage is saved)
     */
    public int getVoyageId() {
        return voyageId;
    }

    /**
     * Sets the id (0 until the voyage is saved).
     *
     * @param voyageId the id (0 until the voyage is saved)
     */
    public void setVoyageId(int voyageId) {
        this.voyageId = voyageId;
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
     * Returns the voyage status.
     *
     * @return the voyage status
     */
    public VoyageStatus getStatus() {
        return status;
    }

    /**
     * Sets the voyage status.
     *
     * @param status the voyage status
     */
    public void setStatus(VoyageStatus status) {
        this.status = status;
    }

    /**
     * Returns whether a route exists, is missing or was overridden.
     *
     * @return whether a route exists, is missing or was overridden
     */
    public RouteStatus getRouteStatus() {
        return routeStatus;
    }

    /**
     * Sets whether a route exists, is missing or was overridden.
     *
     * @param routeStatus whether a route exists, is missing or was overridden
     */
    public void setRouteStatus(RouteStatus routeStatus) {
        this.routeStatus = routeStatus;
    }

    /**
     * Returns the planned departure time.
     *
     * @return the planned departure time
     */
    public LocalDateTime getDepartureTime() {
        return departureTime;
    }

    /**
     * Sets the planned departure time.
     *
     * @param departureTime the planned departure time
     */
    public void setDepartureTime(LocalDateTime departureTime) {
        this.departureTime = departureTime;
    }

    /**
     * Returns the estimated arrival time, or null if there is no route.
     *
     * @return the estimated arrival time, or null if there is no route
     */
    public LocalDateTime getEta() {
        return eta;
    }

    /**
     * Sets the estimated arrival time, or null if there is no route.
     *
     * @param eta the estimated arrival time, or null if there is no route
     */
    public void setEta(LocalDateTime eta) {
        this.eta = eta;
    }

    /**
     * Returns the route length in nautical miles, or null if there is no route.
     *
     * @return the route length in nautical miles, or null if there is no route
     */
    public Double getDistanceNm() {
        return distanceNm;
    }

    /**
     * Sets the route length in nautical miles, or null if there is no route.
     *
     * @param distanceNm the route length in nautical miles, or null if there is no route
     */
    public void setDistanceNm(Double distanceNm) {
        this.distanceNm = distanceNm;
    }

    /**
     * Returns the estimated fuel need in tons, or null if not yet calculated.
     *
     * @return the estimated fuel need in tons, or null if not yet calculated
     */
    public Double getEstFuelT() {
        return estFuelT;
    }

    /**
     * Sets the estimated fuel need in tons, or null if not yet calculated.
     *
     * @param estFuelT the estimated fuel need in tons, or null if not yet calculated
     */
    public void setEstFuelT(Double estFuelT) {
        this.estFuelT = estFuelT;
    }

    /**
     * Returns the written reason for an override, or null.
     *
     * @return the written reason for an override, or null
     */
    public String getOverrideReason() {
        return overrideReason;
    }

    /**
     * Sets the written reason for an override, or null.
     *
     * @param overrideReason the written reason for an override, or null
     */
    public void setOverrideReason(String overrideReason) {
        this.overrideReason = overrideReason;
    }

    /**
     * Returns the starting position (a port or the vessel's position).
     *
     * @return the starting position (a port or the vessel's position)
     */
    public GeoPoint getOriginPoint() {
        return originPoint;
    }

    /**
     * Sets the starting position (a port or the vessel's position).
     *
     * @param originPoint the starting position (a port or the vessel's position)
     */
    public void setOriginPoint(GeoPoint originPoint) {
        this.originPoint = originPoint;
    }

    /**
     * Returns whether the fuel on board plus the reserve is enough, or null if not yet checked.
     *
     * @return whether the fuel on board plus the reserve is enough, or null if not yet checked
     */
    public Boolean getFuelSufficient() {
        return fuelSufficient;
    }

    /**
     * Sets whether the fuel on board plus the reserve is enough, or null if not yet checked.
     *
     * @param fuelSufficient whether the fuel on board plus the reserve is enough, or null if not yet checked
     */
    public void setFuelSufficient(Boolean fuelSufficient) {
        this.fuelSufficient = fuelSufficient;
    }

    /**
     * Returns the missing fuel in tons, or null if not yet checked.
     *
     * @return the missing fuel in tons, or null if not yet checked
     */
    public Double getFuelShortfallT() {
        return fuelShortfallT;
    }

    /**
     * Sets the missing fuel in tons, or null if not yet checked.
     *
     * @param fuelShortfallT the missing fuel in tons, or null if not yet checked
     */
    public void setFuelShortfallT(Double fuelShortfallT) {
        this.fuelShortfallT = fuelShortfallT;
    }

    /**
     * Returns the vessel that sails the voyage.
     *
     * @return the vessel that sails the voyage
     */
    public Vessel getVessel() {
        return vessel;
    }

    /**
     * Sets the vessel that sails the voyage.
     *
     * @param vessel the vessel that sails the voyage
     */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /**
     * Returns the origin port, or null if the voyage starts at the vessel's position.
     *
     * @return the origin port, or null if the voyage starts at the vessel's position
     */
    public Port getOrigin() {
        return origin;
    }

    /**
     * Sets the origin port, or null if the voyage starts at the vessel's position.
     *
     * @param origin the origin port, or null if the voyage starts at the vessel's position
     */
    public void setOrigin(Port origin) {
        this.origin = origin;
    }

    /**
     * Returns the destination port.
     *
     * @return the destination port
     */
    public Port getDestination() {
        return destination;
    }

    /**
     * Sets the destination port.
     *
     * @param destination the destination port
     */
    public void setDestination(Port destination) {
        this.destination = destination;
    }

    /**
     * Returns the dispatcher who planned the voyage.
     *
     * @return the dispatcher who planned the voyage
     */
    public User getPlannedBy() {
        return plannedBy;
    }

    /**
     * Sets the dispatcher who planned the voyage.
     *
     * @param plannedBy the dispatcher who planned the voyage
     */
    public void setPlannedBy(User plannedBy) {
        this.plannedBy = plannedBy;
    }

    /**
     * Returns the route waypoints in travel order.
     *
     * @return the route waypoints in travel order
     */
    public List<Waypoint> getRoute() {
        return route;
    }

    /**
     * Returns the events of the voyage.
     *
     * @return the events of the voyage
     */
    public List<VoyageEvent> getHistory() {
        return history;
    }

    /**
     * Returns the message of the last route calculation, for example why no route is available
     * (FR-26, FR-75). It is not stored, so a voyage loaded from the database has none.
     *
     * @return the message, or {@code null}
     */
    public String getRouteMessage() {
        return routeMessage;
    }

    /**
     * Sets the message of the last route calculation.
     *
     * @param routeMessage the message, or {@code null}
     */
    public void setRouteMessage(String routeMessage) {
        this.routeMessage = routeMessage;
    }

    /**
     * Puts the voyage on hold (FR-27, FR-70).
     *
     * @throws IllegalStateException if the voyage is already completed or cancelled
     */
    public void hold() {
        requireNotFinished("hold");
        this.status = VoyageStatus.HELD;
    }

    /**
     * Replaces the route with a new one to another port and marks the voyage as diverted (FR-28).
     *
     * @param newRoute the new waypoints in travel order, at least one
     * @throws IllegalArgumentException if {@code newRoute} is empty
     * @throws IllegalStateException if the voyage is already completed or cancelled
     */
    public void divert(List<Waypoint> newRoute) {
        Objects.requireNonNull(newRoute, "newRoute");
        if (newRoute.isEmpty()) {
            throw new IllegalArgumentException("A diverted voyage needs at least one waypoint");
        }
        requireNotFinished("divert");
        List<Waypoint> copy = new ArrayList<>(newRoute);
        this.route.clear();
        this.route.addAll(copy);
        this.routeStatus = RouteStatus.ROUTED;
        this.status = VoyageStatus.DIVERTED;
    }

    /**
     * Marks the voyage as overridden although no route is available (FR-29).
     *
     * @param reason the written reason, not blank
     * @throws IllegalArgumentException if the reason is null or blank
     * @throws IllegalStateException if the voyage is already completed or cancelled
     */
    public void override(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("An override needs a written reason");
        }
        requireNotFinished("override");
        this.overrideReason = reason.trim();
        this.routeStatus = RouteStatus.OVERRIDDEN;
    }

    /**
     * Marks the voyage as completed, for example when the vessel reaches its destination (FR-59).
     *
     * @throws IllegalStateException if the voyage is already completed or cancelled
     */
    public void complete() {
        requireNotFinished("complete");
        this.status = VoyageStatus.COMPLETED;
    }

    /**
     * Replaces the route waypoints. The list object itself is kept, so Hibernate can track removed points.
     *
     * @param route the new waypoints in travel order
     */
    public void setRoute(List<Waypoint> route) {
        List<Waypoint> copy = new ArrayList<>(route);
        this.route.clear();
        this.route.addAll(copy);
    }

    /**
     * Replaces the voyage history. The list object itself is kept, so Hibernate can track removed events.
     *
     * @param history the new events
     */
    public void setHistory(List<VoyageEvent> history) {
        List<VoyageEvent> copy = new ArrayList<>(history);
        this.history.clear();
        this.history.addAll(copy);
    }

    private void requireNotFinished(String action) {
        if (status == VoyageStatus.COMPLETED || status == VoyageStatus.CANCELLED) {
            throw new IllegalStateException("Cannot " + action + " a voyage that is " + status);
        }
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Voyage objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Voyage other)) {
            return false;
        }
        return voyageId != 0 && voyageId == other.getVoyageId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Voyage.class.getSimpleName().hashCode();
    }
}
