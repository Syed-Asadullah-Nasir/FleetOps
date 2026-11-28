package com.fleetops.domain.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The enum constants must have the same names as the ENUM values in docs/DATABASE_SCHEMA.md. They
 * follow the order of docs/CLASS_CATALOG.md; for alert_type the schema lists the same names in a
 * different order, which does not matter because enums are stored by name.
 */
@Tag("unit")
class EnumValuesTest {

    private static <E extends Enum<E>> List<String> names(E[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    @Test
    void userAndAreaEnums() {
        assertEquals(List.of("ADMINISTRATOR", "DISPATCHER", "VESSEL_OPERATOR"), names(Role.values()));
        assertEquals(List.of("LOW", "MEDIUM", "HIGH"), names(RiskLevel.values()));
        assertEquals(List.of("USER", "ALERT", "INCIDENT", "ASSISTANCE_REQUEST", "VOYAGE", "RESTRICTED_AREA",
                "SETTINGS_SNAPSHOT", "PORT"),
                names(AuditEntityType.values()));
    }

    @Test
    void vesselAndVoyageEnums() {
        assertEquals(List.of("IDLE", "ON_VOYAGE", "HELD", "UNDER_ASSISTANCE", "RETIRED", "POSITION_INVALID"),
                names(VesselStatus.values()));
        assertEquals(List.of("PLANNED", "IN_TRANSIT", "HELD", "DIVERTED", "COMPLETED", "CANCELLED"),
                names(VoyageStatus.values()));
        assertEquals(List.of("ROUTED", "NO_ROUTE", "OVERRIDDEN"), names(RouteStatus.values()));
        assertEquals(List.of("CREATED", "STARTED", "HELD", "DIVERTED", "OVERRIDDEN", "RECALCULATED", "EXIT_ROUTE",
                "COMPLETED", "CANCELLED"), names(VoyageEventType.values()));
    }

    @Test
    void alertEnums() {
        assertEquals(List.of("RESTRICTED_AREA_CONFLICT", "LOW_FUEL", "VESSEL_IN_RESTRICTED_AREA", "NO_ROUTE",
                "INCIDENT", "HELP_REQUEST", "APPROACHING_RESTRICTED_AREA", "HELP_REQUEST_REMINDER"),
                names(AlertType.values()));
        assertEquals(List.of("INFORMATION", "WARNING", "CRITICAL"), names(AlertSeverity.values()));
        assertEquals(List.of("OPEN", "ACKNOWLEDGED", "RESOLVED"), names(AlertStatus.values()));
    }

    @Test
    void incidentAndAssistanceEnums() {
        assertEquals(List.of("MECHANICAL", "MEDICAL", "COLLISION_RISK", "SECURITY", "OTHER"),
                names(IncidentType.values()));
        assertEquals(List.of("LOW", "MEDIUM", "HIGH", "CRITICAL"), names(IncidentSeverity.values()));
        assertEquals(List.of("OPEN", "ACKNOWLEDGED", "IN_PROGRESS", "RESOLVED"), names(IncidentStatus.values()));
        assertEquals(List.of("TOWING", "MEDICAL", "FUEL_SUPPLY", "ESCORT", "OTHER"), names(AssistanceType.values()));
    }
}
