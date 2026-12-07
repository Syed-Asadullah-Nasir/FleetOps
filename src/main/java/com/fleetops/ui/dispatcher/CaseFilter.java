package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.ui.map.MapFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Type filter and merged list of incidents and help requests (FR-49). */
public final class CaseFilter {

    private CaseFilter() {
    }

    /** One entry of the Type filter. */
    public record TypeChoice(String label, CaseRow.Kind kind, Enum<?> type) {

        public static final TypeChoice ALL = new TypeChoice("All", null, null);
        public static final TypeChoice ALL_INCIDENTS = new TypeChoice("All incidents", CaseRow.Kind.INCIDENT, null);
        public static final TypeChoice ALL_HELP_REQUESTS = new TypeChoice("All help requests", CaseRow.Kind.HELP_REQUEST, null);

        /** Tells whether a row matches. */
        public boolean matches(CaseRow row) {
            return (kind == null || row.kind() == kind) && (type == null || row.type() == type);
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** Lists the Type entries: all, all incidents, each incident type, all help requests, each kind of help. */
    public static List<TypeChoice> choices() {
        List<TypeChoice> list = new ArrayList<>();
        list.add(TypeChoice.ALL);
        list.add(TypeChoice.ALL_INCIDENTS);
        for (IncidentType type : IncidentType.values()) {
            list.add(new TypeChoice("  Incident: " + MapFormat.words(type), CaseRow.Kind.INCIDENT, type));
        }
        list.add(TypeChoice.ALL_HELP_REQUESTS);
        for (AssistanceType type : AssistanceType.values()) {
            list.add(new TypeChoice("  Help request: " + MapFormat.words(type), CaseRow.Kind.HELP_REQUEST, type));
        }
        return List.copyOf(list);
    }

    /** Merges incidents and help requests, filtered by type, newest first. */
    public static List<CaseRow> merge(List<Incident> incidents, List<AssistanceRequest> requests, TypeChoice type) {
        return Stream.concat(incidents.stream().map(CaseRow::of), requests.stream().map(CaseRow::of))
                .filter(type::matches)
                .sorted(Comparator.comparing(CaseRow::created, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(CaseRow::kind)
                        .thenComparing(CaseRow::id, Comparator.reverseOrder()))
                .toList();
    }
}
