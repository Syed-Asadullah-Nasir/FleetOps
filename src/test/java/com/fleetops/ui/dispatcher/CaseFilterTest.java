package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.CaseFixtures.DISPATCHER;
import static com.fleetops.ui.dispatcher.CaseFixtures.incident;
import static com.fleetops.ui.dispatcher.CaseFixtures.request;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one list of incidents and help requests and its Type filter (FR-49). */
@Tag("unit")
class CaseFilterTest {

    private final Vessel iris = DispatcherFixtures.vessel(9);
    private final Incident engine = incident(1, iris, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, 10);
    private final Incident sick = incident(2, iris, IncidentType.MEDICAL, IncidentSeverity.LOW, IncidentStatus.RESOLVED, 30);
    private final AssistanceRequest tow = request(1, iris, AssistanceType.TOWING, IncidentStatus.OPEN, 20);
    private final AssistanceRequest fuel = request(2, iris, AssistanceType.FUEL_SUPPLY, IncidentStatus.IN_PROGRESS, 40);

    private List<String> labels(CaseFilter.TypeChoice choice) {
        return CaseFilter.merge(List.of(engine, sick), List.of(tow, fuel), choice).stream().map(CaseRow::label).toList();
    }

    @Test
    void incidentsAndHelpRequestsAreMergedNewestFirst() {
        assertEquals(List.of("Help request #2", "Incident #2", "Help request #1", "Incident #1"), labels(CaseFilter.TypeChoice.ALL));
    }

    @Test
    void theTypeFilterKeepsOneKindOrOneType() {
        assertEquals(List.of("Incident #2", "Incident #1"), labels(CaseFilter.TypeChoice.ALL_INCIDENTS));
        assertEquals(List.of("Help request #2", "Help request #1"), labels(CaseFilter.TypeChoice.ALL_HELP_REQUESTS));
        CaseFilter.TypeChoice towing = CaseFilter.choices().stream()
                .filter(c -> c.type() == AssistanceType.TOWING).findFirst().orElseThrow();
        assertEquals(List.of("Help request #1"), labels(towing));
        CaseFilter.TypeChoice medical = CaseFilter.choices().stream()
                .filter(c -> c.type() == IncidentType.MEDICAL).findFirst().orElseThrow();
        assertEquals(List.of("Incident #2"), labels(medical), "an incident type does not match the medical kind of help");
    }

    @Test
    void theChoicesListEveryIncidentTypeAndEveryKindOfHelp() {
        List<CaseFilter.TypeChoice> choices = CaseFilter.choices();
        assertEquals(3 + IncidentType.values().length + AssistanceType.values().length, choices.size());
        assertEquals("All", choices.get(0).toString());
        assertEquals("  Incident: Collision risk", choices.stream()
                .filter(c -> c.type() == IncidentType.COLLISION_RISK).findFirst().orElseThrow().label());
    }

    @Test
    void aRowKeepsWhatTheDetailViewShows() {
        tow.setAssignedTo(DISPATCHER);
        tow.setIncident(engine);
        CaseRow row = CaseRow.of(tow);

        assertEquals(CaseRow.Kind.HELP_REQUEST, row.kind());
        assertNull(row.severity(), "help requests have no severity");
        assertEquals(DISPATCHER, row.assignee());
        assertEquals(1, row.linkedIncident());
        assertTrue(row.waiting(), "an open help request is highlighted (FR-82)");
        assertFalse(CaseRow.of(fuel).waiting(), "an answered request is not");
        assertFalse(CaseRow.of(engine).waiting(), "incidents are not");
        assertTrue(CaseRow.of(sick).resolved());
        assertTrue(row.sameRecord(CaseRow.of(tow)));
        assertFalse(row.sameRecord(CaseRow.of(engine)), "incident #1 and help request #1 are different records");
    }
}
