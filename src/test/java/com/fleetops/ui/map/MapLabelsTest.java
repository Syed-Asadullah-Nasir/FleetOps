package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.ui.map.MapLabel.Kind;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The place names shipped with FleetOps (NFR-26). */
@Tag("unit")
class MapLabelsTest {

    @Test
    void bundledFileHasTheCountriesSeasAndStrait() {
        List<MapLabel> labels = MapLabels.bundled();
        List<String> texts = labels.stream().map(MapLabel::text).toList();
        assertTrue(texts.containsAll(List.of("IRAN", "SAUDI ARABIA", "KUWAIT", "QATAR", "U.A.E.", "OMAN", "BAHRAIN",
                "Persian Gulf", "Gulf of Oman", "Strait of Hormuz")), texts.toString());
        assertTrue(labels.stream().anyMatch(l -> l.kind() == Kind.STRAIT));
        MapLabel iran = labels.stream().filter(l -> l.text().equals("IRAN")).findFirst().orElseThrow();
        assertTrue(iran.position().lat() > 27 && iran.position().lng() > 50, "[lat, lng] order");
    }

    @Test
    void invalidEntriesAreSkipped() {
        String json = """
                {"labels": [
                  {"text": "OK", "type": "SEA", "position": [25, 55]},
                  {"text": "", "type": "SEA", "position": [25, 55]},
                  {"text": "Bad type", "type": "LAKE", "position": [25, 55]},
                  {"text": "Vessel", "type": "VESSEL", "position": [25, 55]},
                  {"text": "Bad position", "type": "SEA", "position": [95, 55]},
                  {"text": "Short", "type": "SEA", "position": [25]}
                ]}""";
        List<MapLabel> labels = MapLabels.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        assertEquals(List.of(new MapLabel("OK", Kind.SEA, new GeoPoint(25, 55))), labels);
    }

    @Test
    void missingOrBrokenFileGivesNoLabels() {
        assertTrue(MapLabels.read(null).isEmpty());
        assertTrue(MapLabels.read(new ByteArrayInputStream("{ not json".getBytes(StandardCharsets.UTF_8))).isEmpty());
        assertTrue(MapLabels.read(new ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8))).isEmpty());
    }
}
