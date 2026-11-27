package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The content of a generated report: one section for each voyage with its vessel, route, distance, fuel,
 * alerts and incidents (FR-61). An object of this class is what is turned into bytes with Java
 * serialization, stored in {@code reports.payload} and written to an export file (FR-62).
 *
 * <p>{@code serialVersionUID} is fixed, so a file written by an incompatible version of this class is
 * detected when it is read (NFR-24, FR-65). The class is a normal class, not a record, because the
 * version check does not apply to records. It only holds text, numbers and dates, so that it does not
 * depend on database objects.
 */
public class ReportData implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The kind of report, for example {@code VOYAGE} or {@code PERIOD}. */
    private final String reportType;
    /** The parameters the report was generated with, as shown to the reader. */
    private final String parameters;
    /** The one-line title. */
    private final String title;
    /** When the report was generated. */
    private final LocalDateTime generatedAt;
    /** The full name of the user who generated it. */
    private final String generatedBy;
    /** True when the report has no voyage section (FR-88). */
    private final boolean noData;
    /** The line below the title; says that there is no data when there is none. */
    private final String message;
    /** The voyage sections, in the order they are shown. */
    private final ArrayList<VoyageSection> voyages;

    /**
     * Creates the content of a report.
     *
     * @param reportType the kind of report, for example {@code VOYAGE} or {@code PERIOD}
     * @param parameters the parameters the report was generated with, shown to the reader
     * @param title a one-line title
     * @param generatedAt when the report was generated
     * @param generatedBy the full name of the user who generated it
     * @param message a line below the title; for a report without records it says that there is no data (FR-88)
     * @param voyages the voyage sections, empty if there are no records
     */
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

    /**
     * Returns the kind of report.
     *
     * @return the kind of report
     */
    public String getReportType() {
        return reportType;
    }

    /**
     * Returns the parameters the report was generated with.
     *
     * @return the parameters as text
     */
    public String getParameters() {
        return parameters;
    }

    /**
     * Returns the one-line title.
     *
     * @return the title
     */
    public String getTitle() {
        return title;
    }

    /**
     * Returns when the report was generated.
     *
     * @return the time of generation
     */
    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    /**
     * Returns the full name of the user who generated the report.
     *
     * @return the user's full name
     */
    public String getGeneratedBy() {
        return generatedBy;
    }

    /**
     * Tells whether the report has no records (FR-88).
     *
     * @return {@code true} if there is no voyage section
     */
    public boolean isNoData() {
        return noData;
    }

    /**
     * Returns the line below the title. For a report without records it states that there is no data.
     *
     * @return the message
     */
    public String getMessage() {
        return message;
    }

    /**
     * Returns the voyage sections.
     *
     * @return an unmodifiable list, empty if there is no data
     */
    public List<VoyageSection> getVoyages() {
        return Collections.unmodifiableList(voyages);
    }

    /**
     * The part of a report that describes one voyage: vessel, route, distance, fuel, alerts and incidents.
     * It has its own fixed {@code serialVersionUID} (NFR-24).
     */
    public static class VoyageSection implements Serializable {

        /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
        @Serial
        private static final long serialVersionUID = 1L;

        /** The id of the voyage. */
        private final int voyageId;
        /** The vessel code and name. */
        private final String vessel;
        /** The origin port name, or "Current position [lat, lng]" for a voyage that started at sea. */
        private final String origin;
        /** The destination port name. */
        private final String destination;
        /** The voyage status name. */
        private final String status;
        /** The departure time, or null. */
        private final LocalDateTime departureTime;
        /** The estimated arrival, or null. */
        private final LocalDateTime eta;
        /** The route distance in nautical miles, or null without a route. */
        private final Double distanceNm;
        /** The estimated fuel in tons, or null. */
        private final Double estFuelT;
        /** Whether the fuel is sufficient, or null if it was not checked. */
        private final Boolean fuelSufficient;
        /** The route as [latitude, longitude] pairs (NFR-25); empty without a route. */
        private final ArrayList<double[]> route;
        /** One text line per alert of the voyage. */
        private final ArrayList<String> alerts;
        /** One text line per incident of the voyage. */
        private final ArrayList<String> incidents;

        /**
         * Creates a voyage section.
         *
         * @param voyageId the voyage id
         * @param vessel the vessel code and name
         * @param origin the origin port name, or the position a voyage from sea started from
         * @param destination the destination port name
         * @param status the voyage status name
         * @param departureTime the departure time, or null
         * @param eta the estimated arrival, or null
         * @param distanceNm the route distance in nautical miles, or null if there is no route
         * @param estFuelT the estimated fuel in tons, or null
         * @param fuelSufficient whether the fuel is sufficient, or null if not checked
         * @param route the route as {@code [latitude, longitude]} pairs, empty if there is none
         * @param alerts one text line per alert of the voyage
         * @param incidents one text line per incident of the voyage
         */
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

        /**
         * Returns the voyage id.
         *
         * @return the voyage id
         */
        public int getVoyageId() {
            return voyageId;
        }

        /**
         * Returns the vessel code and name.
         *
         * @return the vessel
         */
        public String getVessel() {
            return vessel;
        }

        /**
         * Returns the origin port name.
         *
         * @return the origin
         */
        public String getOrigin() {
            return origin;
        }

        /**
         * Returns the destination port name.
         *
         * @return the destination
         */
        public String getDestination() {
            return destination;
        }

        /**
         * Returns the voyage status name.
         *
         * @return the status
         */
        public String getStatus() {
            return status;
        }

        /**
         * Returns the departure time.
         *
         * @return the departure time, or {@code null}
         */
        public LocalDateTime getDepartureTime() {
            return departureTime;
        }

        /**
         * Returns the estimated arrival.
         *
         * @return the estimated arrival, or {@code null}
         */
        public LocalDateTime getEta() {
            return eta;
        }

        /**
         * Returns the route distance.
         *
         * @return the distance in nautical miles, or {@code null} if there is no route
         */
        public Double getDistanceNm() {
            return distanceNm;
        }

        /**
         * Returns the estimated fuel.
         *
         * @return the fuel in tons, or {@code null}
         */
        public Double getEstFuelT() {
            return estFuelT;
        }

        /**
         * Returns whether the fuel is sufficient.
         *
         * @return the result, or {@code null} if it was not checked
         */
        public Boolean getFuelSufficient() {
            return fuelSufficient;
        }

        /**
         * Returns the route.
         *
         * @return a copy of the {@code [latitude, longitude]} pairs, empty if there is no route
         */
        public List<double[]> getRoute() {
            List<double[]> copy = new ArrayList<>();
            route.forEach(p -> copy.add(p.clone()));
            return copy;
        }

        /**
         * Returns the alert lines.
         *
         * @return an unmodifiable list, possibly empty
         */
        public List<String> getAlerts() {
            return Collections.unmodifiableList(alerts);
        }

        /**
         * Returns the incident lines.
         *
         * @return an unmodifiable list, possibly empty
         */
        public List<String> getIncidents() {
            return Collections.unmodifiableList(incidents);
        }
    }
}
