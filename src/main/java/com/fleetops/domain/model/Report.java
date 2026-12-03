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

/** A generated report. */
@Entity
@Table(name = "reports")
public class Report implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "report_id")
    private int reportId;

    @Column(name = "report_type", nullable = false, length = 40)
    private String reportType;

    @ManyToOne(optional = false)
    @JoinColumn(name = "generated_by", nullable = false)
    private User generatedBy;

    @Column(name = "generated_at", nullable = false)
    private LocalDateTime generatedAt;

    @Column(name = "payload", nullable = false)
    private byte[] payload = null;

    @Column(name = "parameters", length = 255)
    private String parameters;

    /** Creates an empty Report. */
    public Report() {
    }

    /** Creates a report generated now. */
    public Report(String reportType, User generatedBy, String parameters, byte[] payload) {
        this.reportType = reportType;
        this.generatedBy = generatedBy;
        this.parameters = parameters;
        this.payload = payload == null ? null : payload.clone();
        this.generatedAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the report is saved). */
    public int getReportId() {
        return reportId;
    }

    /** Sets the id (0 until the report is saved). */
    public void setReportId(int reportId) {
        this.reportId = reportId;
    }

    /** Returns the kind of report. */
    public String getReportType() {
        return reportType;
    }

    /** Sets the kind of report. */
    public void setReportType(String reportType) {
        this.reportType = reportType;
    }

    /** Returns the user who generated the report. */
    public User getGeneratedBy() {
        return generatedBy;
    }

    /** Sets the user who generated the report. */
    public void setGeneratedBy(User generatedBy) {
        this.generatedBy = generatedBy;
    }

    /** Returns when the report was generated. */
    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    /** Sets when the report was generated. */
    public void setGeneratedAt(LocalDateTime generatedAt) {
        this.generatedAt = generatedAt;
    }

    /** Returns the serialized report data. */
    public byte[] getPayload() {
        return payload == null ? null : payload.clone();
    }

    /** Sets the serialized report data. */
    public void setPayload(byte[] payload) {
        this.payload = payload == null ? null : payload.clone();
    }

    /** Returns the parameters the report was generated with, or null. */
    public String getParameters() {
        return parameters;
    }

    /** Sets the parameters the report was generated with, or null. */
    public void setParameters(String parameters) {
        this.parameters = parameters;
    }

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

    @Override
    public int hashCode() {
        return Report.class.getSimpleName().hashCode();
    }
}
