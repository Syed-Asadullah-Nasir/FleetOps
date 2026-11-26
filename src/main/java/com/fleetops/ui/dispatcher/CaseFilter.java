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

/**
 * The "Type" filter of the Incidents tab and the merge of incidents and help requests into one list, newest
 * first (FR-49). Status, severity and vessel are filtered by {@code IncidentService}; the type here. Pure (no
 * Swing), unit-tested.
 */
public final class CaseFilter {

    private CaseFilter() {
    }

    /**
     * One entry of the Type filter.
     *
     * @param label the text shown
     * @param kind only this kind, or {@code null} for both
     * @param type only this incident type or kind of help, or {@code null} for every type of the kind
     */
    public record TypeChoice(String label, CaseRow.Kind kind, Enum<?> type) {

        /** Everything. */
        public static final TypeChoice ALL = new TypeChoice("All", null, null);
        /** Every incident. */
        public static final TypeChoice ALL_INCIDENTS = new TypeChoice("All incidents", CaseRow.Kind.INCIDENT, null);
        /** Every help request; the entry the FR-82 notice opens. */
        public static final TypeChoice ALL_HELP_REQUESTS = new TypeChoice("All help requests", CaseRow.Kind.HELP_REQUEST, null);

        /**
         * Tells whether a row matches.
         *
         * @param row the row
         * @return {@code true} if it has the kind and type of this entry
         */
        public boolean matches(CaseRow row) {
            return (kind == null || row.kind() == kind) && (type == null || row.type() == type);
        }

        /**
         * Returns the label, as shown in the combo box.
         *
         * @return the label, as shown in the combo box
         */
        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * Lists the Type entries: all, all incidents, each incident type, all help requests, each kind of help.
     *
     * @return the entries in that order
     */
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

    /**
     * Merges incidents and help requests into one list, keeps the rows of the chosen type and sorts them
     * newest first.
     *
     * @param incidents the incidents from the service
     * @param requests the help requests from the service
     * @param type the Type entry
     * @return the rows
     */
    public static List<CaseRow> merge(List<Incident> incidents, List<AssistanceRequest> requests, TypeChoice type) {
        return Stream.concat(incidents.stream().map(CaseRow::of), requests.stream().map(CaseRow::of))
                .filter(type::matches)
                .sorted(Comparator.comparing(CaseRow::created, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(CaseRow::kind)
                        .thenComparing(CaseRow::id, Comparator.reverseOrder()))
                .toList();
    }
}
