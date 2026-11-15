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

/**
 * A port that voyages start from or end at (FR-12 to FR-16).
 */
@Entity
@Table(name = "ports")
public class Port implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the port is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "port_id")
    private int portId;

    /** The port ID from the fleet file or the Administrator, for example KWT-1 (FR-86). */
    @Column(name = "code", nullable = false, length = 20, unique = true)
    private String code;

    /** The port name. */
    @Column(name = "name", nullable = false, length = 80, unique = true)
    private String name;

    /** The country, or null if it is not known. */
    @Column(name = "country", length = 60)
    private String country;

    /** Whether the port can be used for voyages. */
    @Column(name = "active", nullable = false)
    private boolean active = true;

    /** The position of the port. */
    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "lng", nullable = false))
    private GeoPoint location;

    /**
     * Creates an empty Port. Needed by Hibernate; use the other constructor in code.
     */
    public Port() {
    }

    /**
     * Creates an active port.
     *
     * @param code the port ID, for example KWT-1
     * @param name the port name
     * @param country the country, or null if not known
     * @param location the position
     */
    public Port(String code, String name, String country, GeoPoint location) {
        this.code = code;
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
     * Returns the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86).
     *
     * @return the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86)
     */
    public String getCode() {
        return code;
    }

    /**
     * Sets the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86).
     *
     * @param code the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86)
     */
    public void setCode(String code) {
        this.code = code;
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
     * Returns the country, or null if it is not known.
     *
     * @return the country, or null if it is not known
     */
    public String getCountry() {
        return country;
    }

    /**
     * Sets the country, or null if it is not known.
     *
     * @param country the country, or null if it is not known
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
        return portId != 0 && portId == other.getPortId();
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
