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

/** The navigable water, stored as one polygon (FR-12 to FR-16). */
@Entity
@Table(name = "navigable_area")
public class NavigableArea implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "area_id")
    private int areaId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @Convert(converter = PolygonWktConverter.class)
    @Column(name = "polygon_wkt", nullable = false)
    private List<GeoPoint> vertices = new ArrayList<>();

    private transient GeoPolygon polygon = null;

    /** Creates an empty NavigableArea. */
    public NavigableArea() {
    }

    /** Creates the navigable area. */
    public NavigableArea(String name, List<GeoPoint> vertices) {
        this.name = name;
        setVertices(vertices);
    }

    /** Returns the id (0 until the area is saved). */
    public int getAreaId() {
        return areaId;
    }

    /** Sets the id (0 until the area is saved). */
    public void setAreaId(int areaId) {
        this.areaId = areaId;
    }

    /** Returns the name. */
    public String getName() {
        return name;
    }

    /** Sets the name. */
    public void setName(String name) {
        this.name = name;
    }

    /** Returns when the area was last changed. */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /** Sets when the area was last changed. */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns the corners of the polygon. */
    public List<GeoPoint> getVertices() {
        return Collections.unmodifiableList(vertices);
    }

    /** Replaces the corners of the polygon. */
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

    /** Tells whether a point lies inside the navigable water or on its edge. */
    public boolean contains(GeoPoint point) {
        return polygon().contains(point);
    }

    /** Tells how far a point lies outside the navigable water (FR-14, FR-71). */
    public double distanceNmTo(GeoPoint point) {
        return polygon().distanceNmTo(point);
    }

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

    @Override
    public int hashCode() {
        return NavigableArea.class.getSimpleName().hashCode();
    }
}
