package com.fleetops.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;

/** One point of a voyage route (FR-25). */
@Entity
@Table(name = "route_waypoints")
public class Waypoint implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "waypoint_id")
    private int waypointId;

    @Column(name = "seq", nullable = false)
    private int seq;

    @Column(name = "is_exit_leg", nullable = false)
    private boolean exitLeg;

    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "lng", nullable = false))
    private GeoPoint point;

    /** Creates an empty Waypoint. */
    public Waypoint() {
    }

    /** Creates a waypoint. */
    public Waypoint(int seq, GeoPoint point, boolean exitLeg) {
        this.seq = seq;
        this.point = point;
        this.exitLeg = exitLeg;
    }

    /** Returns the id (0 until the waypoint is saved). */
    public int getWaypointId() {
        return waypointId;
    }

    /** Sets the id (0 until the waypoint is saved). */
    public void setWaypointId(int waypointId) {
        this.waypointId = waypointId;
    }

    /** Returns the position of this point in the route, starting at 1. */
    public int getSeq() {
        return seq;
    }

    /** Sets the position of this point in the route, starting at 1. */
    public void setSeq(int seq) {
        this.seq = seq;
    }

    /** Returns whether this point belongs to an exit route out of a restricted area (FR-68). */
    public boolean isExitLeg() {
        return exitLeg;
    }

    /** Sets whether this point belongs to an exit route out of a restricted area (FR-68). */
    public void setExitLeg(boolean exitLeg) {
        this.exitLeg = exitLeg;
    }

    /** Returns the position of the waypoint. */
    public GeoPoint getPoint() {
        return point;
    }

    /** Sets the position of the waypoint. */
    public void setPoint(GeoPoint point) {
        this.point = point;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Waypoint other)) {
            return false;
        }
        return waypointId != 0 && waypointId == other.getWaypointId();
    }

    @Override
    public int hashCode() {
        return Waypoint.class.getSimpleName().hashCode();
    }
}
