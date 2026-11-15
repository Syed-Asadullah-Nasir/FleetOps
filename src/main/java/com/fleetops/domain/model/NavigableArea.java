package com.fleetops.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The navigable water, stored as one polygon (FR-12 to FR-16).
 */
@Entity
@Table(name = "navigable_area")
public class NavigableArea implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the area is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "area_id")
    private int areaId;

    /** The name. */
    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** When the area was last changed. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** The optimistic-locking version. */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    /** The corners of the polygon. */
    @Convert(converter = PolygonWktConverter.class)
    @Column(name = "polygon_wkt", nullable = false)
    private List<GeoPoint> vertices = new ArrayList<>();

    /** Cached geometry built from the corners. */
    private transient GeoPolygon polygon = null;

    /**
     * Creates an empty NavigableArea. Needed by Hibernate; use the other constructor in code.
     */
    public NavigableArea() {
    }

    /**
     * Creates the navigable area.
     *
     * @param name the name
     * @param vertices the corners, at least 3 points
     */
    public NavigableArea(String name, List<GeoPoint> vertices) {
        this.name = name;
        setVertices(vertices);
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
     * Tells whether a point lies inside the navigable water or on its edge.
     *
     * @param point the point to test
     * @return {@code true} if the point is inside
     * @throws IllegalArgumentException if the area has fewer than 3 corners
     */
    public boolean contains(GeoPoint point) {
        return polygon().contains(point);
    }

    /**
     * Tells how far a point lies outside the navigable water (FR-14, FR-71).
     *
     * @param point the point to measure
     * @return {@code 0} if the point is inside or on the edge, otherwise the distance to the water in
     *         nautical miles
     * @throws IllegalArgumentException if the area has fewer than 3 corners
     */
    public double distanceNmTo(GeoPoint point) {
        return polygon().distanceNmTo(point);
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved NavigableArea objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof NavigableArea other)) {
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
        return NavigableArea.class.getSimpleName().hashCode();
    }
}
