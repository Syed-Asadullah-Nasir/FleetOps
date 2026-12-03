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

/** A port that voyages start from or end at (FR-12 to FR-16). */
@Entity
@Table(name = "ports")
public class Port implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "port_id")
    private int portId;

    @Column(name = "code", nullable = false, length = 20, unique = true)
    private String code;

    @Column(name = "name", nullable = false, length = 80, unique = true)
    private String name;

    @Column(name = "country", length = 60)
    private String country;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "lng", nullable = false))
    private GeoPoint location;

    /** Creates an empty Port. */
    public Port() {
    }

    /** Creates an active port. */
    public Port(String code, String name, String country, GeoPoint location) {
        this.code = code;
        this.name = name;
        this.country = country;
        this.location = location;
    }

    /** Returns the id (0 until the port is saved). */
    public int getPortId() {
        return portId;
    }

    /** Sets the id (0 until the port is saved). */
    public void setPortId(int portId) {
        this.portId = portId;
    }

    /** Returns the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86). */
    public String getCode() {
        return code;
    }

    /** Sets the port ID from the fleet file or the Administrator, for example KWT-1 (FR-86). */
    public void setCode(String code) {
        this.code = code;
    }

    /** Returns the port name. */
    public String getName() {
        return name;
    }

    /** Sets the port name. */
    public void setName(String name) {
        this.name = name;
    }

    /** Returns the country, or null if it is not known. */
    public String getCountry() {
        return country;
    }

    /** Sets the country, or null if it is not known. */
    public void setCountry(String country) {
        this.country = country;
    }

    /** Returns whether the port can be used for voyages. */
    public boolean isActive() {
        return active;
    }

    /** Sets whether the port can be used for voyages. */
    public void setActive(boolean active) {
        this.active = active;
    }

    /** Returns the position of the port. */
    public GeoPoint getLocation() {
        return location;
    }

    /** Sets the position of the port. */
    public void setLocation(GeoPoint location) {
        this.location = location;
    }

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

    @Override
    public int hashCode() {
        return Port.class.getSimpleName().hashCode();
    }
}
