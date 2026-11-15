package com.fleetops.domain.model;

import com.fleetops.domain.enums.RiskLevel;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A restricted area drawn as a polygon on the map (FR-17 to FR-22).
 *
 * <p>Only active areas are used in route calculation and conflict checks (FR-19).
 */
@Entity
@Table(name = "restricted_areas")
public class RestrictedArea implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the area is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "restricted_area_id")
    private int areaId;

    /** The name. */
    @Column(name = "name", nullable = false, length = 100, unique = true)
    private String name;

    /** The description. */
    @Column(name = "description", length = 255)
    private String description;

    /** Whether the area is active. */
    @Column(name = "active", nullable = false)
    private boolean active = true;

    /** The user who created the area. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    /** The optimistic-locking version. */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    /** The risk level. */
    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    /** When the area was created. */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** When the area was last changed. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** The corners of the polygon. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "restricted_area_points", joinColumns = @JoinColumn(name = "restricted_area_id"))
    @OrderColumn(name = "seq")
    private List<GeoPoint> vertices = new ArrayList<>();

    /** Cached geometry built from the corners. */
    private transient GeoPolygon polygon = null;

    /**
     * Creates an empty RestrictedArea. Needed by Hibernate; use the other constructor in code.
     */
    public RestrictedArea() {
    }

    /**
     * Creates an active restricted area.
     *
     * @param name the name
     * @param description the description
     * @param riskLevel the risk level
     * @param createdBy the creating user
     * @param vertices the corners, at least 3 points
     */
    public RestrictedArea(String name, String description, RiskLevel riskLevel, User createdBy, List<GeoPoint> vertices) {
        this.name = name;
        this.description = description;
        this.riskLevel = riskLevel;
        this.createdBy = createdBy;
        setVertices(vertices);
        this.createdAt = this.updatedAt;
    }

    /**
     * Returns the id (0 until the area is saved).
     *
     * @return the id (0 until the area is saved)
     */
    public int getAreaId() {
        return areaId;
    }

    /**
     * Sets the id (0 until the area is saved).
     *
     * @param areaId the id (0 until the area is saved)
     */
    public void setAreaId(int areaId) {
        this.areaId = areaId;
    }

    /**
     * Returns the name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the name.
     *
     * @param name the name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Returns the description.
     *
     * @return the description
     */
    public String getDescription() {
        return description;
    }

    /**
     * Sets the description.
     *
     * @param description the description
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Returns whether the area is active.
     *
     * @return whether the area is active
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Sets whether the area is active.
     *
     * @param active whether the area is active
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * Returns the user who created the area.
     *
     * @return the user who created the area
     */
    public User getCreatedBy() {
        return createdBy;
    }

    /**
     * Sets the user who created the area.
     *
     * @param createdBy the user who created the area
     */
    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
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
     * Returns the risk level.
     *
     * @return the risk level
     */
    public RiskLevel getRiskLevel() {
        return riskLevel;
    }

    /**
     * Sets the risk level.
     *
     * @param riskLevel the risk level
     */
    public void setRiskLevel(RiskLevel riskLevel) {
        this.riskLevel = riskLevel;
    }

    /**
     * Returns when the area was created.
     *
     * @return when the area was created
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Sets when the area was created.
     *
     * @param createdAt when the area was created
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * Returns when the area was last changed.
     *
     * @return when the area was last changed
     */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /**
     * Sets when the area was last changed.
     *
     * @param updatedAt when the area was last changed
     */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Returns the corners of the polygon.
     *
     * @return an unmodifiable list of the corners
     */
    public List<GeoPoint> getVertices() {
        return Collections.unmodifiableList(vertices);
    }

    /**
     * Replaces the corners of the polygon.
     *
     * @param newVertices the new corners, at least 3 points
     * @throws IllegalArgumentException if there are fewer than 3 points
     */
    public void setVertices(List<GeoPoint> newVertices) {
        GeoPolygon checked = new GeoPolygon(newVertices);
        this.vertices = new ArrayList<>(newVertices);
        this.polygon = checked;
        this.updatedAt = LocalDateTime.now();
    }

    private GeoPolygon polygon() {
        if (polygon == null) {
            polygon = new GeoPolygon(vertices);
        }
        return polygon;
    }

    /**
     * Tells whether a point lies inside the area or on its edge.
     *
     * @param point the point to test
     * @return {@code true} if the point is inside the area
     * @throws IllegalArgumentException if the area has fewer than 3 corners
     */
    public boolean contains(GeoPoint point) {
        return polygon().contains(point);
    }

    /**
     * Tells whether the straight line between two points touches the area.
     *
     * @param from start of the line
     * @param to end of the line
     * @return {@code true} if the line crosses, touches or lies inside the area
     * @throws IllegalArgumentException if the area has fewer than 3 corners
     */
    public boolean intersects(GeoPoint from, GeoPoint to) {
        return polygon().intersects(from, to);
    }

    /**
     * Returns how far a point lies from the area, for the "approaching restricted area" alert (FR-38).
     *
     * @param point the point
     * @return {@code 0} if the point is inside the area or on its edge, otherwise the distance to the
     *         nearest edge in nautical miles
     * @throws IllegalArgumentException if the area has fewer than 3 corners
     */
    public double distanceNmTo(GeoPoint point) {
        return polygon().distanceNmTo(point);
    }

    /**
     * Activates the area so that it is used in route calculation and conflict checks (FR-19).
     */
    public void activate() {
        this.active = true;
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * Deactivates the area so that it is ignored in route calculation and conflict checks (FR-19).
     */
    public void deactivate() {
        this.active = false;
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved RestrictedArea objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RestrictedArea other)) {
            return false;
        }
        return areaId != 0 && areaId == other.getAreaId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return RestrictedArea.class.getSimpleName().hashCode();
    }
}
