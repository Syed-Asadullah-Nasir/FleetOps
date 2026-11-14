package com.fleetops.domain.model;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentStatus;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * A request for help from a vessel operator (FR-49 to FR-51). It uses the same statuses as an incident.
 */
public class AssistanceRequest implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the request is saved). */
    private int requestId;
    /** The vessel operator who asked for help. */
    private User requestedBy;
    /** The dispatcher who handles the request, or null. */
    private User assignedTo;
    /** The kind of help. */
    private AssistanceType assistanceType;
    /** The handling status. */
    private IncidentStatus status = IncidentStatus.OPEN;
    /** When the request was made. */
    private LocalDateTime createdAt;
    /** The dispatcher's response, or null. */
    private String response;
    /** When the request was closed, or null. */
    private LocalDateTime closedAt;
    /** The optimistic-locking version. */
    private int version;
    /** The vessel that needs help. */
    private Vessel vessel;
    /** The related incident, or null. */
    private Incident incident;

    /**
     * Creates an empty AssistanceRequest. Needed by Hibernate; use the other constructor in code.
     */
    public AssistanceRequest() {
    }

    /**
     * Creates an open request made now.
     *
     * @param vessel the vessel
     * @param incident the related incident, or null
     * @param requestedBy the requesting operator
     * @param assistanceType the kind of help
     */
    public AssistanceRequest(Vessel vessel, Incident incident, User requestedBy, AssistanceType assistanceType) {
        this.vessel = vessel;
        this.incident = incident;
        this.requestedBy = requestedBy;
        this.assistanceType = assistanceType;
        this.createdAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the request is saved).
     *
     * @return the id (0 until the request is saved)
     */
    public int getRequestId() {
        return requestId;
    }

    /**
     * Sets the id (0 until the request is saved).
     *
     * @param requestId the id (0 until the request is saved)
     */
    public void setRequestId(int requestId) {
        this.requestId = requestId;
    }

    /**
     * Returns the vessel operator who asked for help.
     *
     * @return the vessel operator who asked for help
     */
    public User getRequestedBy() {
        return requestedBy;
    }

    /**
     * Sets the vessel operator who asked for help.
     *
     * @param requestedBy the vessel operator who asked for help
     */
    public void setRequestedBy(User requestedBy) {
        this.requestedBy = requestedBy;
    }

    /**
     * Returns the dispatcher who handles the request, or null.
     *
     * @return the dispatcher who handles the request, or null
     */
    public User getAssignedTo() {
        return assignedTo;
    }

    /**
     * Sets the dispatcher who handles the request, or null.
     *
     * @param assignedTo the dispatcher who handles the request, or null
     */
    public void setAssignedTo(User assignedTo) {
        this.assignedTo = assignedTo;
    }

    /**
     * Returns the kind of help.
     *
     * @return the kind of help
     */
    public AssistanceType getAssistanceType() {
        return assistanceType;
    }

    /**
     * Sets the kind of help.
     *
     * @param assistanceType the kind of help
     */
    public void setAssistanceType(AssistanceType assistanceType) {
        this.assistanceType = assistanceType;
    }

    /**
     * Returns the handling status.
     *
     * @return the handling status
     */
    public IncidentStatus getStatus() {
        return status;
    }

    /**
     * Sets the handling status.
     *
     * @param status the handling status
     */
    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    /**
     * Returns when the request was made.
     *
     * @return when the request was made
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Sets when the request was made.
     *
     * @param createdAt when the request was made
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * Returns the dispatcher's response, or null.
     *
     * @return the dispatcher's response, or null
     */
    public String getResponse() {
        return response;
    }

    /**
     * Sets the dispatcher's response, or null.
     *
     * @param response the dispatcher's response, or null
     */
    public void setResponse(String response) {
        this.response = response;
    }

    /**
     * Returns when the request was closed, or null.
     *
     * @return when the request was closed, or null
     */
    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    /**
     * Sets when the request was closed, or null.
     *
     * @param closedAt when the request was closed, or null
     */
    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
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
     * Returns the vessel that needs help.
     *
     * @return the vessel that needs help
     */
    public Vessel getVessel() {
        return vessel;
    }

    /**
     * Sets the vessel that needs help.
     *
     * @param vessel the vessel that needs help
     */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /**
     * Returns the related incident, or null.
     *
     * @return the related incident, or null
     */
    public Incident getIncident() {
        return incident;
    }

    /**
     * Sets the related incident, or null.
     *
     * @param incident the related incident, or null
     */
    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved AssistanceRequest objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AssistanceRequest other)) {
            return false;
        }
        return requestId != 0 && requestId == other.requestId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return AssistanceRequest.class.getSimpleName().hashCode();
    }
}
