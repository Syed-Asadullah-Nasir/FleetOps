package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.SettingsData;
import com.fleetops.exception.FleetOpsException;
import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests of {@link SerialCodec}: round trip and the rejection of bad data (FR-65, NFR-24, NFR-28). */
@Tag("unit")
class SerialCodecTest {

    private static final LocalDateTime TIME = LocalDateTime.of(2026, 11, 16, 9, 30);

    static ReportData sampleReport() {
        ReportData.VoyageSection section = new ReportData.VoyageSection(7, "MV-1 Aurora", "Kuwait", "Dubai",
                "IN_TRANSIT", TIME, TIME.plusHours(30), 412.5, 206.25, true,
                List.of(new double[] {29.3, 48.1}, new double[] {25.2, 55.3}),
                List.of("WARNING LOW_FUEL OPEN"), List.of("MECHANICAL LOW OPEN"));
        return new ReportData("VOYAGE", "voyageId=7", "Voyage report 7", TIME, "Dina Dispatcher", "ok", List.of(section));
    }

    /** Changes the serialVersionUID of the outer class in a stream from 1 to 2, like an older or newer file. */
    static byte[] withOtherVersionId(byte[] stream, Class<?> type) {
        byte[] copy = stream.clone();
        byte[] name = type.getName().getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i + name.length + 8 <= copy.length; i++) {
            boolean match = true;
            for (int j = 0; j < name.length && match; j++) {
                match = copy[i + j] == name[j];
            }
            if (match && copy[i + name.length + 7] == 1) {
                copy[i + name.length + 7] = 2;
                return copy;
            }
        }
        throw new AssertionError("class descriptor not found");
    }

    @Test
    void roundTripKeepsEverything() {
        ReportData read = SerialCodec.fromBytes(SerialCodec.toBytes(sampleReport()), ReportData.class, "report");
        assertEquals("Voyage report 7", read.getTitle());
        assertEquals("Dina Dispatcher", read.getGeneratedBy());
        assertEquals(TIME, read.getGeneratedAt());
        assertFalse(read.isNoData());
        ReportData.VoyageSection section = read.getVoyages().get(0);
        assertEquals(412.5, section.getDistanceNm());
        assertArrayEquals(new double[] {25.2, 55.3}, section.getRoute().get(1));
        assertEquals(List.of("WARNING LOW_FUEL OPEN"), section.getAlerts());
    }

    @Test
    void settingsRoundTrip() {
        SettingsData data = new SettingsData("before", TIME, Map.of("position.tolerance.nm", "1"),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", true, "WARNING", null)));
        SettingsData read = SerialCodec.fromBytes(SerialCodec.toBytes(data), SettingsData.class, "settings snapshot");
        assertEquals("1", read.getSettings().get("position.tolerance.nm"));
        assertEquals("LOW_FUEL", read.getRules().get(0).getAlertType());
    }

    @Test
    void differentVersionIdIsReportedAsIncompatible() {
        byte[] other = withOtherVersionId(SerialCodec.toBytes(sampleReport()), ReportData.class);
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> SerialCodec.fromBytes(other, ReportData.class, "report"));
        assertEquals("This report was made by an incompatible version of FleetOps and cannot be opened. "
                + "Nothing was changed.", e.getMessage());
    }

    @Test
    void differentVersionIdOfNestedClassIsAlsoIncompatible() {
        byte[] other = withOtherVersionId(SerialCodec.toBytes(sampleReport()), ReportData.VoyageSection.class);
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> SerialCodec.fromBytes(other, ReportData.class, "report"));
        assertTrue(e.getMessage().contains("incompatible version"));
    }

    @Test
    void garbageTruncatedAndEmptyDataAreReportedAsDamaged() {
        byte[] good = SerialCodec.toBytes(sampleReport());
        byte[] truncated = java.util.Arrays.copyOf(good, good.length / 2);
        byte[] flipped = good.clone();
        flipped[0] = 0;
        for (byte[] bad : new byte[][] {"not a java object".getBytes(StandardCharsets.UTF_8), truncated, flipped,
                new byte[0], null}) {
            FleetOpsException e = assertThrows(FleetOpsException.class,
                    () -> SerialCodec.fromBytes(bad, ReportData.class, "report"));
            assertEquals("This report cannot be opened because it is damaged or is not a FleetOps report file. "
                    + "Nothing was changed.", e.getMessage());
        }
    }

    @Test
    void anotherKindOfFleetOpsFileIsRejected() {
        byte[] snapshot = SerialCodec.toBytes(new SettingsData("s", TIME, Map.of(), List.of()));
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> SerialCodec.fromBytes(snapshot, ReportData.class, "report"));
        assertTrue(e.getMessage().contains("not a FleetOps report file"));
    }

    @Test
    void unexpectedClassesAreNotLoaded() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new java.io.File("somewhere"));
        }
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> SerialCodec.fromBytes(bytes.toByteArray(), ReportData.class, "report"));
        assertTrue(e.getMessage().contains("damaged or is not a FleetOps report file"));
    }

    @Test
    void fileRoundTripAndMissingFile(@TempDir Path folder) {
        Path file = folder.resolve("report.fleetops");
        byte[] bytes = SerialCodec.toBytes(sampleReport());
        SerialCodec.writeFile(file, bytes, "report");
        assertArrayEquals(bytes, SerialCodec.readFile(file, "report"));

        FleetOpsException missing = assertThrows(FleetOpsException.class,
                () -> SerialCodec.readFile(folder.resolve("nothing.fleetops"), "report"));
        assertTrue(missing.getMessage().startsWith("The report file could not be read."));
        assertFalse(Files.exists(folder.resolve("nothing.fleetops")));
    }

    @Test
    void unwritableTargetGivesClearMessage(@TempDir Path folder) {
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> SerialCodec.writeFile(folder.resolve("no-such-folder").resolve("r.fleetops"), new byte[1], "report"));
        assertTrue(e.getMessage().startsWith("The report could not be saved to the file r.fleetops."));
    }
}
