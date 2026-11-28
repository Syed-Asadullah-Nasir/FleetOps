package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
class FleetFileReaderTest {

    @TempDir
    Path dir;

    private final FleetFileReader reader = new FleetFileReader();
    private final List<String> problems = new ArrayList<>();

    private Path file(String json) throws IOException {
        Path file = dir.resolve("fleet-" + System.nanoTime() + ".json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    private static final String WATER = "\"navigableWater\": [[0,0],[0,2],[2,2],[2,0],[0,0]]";

    private static String fleet(String ports, String vessels) {
        return "{ \"coordinateFormat\": \"[lat, lng]\", " + WATER + ", \"ports\": [" + ports + "], \"fleet\": [" + vessels + "] }";
    }

    private static final String PORT = "{ \"id\": \"P-1\", \"name\": \"Port One\", \"position\": [1.0, 1.0] }";

    private static String vessel(String id, String name, String extra) {
        return "{ \"shipId\": \"" + id + "\", \"name\": \"" + name + "\", \"position\": [1.5, 1.5], \"speed\": 14, "
                + "\"heading\": 90, \"fuel\": 500, \"cargo\": \"oil\", \"status\": \"normal\"" + extra + " }";
    }

    private boolean problem(String text) {
        return problems.stream().anyMatch(p -> p.contains(text));
    }

    @Test
    void theTasFileIsReadCompletely() {
        FleetFile data = reader.read(Path.of("data/fleet.json"), problems);

        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals("Strait of Hormuz Crisis", data.scenarioName());
        assertEquals(29, data.water().size());
        assertEquals(new GeoPoint(29.80, 48.60), data.water().get(0));
        assertEquals(10, data.ports().size());
        assertEquals(15, data.vessels().size());
        FleetFile.PortRecord kuwait = data.ports().get(0);
        assertEquals("KWT-1", kuwait.code());
        assertEquals("Kuwait City", kuwait.name());
        assertEquals(new GeoPoint(29.48, 48.34), kuwait.position());
        FleetFile.VesselRecord gharial = data.vessels().get(6);
        assertEquals("MV-7", gharial.code());
        assertEquals("Gharial", gharial.name());
        assertEquals(750.0, gharial.fuelT());
        assertEquals(14.0, gharial.speedKnots());
        assertEquals(270.0, gharial.heading());
        assertEquals("crude oil", gharial.cargoType());
        assertEquals(VesselStatus.IDLE, gharial.status());
        assertEquals(new GeoPoint(26.50, 53.50), gharial.position());
    }

    @Test
    void readingNeverChangesTheFile() throws IOException {
        byte[] before = Files.readAllBytes(Path.of("data/fleet.json"));

        reader.read(Path.of("data/fleet.json"), problems);

        assertArrayEquals(before, Files.readAllBytes(Path.of("data/fleet.json")));
    }

    @Test
    void aSmallValidFileHasNoProblems() throws IOException {
        FleetFile data = reader.read(file(fleet(PORT, vessel("MV-1", "Aurora", ""))), problems);

        assertTrue(problems.isEmpty(), problems.toString());
        assertNull(data.scenarioName());
        assertEquals(1, data.ports().size());
        assertEquals(1, data.vessels().size());
    }

    @Test
    void invalidJsonIsReportedWithItsLine() throws IOException {
        FleetFile data = reader.read(file("{\n  \"ports\": [\n    { \"id\": \"P-1\" \n  ]\n}"), problems);

        assertNull(data);
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).startsWith("The file is not valid JSON (line "), problems.get(0));
    }

    @Test
    void emptyMissingAndNonObjectFilesAreReported() throws IOException {
        assertNull(reader.read(file(""), problems));
        assertNull(reader.read(dir.resolve("does-not-exist.json"), problems));
        assertNull(reader.read(file("[1, 2, 3]"), problems));

        assertTrue(problem("is empty"), problems.toString());
        assertTrue(problem("cannot be read"), problems.toString());
        assertTrue(problem("must contain one JSON object"), problems.toString());
    }

    @Test
    void aFileInLngLatOrderIsRejectedInsteadOfSwapped() throws IOException {
        reader.read(file(fleet(PORT, "").replace("[lat, lng]", "[lng, lat]")), problems);

        assertTrue(problem("only [lat, lng] is supported"), problems.toString());
    }

    @Test
    void otherUnitsAreRejected() throws IOException {
        String json = fleet(PORT, "").replace("{ \"coordinateFormat\"",
                "{ \"units\": { \"speed\": \"km/h\", \"fuel\": \"litres\" }, \"coordinateFormat\"");

        reader.read(file(json), problems);

        assertTrue(problem("speed in km/h"), problems.toString());
        assertTrue(problem("fuel in litres"), problems.toString());
    }

    @Test
    void missingSectionsAreReported() throws IOException {
        reader.read(file("{ \"scenario\": { \"name\": \"Empty\" } }"), problems);

        assertTrue(problem("no navigableWater"), problems.toString());
        assertTrue(problem("no ports list"), problems.toString());
        assertTrue(problem("no fleet list"), problems.toString());
    }

    @Test
    void badWaterPointsAreReportedAndThePolygonIsNotUsed() throws IOException {
        String json = fleet(PORT, "").replace("[[0,0],[0,2]", "[[0,0],[0,\"2\"],[95,1]");

        FleetFile data = reader.read(file(json), problems);

        assertNull(data.water());
        assertTrue(problem("Navigable water point 2 must be [lat, lng]"), problems.toString());
        assertTrue(problem("Navigable water point 3: latitude 95 is outside -90 to 90"), problems.toString());
    }

    @Test
    void everyPortProblemIsReportedWithThePort() throws IOException {
        String ports = "{ \"name\": \"No Id\", \"position\": [1,1] }, "
                + "{ \"id\": \"P-2\", \"name\": \"" + "N".repeat(81) + "\", \"position\": [1,1] }, "
                + "{ \"id\": \"P-3\", \"name\": \"Three\", \"position\": [1,1,1] }, "
                + "{ \"id\": \"P-4\", \"name\": \"Four\", \"position\": [1, 200] }, "
                + PORT + ", " + PORT.replace("Port One", "Port Copy") + ", "
                + "{ \"id\": \"P-7\", \"name\": \"port one\", \"position\": [1,1] }, \"not an object\"";

        FleetFile data = reader.read(file(fleet(ports, "")), problems);

        assertTrue(problem("Port 1: id is missing"), problems.toString());
        assertTrue(problem("Port 2 (P-2): name can have at most 80 characters"), problems.toString());
        assertTrue(problem("Port 3 (P-3) position must be [lat, lng]"), problems.toString());
        assertTrue(problem("Port 4 (P-4) position: longitude 200 is outside -180 to 180"), problems.toString());
        assertTrue(problem("Port 6 (P-1): the ID P-1 appears more than once"), problems.toString());
        assertTrue(problem("Port 7 (P-7): the name port one appears more than once"), problems.toString());
        assertTrue(problem("Port 8: must be an object"), problems.toString());
        assertEquals(1, data.ports().size(), "only the clean port is kept");
    }

    @Test
    void everyVesselProblemIsReportedWithTheVessel() throws IOException {
        String vessels = vessel("MV-1", "One", "").replace("\"speed\": 14", "\"speed\": -1") + ", "
                + vessel("MV-2", "Two", "").replace("\"heading\": 90", "\"heading\": 361") + ", "
                + vessel("MV-3", "Three", "").replace("\"fuel\": 500", "\"fuel\": \"lots\"") + ", "
                + vessel("MV-4", "Four", "").replace("\"cargo\": \"oil\", ", "") + ", "
                + vessel("MV-5", "Five", "").replace("\"normal\"", "\"sinking\"") + ", "
                + vessel("MV-6", "Six", "") + ", " + vessel("MV-6", "Seven", "") + ", "
                + vessel("MV-" + "9".repeat(20), "Eight", "") + ", "
                + vessel("MV-9", "Nine", "").replace("\"position\": [1.5, 1.5]", "\"position\": \"here\"");

        FleetFile data = reader.read(file(fleet(PORT, vessels)), problems);

        assertTrue(problem("Vessel 1 (MV-1): speed must be from 0 to 999.99 but is -1"), problems.toString());
        assertTrue(problem("Vessel 2 (MV-2): heading must be from 0 to 360 but is 361"), problems.toString());
        assertTrue(problem("Vessel 3 (MV-3): fuel must be a number"), problems.toString());
        assertTrue(problem("Vessel 4 (MV-4): cargo is missing"), problems.toString());
        assertTrue(problem("Vessel 5 (MV-5): status \"sinking\" is not supported"), problems.toString());
        assertTrue(problem("Vessel 7 (MV-6): the ID MV-6 appears more than once"), problems.toString());
        assertTrue(problem("shipId can have at most 20 characters"), problems.toString());
        assertTrue(problem("Vessel 9 (MV-9) position must be [lat, lng]"), problems.toString());
        assertEquals(1, data.vessels().size(), "only the clean vessel is kept");
        assertEquals("MV-6", data.vessels().get(0).code());
    }

    @Test
    void aRetiredVesselAndExtraFieldsAreAccepted() throws IOException {
        String json = fleet(PORT, vessel("MV-1", "Old", ", \"destination\": \"P-1\", \"comment\": 5")
                .replace("\"normal\"", "\"Retired\""));

        FleetFile data = reader.read(file(json), problems);

        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(VesselStatus.RETIRED, data.vessels().get(0).status());
    }

    @Test
    void wrongTypesForTextFieldsAreReported() throws IOException {
        String json = fleet("{ \"id\": 7, \"name\": \"  \", \"position\": [1,1] }", "");

        reader.read(file(json), problems);

        assertTrue(problem("Port 1: id must be text"), problems.toString());
        assertTrue(problem("Port 1: name is empty"), problems.toString());
    }

    @Test
    void argumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> reader.read(null, problems));
        assertThrows(NullPointerException.class, () -> reader.read(Path.of("data/fleet.json"), null));
        assertNotNull(reader.read(Path.of("data/fleet.json"), problems));
    }
}
