package com.fleetops.service.fleet;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Reads the TA's fleet JSON file (FR-11, FR-12) with Jackson and checks every record.
 *
 * <p>The file is only read, never written (FR-15). Coordinates must be [lat, lng] (NFR-25); a file
 * that says otherwise is rejected instead of being swapped silently. Every problem is collected with
 * the record it belongs to, so the Administrator sees all of them at once (FR-11). Fields the
 * importer does not use, such as {@code destination} or {@code boundingBox}, are ignored.
 */
public class FleetFileReader {

    /** Longest port or vessel ID; the same as the database column. */
    public static final int MAX_CODE_LENGTH = 20;

    /** Longest port or vessel name; the same as the database columns. */
    public static final int MAX_NAME_LENGTH = 80;

    /** Longest cargo type; the same as the database column. */
    public static final int MAX_CARGO_LENGTH = 40;

    /** Largest speed the database column can hold, in knots. */
    public static final double MAX_SPEED_KNOTS = 999.99;

    /** Largest amount of fuel the database column can hold, in tons. */
    public static final double MAX_FUEL_T = 99_999_999.99;

    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates a reader.
     */
    public FleetFileReader() {
        // nothing to set up
    }

    /**
     * Reads a fleet file.
     *
     * @param file the file to read
     * @param problems receives every problem found, in plain words
     * @return the contents, or {@code null} if the file could not be read as a JSON object at all;
     *         when {@code problems} is not empty the contents must not be imported
     */
    public FleetFile read(Path file, List<String> problems) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(problems, "problems");
        JsonNode root;
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length == 0) {
                problems.add("The file " + file.getFileName() + " is empty.");
                return null;
            }
            root = mapper.readTree(bytes);
        } catch (JsonProcessingException e) {
            problems.add("The file is not valid JSON" + where(e.getLocation()) + ": " + e.getOriginalMessage());
            return null;
        } catch (IOException e) {
            problems.add("The file " + file + " cannot be read: " + e.getMessage());
            return null;
        }
        if (root == null || !root.isObject()) {
            problems.add("The file must contain one JSON object with navigableWater, ports and fleet.");
            return null;
        }
        checkFormat(root, problems);
        String scenario = root.path("scenario").path("name").isTextual() ? root.path("scenario").path("name").asText() : null;
        List<GeoPoint> water = readWater(root.get("navigableWater"), problems);
        List<FleetFile.PortRecord> ports = readPorts(root.get("ports"), problems);
        List<FleetFile.VesselRecord> vessels = readVessels(root.get("fleet"), problems);
        return new FleetFile(scenario, water, ports, vessels);
    }

    private static String where(JsonLocation location) {
        if (location == null || location.getLineNr() < 0) {
            return "";
        }
        return " (line " + location.getLineNr() + ", column " + location.getColumnNr() + ")";
    }

    private static void checkFormat(JsonNode root, List<String> problems) {
        JsonNode format = root.get("coordinateFormat");
        if (format != null && !format.isNull()) {
            String normalized = format.asText().replaceAll("\\s", "").toLowerCase(Locale.ROOT);
            if (!normalized.equals("[lat,lng]")) {
                problems.add("The file says its coordinates are " + format.asText() + ", but only [lat, lng] is "
                        + "supported. Coordinates are never swapped automatically.");
            }
        }
        JsonNode units = root.get("units");
        if (units != null && units.isObject()) {
            String speed = units.path("speed").asText("knots").trim().toLowerCase(Locale.ROOT);
            String fuel = units.path("fuel").asText("tons").trim().toLowerCase(Locale.ROOT);
            if (!speed.equals("knots")) {
                problems.add("The file gives speed in " + units.path("speed").asText() + ", but only knots is supported.");
            }
            if (!fuel.equals("tons") && !fuel.equals("tonnes")) {
                problems.add("The file gives fuel in " + units.path("fuel").asText() + ", but only tons is supported.");
            }
        }
    }

    private static List<GeoPoint> readWater(JsonNode node, List<String> problems) {
        if (node == null || !node.isArray()) {
            problems.add("The file has no navigableWater list of [lat, lng] points.");
            return null;
        }
        List<GeoPoint> points = new ArrayList<>();
        boolean allGood = true;
        for (int i = 0; i < node.size(); i++) {
            GeoPoint p = point(node.get(i), "Navigable water point " + (i + 1), problems);
            if (p == null) {
                allGood = false;
            } else {
                points.add(p);
            }
        }
        return allGood ? points : null;
    }

    private List<FleetFile.PortRecord> readPorts(JsonNode node, List<String> problems) {
        List<FleetFile.PortRecord> ports = new ArrayList<>();
        if (node == null || !node.isArray()) {
            problems.add("The file has no ports list.");
            return ports;
        }
        Set<String> codes = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode port = node.get(i);
            String label = label("Port", i, port, "id");
            if (!port.isObject()) {
                problems.add(label + ": must be an object with id, name and position.");
                continue;
            }
            int before = problems.size();
            String code = text(port, "id", label, MAX_CODE_LENGTH, problems);
            String name = text(port, "name", label, MAX_NAME_LENGTH, problems);
            GeoPoint position = point(port.get("position"), label + " position", problems);
            unique(code, codes, label, "ID", problems);
            unique(name, names, label, "name", problems);
            if (problems.size() == before) {
                ports.add(new FleetFile.PortRecord(code, name, position));
            }
        }
        return ports;
    }

    private List<FleetFile.VesselRecord> readVessels(JsonNode node, List<String> problems) {
        List<FleetFile.VesselRecord> vessels = new ArrayList<>();
        if (node == null || !node.isArray()) {
            problems.add("The file has no fleet list.");
            return vessels;
        }
        Set<String> codes = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode vessel = node.get(i);
            String label = label("Vessel", i, vessel, "shipId");
            if (!vessel.isObject()) {
                problems.add(label + ": must be an object with shipId, name, position, speed, heading, fuel, cargo and status.");
                continue;
            }
            int before = problems.size();
            String code = text(vessel, "shipId", label, MAX_CODE_LENGTH, problems);
            String name = text(vessel, "name", label, MAX_NAME_LENGTH, problems);
            String cargo = text(vessel, "cargo", label, MAX_CARGO_LENGTH, problems);
            GeoPoint position = point(vessel.get("position"), label + " position", problems);
            Double speed = number(vessel, "speed", label, 0, MAX_SPEED_KNOTS, problems);
            Double heading = number(vessel, "heading", label, 0, 360, problems);
            Double fuel = number(vessel, "fuel", label, 0, MAX_FUEL_T, problems);
            VesselStatus status = status(vessel, label, problems);
            unique(code, codes, label, "ID", problems);
            unique(name, names, label, "name", problems);
            if (problems.size() == before) {
                vessels.add(new FleetFile.VesselRecord(code, name, cargo, speed, heading, fuel, status, position));
            }
        }
        return vessels;
    }

    private static String label(String kind, int index, JsonNode record, String idField) {
        JsonNode id = record.isObject() ? record.get(idField) : null;
        return kind + " " + (index + 1) + (id != null && id.isTextual() && !id.asText().isBlank() ? " (" + id.asText().trim() + ")" : "");
    }

    private static String text(JsonNode record, String field, String label, int maxLength, List<String> problems) {
        JsonNode value = record.get(field);
        if (value == null || value.isNull()) {
            problems.add(label + ": " + field + " is missing.");
            return null;
        }
        if (!value.isTextual()) {
            problems.add(label + ": " + field + " must be text.");
            return null;
        }
        String text = value.asText().trim();
        if (text.isEmpty()) {
            problems.add(label + ": " + field + " is empty.");
            return null;
        }
        if (text.length() > maxLength) {
            problems.add(label + ": " + field + " can have at most " + maxLength + " characters.");
            return null;
        }
        return text;
    }

    private static Double number(JsonNode record, String field, String label, double min, double max, List<String> problems) {
        JsonNode value = record.get(field);
        if (value == null || value.isNull()) {
            problems.add(label + ": " + field + " is missing.");
            return null;
        }
        if (!value.isNumber()) {
            problems.add(label + ": " + field + " must be a number.");
            return null;
        }
        double number = value.asDouble();
        if (number < min || number > max) {
            problems.add(label + ": " + field + " must be from " + plain(min) + " to " + plain(max) + " but is " + plain(number) + ".");
            return null;
        }
        return number;
    }

    private static VesselStatus status(JsonNode record, String label, List<String> problems) {
        JsonNode value = record.get("status");
        if (value == null || value.isNull()) {
            problems.add(label + ": status is missing.");
            return null;
        }
        String status = value.asText().trim().toLowerCase(Locale.ROOT);
        switch (status) {
            case "normal":
                return VesselStatus.IDLE;
            case "retired":
                return VesselStatus.RETIRED;
            default:
                problems.add(label + ": status \"" + value.asText() + "\" is not supported (allowed: normal, retired).");
                return null;
        }
    }

    private static GeoPoint point(JsonNode node, String label, List<String> problems) {
        if (node == null || !node.isArray() || node.size() != 2 || !node.get(0).isNumber() || !node.get(1).isNumber()) {
            problems.add(label + " must be [lat, lng] with two numbers.");
            return null;
        }
        double lat = node.get(0).asDouble();
        double lng = node.get(1).asDouble();
        if (lat < -90 || lat > 90) {
            problems.add(label + ": latitude " + plain(lat) + " is outside -90 to 90.");
            return null;
        }
        if (lng < -180 || lng > 180) {
            problems.add(label + ": longitude " + plain(lng) + " is outside -180 to 180.");
            return null;
        }
        return new GeoPoint(lat, lng);
    }

    private static void unique(String value, Set<String> seen, String label, String what, List<String> problems) {
        if (value != null && !seen.add(value.toLowerCase(Locale.ROOT))) {
            problems.add(label + ": the " + what + " " + value + " appears more than once in the file.");
        }
    }

    private static String plain(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15 ? String.valueOf((long) value) : String.valueOf(value);
    }
}
