package com.fleetops.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * A generated report. The report data is kept as bytes made with Java serialization;
 * {@code serialVersionUID} is fixed so that an incompatible file can be detected (FR-61 to FR-65, NFR-24).
 */
@Entity
@Table(name = "reports")
public class Report implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the report is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private int reportId;

    /** The kind of report. */
    @Column(name = "report_type", nullable = false, length = 40)
    private String reportType;

    /** The user who generated the report. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "generated_by", nullable = false)
    private User generatedBy;

    /** When the report was generated. */
    @Column(name = "generated_at", nullable = false)
    private LocalDateTime generatedAt;

    /** The serialized report data. */
    @Column(name = "payload", nullable = false)
    private byte[] payload = null;

    /** The parameters the report was generated with, or null. */
    @Column(name = "parameters", length = 255)
    private String parameters;

    /**
     * Creates an empty Report. Needed by Hibernate; use the other constructor in code.
     */
    public Report() {
    }

    /**
     * Creates a report generated now.
     *
     * @param reportType the kind of report
     * @param generatedBy the user
     * @param parameters the parameters, or null
     * @param payload the serialized data
     */
    public Report(String reportType, User generatedBy, String parameters, byte[] payload) {
        this.reportType = reportType;
        this.generatedBy = generatedBy;
        this.parameters = parameters;
        this.payload = payload == null ? null : payload.clone();
        this.generatedAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the report is saved).
     *
     * @return the id (0 until the report is saved)
     */
    public int getReportId() {
        return reportId;
    }

    /**
     * Sets the id (0 until the report is saved).
     *
     * @param reportId the id (0 until the report is saved)
     */
    public void setReportId(int reportId) {
        this.reportId = reportId;
    }

    /**
     * Returns the kind of report.
     *
     * @return the kind of report
     */
    public String getReportType() {
        return reportType;
    }

    /**
     * Sets the kind of report.
     *
     * @param reportType the kind of report
     */
    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    /**
     * Returns the user who generated the report.
     *
     * @return the user who generated the report
     */
    public User getGeneratedBy() {
        return generatedBy;
    }

    /**
     * Sets the user who generated the report.
     *
     * @param generatedBy the user who generated the report
     */
    public void setGeneratedBy(User generatedBy) {
        this.generatedBy = generatedBy;
    }

    /**
     * Returns when the report was generated.
     *
     * @return when the report was generated
     */
    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    /**
     * Sets when the report was generated.
     *
     * @param generatedAt when the report was generated
     */
    public void setGeneratedAt(LocalDateTime generatedAt) {
        this.generatedAt = generatedAt;
    }

    /**
     * Returns the serialized report data.
     *
     * @return the serialized report data
     */
    public byte[] getPayload() {
        return payload == null ? null : payload.clone();
    }

    /**
     * Sets the serialized report data.
     *
     * @param payload the serialized report data
     */
    public void setPayload(byte[] payload) {
        this.payload = payload == null ? null : payload.clone();
    }

    /**
     * Returns the parameters the report was generated with, or null.
     *
     * @return the parameters the report was generated with, or null
     */
    public String getParameters() {
        return parameters;
    }

    /**
     * Sets the parameters the report was generated with, or null.
     *
     * @param parameters the parameters the report was generated with, or null
     */
    public void setParameters(String parameters) {
        this.parameters = parameters;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Report objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Report other)) {
            return false;
        }
        return reportId != 0 && reportId == other.getReportId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Report.class.getSimpleName().hashCode();
    }
}
