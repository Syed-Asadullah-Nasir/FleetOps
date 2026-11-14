package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;

/**
 * One point of a voyage route (FR-25). Points are numbered in travel order.
 */
public class Waypoint implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the waypoint is saved). */
    private int waypointId;
    /** The position of this point in the route, starting at 1. */
    private int seq;
    /** Whether this point belongs to an exit route out of a restricted area (FR-68). */
    private boolean exitLeg;
    /** The position of the waypoint. */
    private GeoPoint point;

    /**
     * Creates an empty Waypoint. Needed by Hibernate; use the other constructor in code.
     */
    public Waypoint() {
    }

    /**
     * Creates a waypoint.
     *
     * @param seq the position in the route
     * @param point the position
     * @param exitLeg whether it is part of an exit route
     */
    public Waypoint(int seq, GeoPoint point, boolean exitLeg) {
        this.seq = seq;
        this.point = point;
        this.exitLeg = exitLeg;
    }

    /**
     * Returns the id (0 until the waypoint is saved).
     *
     * @return the id (0 until the waypoint is saved)
     */
    public int getWaypointId() {
        return waypointId;
    }

    /**
     * Sets the id (0 until the waypoint is saved).
     *
     * @param waypointId the id (0 until the waypoint is saved)
     */
    public void setWaypointId(int waypointId) {
        this.waypointId = waypointId;
    }

    /**
     * Returns the position of this point in the route, starting at 1.
     *
     * @return the position of this point in the route, starting at 1
     */
    public int getSeq() {
        return seq;
    }

    /**
     * Sets the position of this point in the route, starting at 1.
     *
     * @param seq the position of this point in the route, starting at 1
     */
    public void setSeq(int seq) {
        this.seq = seq;
    }

    /**
     * Returns whether this point belongs to an exit route out of a restricted area (FR-68).
     *
     * @return whether this point belongs to an exit route out of a restricted area (FR-68)
     */
    public boolean isExitLeg() {
        return exitLeg;
    }

    /**
     * Sets whether this point belongs to an exit route out of a restricted area (FR-68).
     *
     * @param exitLeg whether this point belongs to an exit route out of a restricted area (FR-68)
     */
    public void setExitLeg(boolean exitLeg) {
        this.exitLeg = exitLeg;
    }

    /**
     * Returns the position of the waypoint.
     *
     * @return the position of the waypoint
     */
    public GeoPoint getPoint() {
        return point;
    }

    /**
     * Sets the position of the waypoint.
     *
     * @param point the position of the waypoint
     */
    public void setPoint(GeoPoint point) {
        this.point = point;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Waypoint objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Waypoint other)) {
            return false;
        }
        return waypointId != 0 && waypointId == other.waypointId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Waypoint.class.getSimpleName().hashCode();
    }
}
