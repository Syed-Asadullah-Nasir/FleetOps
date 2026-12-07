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

/** A restricted area drawn as a polygon on the map (FR-17 to FR-22). */
@Entity
@Table(name = "restricted_areas")
public class RestrictedArea implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "restricted_area_id")
    private int areaId;

    @Column(name = "name", nullable = false, length = 100, unique = true)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @ManyToOne(optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "restricted_area_points", joinColumns = @JoinColumn(name = "restricted_area_id"))
    @OrderColumn(name = "seq")
    private List<GeoPoint> vertices = new ArrayList<>();

    private transient GeoPolygon polygon = null;

    /** Creates an empty RestrictedArea. */
    public RestrictedArea() {
    }

    /** Creates an active restricted area. */
    public RestrictedArea(String name, String description, RiskLevel riskLevel, User createdBy, List<GeoPoint> vertices) {
        this.name = name;
        this.description = description;
        this.riskLevel = riskLevel;
        this.createdBy = createdBy;
        setVertices(vertices);
        this.createdAt = this.updatedAt;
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

    /** Returns the description. */
    public String getDescription() {
        return description;
    }

    /** Sets the description. */
    public void setDescription(String description) {
        this.description = description;
    }

    /** Returns whether the area is active. */
    public boolean isActive() {
        return active;
    }

    /** Sets whether the area is active. */
    public void setActive(boolean active) {
        this.active = active;
    }

    /** Returns the user who created the area. */
    public User getCreatedBy() {
        return createdBy;
    }

    /** Sets the user who created the area. */
    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns the risk level. */
    public RiskLevel getRiskLevel() {
        return riskLevel;
    }

    /** Sets the risk level. */
    public void setRiskLevel(RiskLevel riskLevel) {
        this.riskLevel = riskLevel;
    }

    /** Returns when the area was created. */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Sets when the area was created. */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** Returns when the area was last changed. */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /** Sets when the area was last changed. */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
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

    /** Tells whether a point lies inside the area or on its edge. */
    public boolean contains(GeoPoint point) {
        return polygon().contains(point);
    }

    /** Tells whether the straight line between two points touches the area. */
    public boolean intersects(GeoPoint from, GeoPoint to) {
        return polygon().intersects(from, to);
    }

    /** Returns how far a point lies from the area, for the "approaching restricted area" alert (FR-38). */
    public double distanceNmTo(GeoPoint point) {
        return polygon().distanceNmTo(point);
    }

    /** Activates the area so that it is used in route calculation and conflict checks (FR-19). */
    public void activate() {
        this.active = true;
        this.updatedAt = LocalDateTime.now();
    }

    /** Deactivates the area so that it is ignored in route calculation and conflict checks (FR-19). */
    public void deactivate() {
        this.active = false;
        this.updatedAt = LocalDateTime.now();
    }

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

    @Override
    public int hashCode() {
        return RestrictedArea.class.getSimpleName().hashCode();
    }
}
