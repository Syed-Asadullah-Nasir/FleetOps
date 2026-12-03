package com.fleetops.service.admin;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.ReportRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Generates voyage reports, stores them and opens them again (FR-61, FR-62, FR-65, FR-88). */
public class ReportService {

    public static final String TYPE_VOYAGE = "VOYAGE";
    public static final String TYPE_PERIOD = "PERIOD";
    public static final String PARAM_VOYAGE_ID = "voyageId";
    public static final String PARAM_FROM = "from";
    public static final String PARAM_TO = "to";

    private static final String WHAT = "report";

    private final ReportRepository reports;
    private final VoyageRepository voyages;
    private final AlertRepository alerts;
    private final IncidentRepository incidents;
    private final AuthService auth;

    /** Creates the service. */
    public ReportService(ReportRepository reports, VoyageRepository voyages, AlertRepository alerts,
                         IncidentRepository incidents, AuthService auth) {
        this.reports = Objects.requireNonNull(reports, "reports");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /** Generates a report. */
    public Report generate(String type, Map<String, String> parameters) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        Map<String, String> given = parameters == null ? Map.of() : parameters;
        if (TYPE_VOYAGE.equals(type)) {
            return voyageReport(user, parseVoyageId(given.get(PARAM_VOYAGE_ID)));
        }
        if (TYPE_PERIOD.equals(type)) {
            return periodReport(user, parseDate(given.get(PARAM_FROM), PARAM_FROM, "start"),
                    parseDate(given.get(PARAM_TO), PARAM_TO, "end"));
        }
        throw new ValidationException("type", "Please choose a report type: " + TYPE_VOYAGE + " or " + TYPE_PERIOD + ".");
    }

    /** Stores a generated report in the database (FR-62). */
    public void saveReport(Report report) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        Objects.requireNonNull(report, "report");
        if (report.getPayload() == null || report.getPayload().length == 0) {
            throw new ValidationException("payload", "The report has no content and was not saved.");
        }
        reports.saveReport(report);
    }

    /** Loads a stored report. */
    public Report loadReport(int reportId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        return reports.findById(reportId).orElseThrow(
                () -> new ValidationException("reportId", "The report no longer exists. Please reload the list."));
    }

    /** Returns the stored reports, newest first. */
    public List<Report> listReports() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        List<Report> all = new ArrayList<>(reports.findAll());
        all.sort(Comparator.comparing(Report::getGeneratedAt).reversed().thenComparing(Report::getReportId,
                Comparator.reverseOrder()));
        return all;
    }

    /** Reads the content of a stored report so that it can be displayed (FR-62). */
    public ReportData open(Report report) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        Objects.requireNonNull(report, "report");
        return SerialCodec.fromBytes(report.getPayload(), ReportData.class, WHAT);
    }

    /** Writes a report to a file (FR-62). */
    public void exportReport(Report report, Path file) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(file, "file");
        byte[] payload = report.getPayload();
        if (payload == null || payload.length == 0) {
            throw new ValidationException("payload", "The report has no content and cannot be exported.");
        }
        SerialCodec.writeFile(file, payload, WHAT);
    }

    /** Reads a report from an exported file so that it can be displayed (FR-62). */
    public ReportData importReport(Path file) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        return SerialCodec.fromBytes(SerialCodec.readFile(file, WHAT), ReportData.class, WHAT);
    }

    private Report voyageReport(User user, int voyageId) {
        Voyage voyage = voyages.findById(voyageId).orElseThrow(() -> new ValidationException(PARAM_VOYAGE_ID,
                "The voyage does not exist. Please choose another one."));
        ReportData.VoyageSection section = section(voyage, alertsByVoyage(), incidentsByVoyage());
        String title = "Voyage report: " + section.getVessel() + ", " + section.getOrigin() + " to "
                + section.getDestination();
        return build(user, TYPE_VOYAGE, PARAM_VOYAGE_ID + "=" + voyageId, title, "Voyage " + voyageId + ".",
                List.of(section));
    }

    private Report periodReport(User user, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new ValidationException(PARAM_FROM, "The start date must not be after the end date.");
        }
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<Voyage> inPeriod = voyages.findAll().stream()
                .filter(v -> v.getDepartureTime() != null && !v.getDepartureTime().isBefore(start)
                        && v.getDepartureTime().isBefore(end))
                .sorted(Comparator.comparing(Voyage::getDepartureTime).thenComparing(Voyage::getVoyageId))
                .toList();
        String title = "Voyage report: " + from + " to " + to;
        String parameters = PARAM_FROM + "=" + from + ";" + PARAM_TO + "=" + to;
        if (inPeriod.isEmpty()) {
            return build(user, TYPE_PERIOD, parameters, title,
                    "There is no data: no voyage departed from " + from + " to " + to + ".", List.of());
        }
        Map<Integer, List<String>> alertLines = alertsByVoyage();
        Map<Integer, List<String>> incidentLines = incidentsByVoyage();
        List<ReportData.VoyageSection> sections = inPeriod.stream()
                .map(v -> section(v, alertLines, incidentLines)).toList();
        return build(user, TYPE_PERIOD, parameters, title,
                sections.size() + (sections.size() == 1 ? " voyage" : " voyages") + " departed from " + from + " to "
                        + to + ".", sections);
    }

    private static Report build(User user, String type, String parameters, String title, String message,
                                List<ReportData.VoyageSection> sections) {
        ReportData data = new ReportData(type, parameters, title, LocalDateTime.now(), user.getFullName(), message,
                sections);
        Report report = new Report(type, user, parameters, SerialCodec.toBytes(data));
        report.setGeneratedAt(data.getGeneratedAt());
        return report;
    }

    private static ReportData.VoyageSection section(Voyage voyage, Map<Integer, List<String>> alertLines,
                                                    Map<Integer, List<String>> incidentLines) {
        List<double[]> route = voyage.getRoute().stream().sorted(Comparator.comparingInt(Waypoint::getSeq))
                .map(w -> new double[] {w.getPoint().lat(), w.getPoint().lng()}).toList();
        return new ReportData.VoyageSection(voyage.getVoyageId(),
                voyage.getVessel().getCode() + " " + voyage.getVessel().getName(), originText(voyage),
                voyage.getDestination().getName(), voyage.getStatus().name(), voyage.getDepartureTime(),
                voyage.getEta(), voyage.getDistanceNm(), voyage.getEstFuelT(), voyage.getFuelSufficient(), route,
                alertLines.getOrDefault(voyage.getVoyageId(), List.of()),
                incidentLines.getOrDefault(voyage.getVoyageId(), List.of()));
    }

    private static String originText(Voyage voyage) {
        if (voyage.getOrigin() != null) {
            return voyage.getOrigin().getName();
        }
        GeoPoint from = voyage.getOriginPoint();
        return from == null ? "Current position"
                : String.format(Locale.ROOT, "Current position [%.2f, %.2f]", from.lat(), from.lng());
    }

    private Map<Integer, List<String>> alertsByVoyage() {
        Map<Integer, List<String>> lines = new HashMap<>();
        alerts.findAll().stream().filter(a -> a.getVoyage() != null)
                .sorted(Comparator.comparing(Alert::getCreatedAt).thenComparing(Alert::getAlertId))
                .forEach(a -> lines.computeIfAbsent(a.getVoyage().getVoyageId(), k -> new ArrayList<>())
                        .add(String.format(Locale.ROOT, "%s %s (%s) at %s: %s", a.getSeverity(), a.getType(),
                                a.getStatus(), a.getCreatedAt(), a.getMessage())));
        return lines;
    }

    private Map<Integer, List<String>> incidentsByVoyage() {
        Map<Integer, List<String>> lines = new HashMap<>();
        incidents.findAll().stream().filter(i -> i.getVoyage() != null)
                .sorted(Comparator.comparing(Incident::getReportedAt).thenComparing(Incident::getIncidentId))
                .forEach(i -> lines.computeIfAbsent(i.getVoyage().getVoyageId(), k -> new ArrayList<>())
                        .add(String.format(Locale.ROOT, "%s %s (%s) at %s: %s", i.getSeverity(), i.getIncidentType(),
                                i.getStatus(), i.getReportedAt(), i.getDescription())));
        return lines;
    }

    private static int parseVoyageId(String text) {
        if (text == null || text.isBlank()) {
            throw new ValidationException(PARAM_VOYAGE_ID, "Please choose a voyage for the report.");
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new ValidationException(PARAM_VOYAGE_ID, "The voyage must be chosen from the list.");
        }
    }

    private static LocalDate parseDate(String text, String field, String label) {
        if (text == null || text.isBlank()) {
            throw new ValidationException(field, "Please enter the " + label + " date of the period.");
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ValidationException(field, "The " + label + " date must be a valid date like 2026-11-16.");
        }
    }
}
