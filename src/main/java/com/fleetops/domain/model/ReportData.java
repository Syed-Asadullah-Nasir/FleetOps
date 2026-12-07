package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Content of a generated report, one section per voyage (FR-61). */
public class ReportData implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String reportType;
    private final String parameters;
    private final String title;
    private final LocalDateTime generatedAt;
    private final String generatedBy;
    private final boolean noData;
    private final String message;
    private final ArrayList<VoyageSection> voyages;

    /** Creates the content of a report. */
    public ReportData(String reportType, String parameters, String title, LocalDateTime generatedAt,
                      String generatedBy, String message, List<VoyageSection> voyages) {
        this.reportType = reportType;
        this.parameters = parameters;
        this.title = title;
        this.generatedAt = generatedAt;
        this.generatedBy = generatedBy;
        this.message = message;
        this.voyages = new ArrayList<>(voyages);
        this.noData = this.voyages.isEmpty();
    }

    /** Returns the kind of report. */
    public String getReportType() {
        return reportType;
    }

    /** Returns the parameters the report was generated with. */
    public String getParameters() {
        return parameters;
    }

    /** Returns the one-line title. */
    public String getTitle() {
        return title;
    }

    /** Returns when the report was generated. */
    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    /** Returns the full name of the user who generated the report. */
    public String getGeneratedBy() {
        return generatedBy;
    }

    /** Tells whether the report has no records (FR-88). */
    public boolean isNoData() {
        return noData;
    }

    /** Returns the line below the title. */
    public String getMessage() {
        return message;
    }

    /** Returns the voyage sections. */
    public List<VoyageSection> getVoyages() {
        return Collections.unmodifiableList(voyages);
    }

    /** The part of a report that describes one voyage: vessel, route, distance, fuel, alerts and incidents. */
    public static class VoyageSection implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private final int voyageId;
        private final String vessel;
        private final String origin;
        private final String destination;
        private final String status;
        private final LocalDateTime departureTime;
        private final LocalDateTime eta;
        private final Double distanceNm;
        private final Double estFuelT;
        private final Boolean fuelSufficient;
        private final ArrayList<double[]> route;
        private final ArrayList<String> alerts;
        private final ArrayList<String> incidents;

        /** Creates a voyage section. */
        public VoyageSection(int voyageId, String vessel, String origin, String destination, String status,
                             LocalDateTime departureTime, LocalDateTime eta, Double distanceNm, Double estFuelT,
                             Boolean fuelSufficient, List<double[]> route, List<String> alerts,
                             List<String> incidents) {
            this.voyageId = voyageId;
            this.vessel = vessel;
            this.origin = origin;
            this.destination = destination;
            this.status = status;
            this.departureTime = departureTime;
            this.eta = eta;
            this.distanceNm = distanceNm;
            this.estFuelT = estFuelT;
            this.fuelSufficient = fuelSufficient;
            this.route = new ArrayList<>(route);
            this.alerts = new ArrayList<>(alerts);
            this.incidents = new ArrayList<>(incidents);
        }

        /** Returns the voyage id. */
        public int getVoyageId() {
            return voyageId;
        }

        /** Returns the vessel code and name. */
        public String getVessel() {
            return vessel;
        }

        /** Returns the origin port name. */
        public String getOrigin() {
            return origin;
        }

        /** Returns the destination port name. */
        public String getDestination() {
            return destination;
        }

        /** Returns the voyage status name. */
        public String getStatus() {
            return status;
        }

        /** Returns the departure time. */
        public LocalDateTime getDepartureTime() {
            return departureTime;
        }

        /** Returns the estimated arrival. */
        public LocalDateTime getEta() {
            return eta;
        }

        /** Returns the route distance. */
        public Double getDistanceNm() {
            return distanceNm;
        }

        /** Returns the estimated fuel. */
        public Double getEstFuelT() {
            return estFuelT;
        }

        /** Returns whether the fuel is sufficient. */
        public Boolean getFuelSufficient() {
            return fuelSufficient;
        }

        /** Returns the route. */
        public List<double[]> getRoute() {
            List<double[]> copy = new ArrayList<>();
            route.forEach(p -> copy.add(p.clone()));
            return copy;
        }

        /** Returns the alert lines. */
        public List<String> getAlerts() {
            return Collections.unmodifiableList(alerts);
        }

        /** Returns the incident lines. */
        public List<String> getIncidents() {
            return Collections.unmodifiableList(incidents);
        }
    }
}
