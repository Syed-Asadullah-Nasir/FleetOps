package com.fleetops.domain.model;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/** An incident reported by a vessel operator (FR-45 to FR-48). */
@Entity
@Table(name = "incidents")
public class Incident implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "incident_id")
    private int incidentId;

    @ManyToOne
    @JoinColumn(name = "voyage_id")
    private Voyage voyage;

    @ManyToOne(optional = false)
    @JoinColumn(name = "reported_by", nullable = false)
    private User reportedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "incident_type", nullable = false)
    private IncidentType incidentType;

    @Column(name = "description", nullable = false)
    private String description;

    @Embedded
    @AttributeOverride(name = "lat", column = @Column(name = "lat", nullable = false))
    @AttributeOverride(name = "lng", column = @Column(name = "lng", nullable = false))
    private GeoPoint location;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(name = "reported_at", nullable = false)
    private LocalDateTime reportedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private IncidentSeverity severity;

    @Column(name = "response_text")
    private String response;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @ManyToOne(optional = false)
    @JoinColumn(name = "vessel_id", nullable = false)
    private Vessel vessel;

    /** Creates an empty Incident. */
    public Incident() {
    }

    /** Creates an open incident reported now. */
    public Incident(Vessel vessel, Voyage voyage, User reportedBy, IncidentType incidentType, String description, GeoPoint location, IncidentSeverity severity) {
        this.vessel = vessel;
        this.voyage = voyage;
        this.reportedBy = reportedBy;
        this.incidentType = incidentType;
        this.description = description;
        this.location = location;
        this.severity = severity;
        this.reportedAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the incident is saved). */
    public int getIncidentId() {
        return incidentId;
    }

    /** Sets the id (0 until the incident is saved). */
    public void setIncidentId(int incidentId) {
        this.incidentId = incidentId;
    }

    /** Returns the voyage at the time, or null. */
    public Voyage getVoyage() {
        return voyage;
    }

    /** Sets the voyage at the time, or null. */
    public void setVoyage(Voyage voyage) {
        this.voyage = voyage;
    }

    /** Returns the vessel operator who reported the incident. */
    public User getReportedBy() {
        return reportedBy;
    }

    /** Sets the vessel operator who reported the incident. */
    public void setReportedBy(User reportedBy) {
        this.reportedBy = reportedBy;
    }

    /** Returns the kind of incident. */
    public IncidentType getIncidentType() {
        return incidentType;
    }

    /** Sets the kind of incident. */
    public void setIncidentType(IncidentType incidentType) {
        this.incidentType = incidentType;
    }

    /** Returns the description. */
    public String getDescription() {
        return description;
    }

    /** Sets the description. */
    public void setDescription(String description) {
        this.description = description;
    }

    /** Returns where the incident happened. */
    public GeoPoint getLocation() {
        return location;
    }

    /** Sets where the incident happened. */
    public void setLocation(GeoPoint location) {
        this.location = location;
    }

    /** Returns the handling status. */
    public IncidentStatus getStatus() {
        return status;
    }

    /** Sets the handling status. */
    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    /** Returns when the incident was reported. */
    public LocalDateTime getReportedAt() {
        return reportedAt;
    }

    /** Sets when the incident was reported. */
    public void setReportedAt(LocalDateTime reportedAt) {
        this.reportedAt = reportedAt;
    }

    /** Returns the severity. */
    public IncidentSeverity getSeverity() {
        return severity;
    }

    /** Sets the severity. */
    public void setSeverity(IncidentSeverity severity) {
        this.severity = severity;
    }

    /** Returns the dispatcher's response, or null. */
    public String getResponse() {
        return response;
    }

    /** Sets the dispatcher's response, or null. */
    public void setResponse(String response) {
        this.response = response;
    }

    /** Returns when the incident was resolved, or null. */
    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    /** Sets when the incident was resolved, or null. */
    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns the vessel involved. */
    public Vessel getVessel() {
        return vessel;
    }

    /** Sets the vessel involved. */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Incident other)) {
            return false;
        }
        return incidentId != 0 && incidentId == other.getIncidentId();
    }

    @Override
    public int hashCode() {
        return Incident.class.getSimpleName().hashCode();
    }
}
