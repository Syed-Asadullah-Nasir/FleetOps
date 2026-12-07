package com.fleetops.domain.model;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentStatus;
import jakarta.persistence.Column;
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

/** A request for help from a vessel operator (FR-49 to FR-51). */
@Entity
@Table(name = "assistance_requests")
public class AssistanceRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id")
    private int requestId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private User requestedBy;

    @ManyToOne
    @JoinColumn(name = "assigned_to")
    private User assignedTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "assistance_type", nullable = false)
    private AssistanceType assistanceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "response_text")
    private String response;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @ManyToOne(optional = false)
    @JoinColumn(name = "vessel_id", nullable = false)
    private Vessel vessel;

    @ManyToOne
    @JoinColumn(name = "incident_id")
    private Incident incident;

    /** Creates an empty AssistanceRequest. */
    public AssistanceRequest() {
    }

    /** Creates an open request made now. */
    public AssistanceRequest(Vessel vessel, Incident incident, User requestedBy, AssistanceType assistanceType) {
        this.vessel = vessel;
        this.incident = incident;
        this.requestedBy = requestedBy;
        this.assistanceType = assistanceType;
        this.createdAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the request is saved). */
    public int getRequestId() {
        return requestId;
    }

    /** Sets the id (0 until the request is saved). */
    public void setRequestId(int requestId) {
        this.requestId = requestId;
    }

    /** Returns the vessel operator who asked for help. */
    public User getRequestedBy() {
        return requestedBy;
    }

    /** Sets the vessel operator who asked for help. */
    public void setRequestedBy(User requestedBy) {
        this.requestedBy = requestedBy;
    }

    /** Returns the dispatcher who handles the request, or null. */
    public User getAssignedTo() {
        return assignedTo;
    }

    /** Sets the dispatcher who handles the request, or null. */
    public void setAssignedTo(User assignedTo) {
        this.assignedTo = assignedTo;
    }

    /** Returns the kind of help. */
    public AssistanceType getAssistanceType() {
        return assistanceType;
    }

    /** Sets the kind of help. */
    public void setAssistanceType(AssistanceType assistanceType) {
        this.assistanceType = assistanceType;
    }

    /** Returns the handling status. */
    public IncidentStatus getStatus() {
        return status;
    }

    /** Sets the handling status. */
    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    /** Returns when the request was made. */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Sets when the request was made. */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** Returns the dispatcher's response, or null. */
    public String getResponse() {
        return response;
    }

    /** Sets the dispatcher's response, or null. */
    public void setResponse(String response) {
        this.response = response;
    }

    /** Returns when the request was closed, or null. */
    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    /** Sets when the request was closed, or null. */
    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }

    /** Returns the optimistic-locking version. */
    public int getVersion() {
        return version;
    }

    /** Sets the optimistic-locking version. */
    public void setVersion(int version) {
        this.version = version;
    }

    /** Returns the vessel that needs help. */
    public Vessel getVessel() {
        return vessel;
    }

    /** Sets the vessel that needs help. */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /** Returns the related incident, or null. */
    public Incident getIncident() {
        return incident;
    }

    /** Sets the related incident, or null. */
    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AssistanceRequest other)) {
            return false;
        }
        return requestId != 0 && requestId == other.getRequestId();
    }

    @Override
    public int hashCode() {
        return AssistanceRequest.class.getSimpleName().hashCode();
    }
}
