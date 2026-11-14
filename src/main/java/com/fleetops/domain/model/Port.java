package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;

/**
 * A port that voyages start from or end at (FR-12 to FR-16).
 */
public class Port implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the port is saved). */
    private int portId;
    /** The port name. */
    private String name;
    /** The country. */
    private String country;
    /** Whether the port can be used for voyages. */
    private boolean active = true;
    /** The position of the port. */
    private GeoPoint location;

    /**
     * Creates an empty Port. Needed by Hibernate; use the other constructor in code.
     */
    public Port() {
    }

    /**
     * Creates an active port.
     *
     * @param name the port name
     * @param country the country
     * @param location the position
     */
    public Port(String name, String country, GeoPoint location) {
        this.name = name;
        this.country = country;
        this.location = location;
    }

    /**
     * Returns the id (0 until the port is saved).
     *
     * @return the id (0 until the port is saved)
     */
    public int getPortId() {
        return portId;
    }

    /**
     * Sets the id (0 until the port is saved).
     *
     * @param portId the id (0 until the port is saved)
     */
    public void setPortId(int portId) {
        this.portId = portId;
    }

    /**
     * Returns the port name.
     *
     * @return the port name
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the port name.
     *
     * @param name the port name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Returns the country.
     *
     * @return the country
     */
    public String getCountry() {
        return country;
    }

    /**
     * Sets the country.
     *
     * @param country the country
     */
    public void setCountry(String country) {
        this.country = country;
    }

    /**
     * Returns whether the port can be used for voyages.
     *
     * @return whether the port can be used for voyages
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Sets whether the port can be used for voyages.
     *
     * @param active whether the port can be used for voyages
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * Returns the position of the port.
     *
     * @return the position of the port
     */
    public GeoPoint getLocation() {
        return location;
    }

    /**
     * Sets the position of the port.
     *
     * @param location the position of the port
     */
    public void setLocation(GeoPoint location) {
        this.location = location;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Port objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Port other)) {
            return false;
        }
        return portId != 0 && portId == other.portId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Port.class.getSimpleName().hashCode();
    }
}
