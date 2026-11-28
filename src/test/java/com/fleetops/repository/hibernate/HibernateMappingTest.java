package com.fleetops.repository.hibernate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.domain.model.Waypoint;
import jakarta.persistence.OptimisticLockException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import org.h2.jdbcx.JdbcDataSource;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.StaleStateException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Loads the real schema.sql into an in-memory H2 database (MySQL mode) and checks that every
 * entity mapping matches it: save, reload, optimistic locking and the ON DELETE rules.
 */
@Tag("integration")
class HibernateMappingTest {

    private static final List<String> TABLES = List.of("users", "vessels", "ports", "navigable_area",
            "restricted_areas", "restricted_area_points", "voyages", "route_waypoints", "voyage_events", "alerts",
            "alert_rules", "incidents", "assistance_requests", "chat_messages", "system_settings", "audit_log",
            "reports", "settings_snapshots");

    private static Connection keepAlive;
    private static SessionFactory sessionFactory;

    @BeforeAll
    static void createDatabase() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:mapping" + System.nanoTime() + ";MODE=MySQL");
        keepAlive = dataSource.getConnection();
        runSchemaScript(keepAlive);
        sessionFactory = HibernateUtil.build(dataSource);
    }

    @AfterAll
    static void dropDatabase() throws SQLException {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
        keepAlive.close();
    }

    @BeforeEach
    void emptyAllTables() throws SQLException {
        try (Statement st = keepAlive.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            for (String table : TABLES) {
                st.execute("TRUNCATE TABLE " + table + " RESTART IDENTITY");
            }
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }

    static void runSchemaScript(Connection connection) throws IOException, SQLException {
        String script;
        try (InputStream in = HibernateMappingTest.class.getClassLoader().getResourceAsStream("db/schema.sql")) {
            assertNotNull(in, "db/schema.sql must be on the classpath");
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        StringBuilder withoutComments = new StringBuilder();
        for (String line : script.split("\n")) {
            if (!line.trim().startsWith("--")) {
                withoutComments.append(line).append('\n');
            }
        }
        try (Statement st = connection.createStatement()) {
            for (String sql : withoutComments.toString().split(";")) {
                if (!sql.isBlank()) {
                    st.execute(sql);
                }
            }
        }
    }

    private static void inTransaction(Consumer<Session> work) {
        sessionFactory.inTransaction(work);
    }

    private static <T> T read(Function<Session, T> work) {
        return sessionFactory.fromSession(work);
    }

    private static int count(String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = keepAlive.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void assertCloseInTime(LocalDateTime expected, LocalDateTime actual) {
        // DATETIME keeps whole seconds, so the stored time can differ by up to one second.
        assertTrue(Duration.between(expected, actual).abs().compareTo(Duration.ofSeconds(1)) <= 0,
                expected + " vs " + actual);
    }

    private static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    private static List<GeoPoint> square(double lat, double lng) {
        return List.of(p(lat, lng), p(lat, lng + 1), p(lat + 1, lng + 1), p(lat + 1, lng));
    }

    /** A small saved world that most tests build on. */
    private final class World {
        User admin = new User("admin", "salt:hash", "Ada Admin", Role.ADMINISTRATOR);
        User operator = new User("op1", "salt:hash2", "Omar Operator", Role.VESSEL_OPERATOR);
        Port dubai = new Port("P-Dubai", "Dubai", "UAE", p(25.270000, 55.300000));
        Port muscat = new Port("P-Muscat", "Muscat", "Oman", p(23.610000, 58.590000));
        Vessel vessel = new Vessel("V-Aurora", "Aurora", "Container", 500.25, 300.5, 0.1234, 14.5, p(25.123456, 55.654321));
        RestrictedArea zone;
        Voyage voyage;

        World save() {
            vessel.setOperator(operator);
            vessel.setHeading(87.25);
            zone = new RestrictedArea("Zone A", "Military exercise", RiskLevel.HIGH, admin, square(26, 56));
            voyage = new Voyage(vessel, dubai, muscat, admin, LocalDateTime.of(2026, 11, 20, 8, 0));
            voyage.setOriginPoint(dubai.getLocation());
            voyage.getRoute().add(new Waypoint(1, p(25.0, 56.0), false));
            voyage.getRoute().add(new Waypoint(2, p(24.5, 57.0), true));
            voyage.getRoute().add(new Waypoint(3, p(23.7, 58.5), false));
            voyage.getHistory().add(new VoyageEvent(voyage, admin, VoyageEventType.CREATED, "planned"));
            inTransaction(s -> {
                s.persist(admin);
                s.persist(operator);
                s.persist(dubai);
                s.persist(muscat);
                s.persist(vessel);
                s.persist(zone);
                s.persist(voyage);
            });
            return this;
        }
    }

    @Test
    void userPortVesselRoundTrip() {
        World w = new World().save();

        Vessel v = read(s -> s.get(Vessel.class, w.vessel.getVesselId()));

        assertEquals("Aurora", v.getName());
        assertEquals(500.25, v.getFuelCapacityT());
        assertEquals(300.5, v.getFuelCurrentT());
        assertEquals(0.1234, v.getFuelBurnPerNm());
        assertEquals(14.5, v.getSpeedKnots());
        assertEquals(87.25, v.getHeading());
        assertEquals(p(25.123456, 55.654321), v.getPosition());
        assertEquals(VesselStatus.IDLE, v.getStatus());
        assertEquals("op1", v.getOperator().getUsername());
        assertEquals(Role.VESSEL_OPERATOR, v.getOperator().getRole());
        assertEquals("salt:hash2", v.getOperator().getPasswordHash());
        assertTrue(v.getOperator().isActive());
        assertNull(v.getOperator().getLockedUntil());
        assertCloseInTime(w.operator.getCreatedAt(), v.getOperator().getCreatedAt());

        Port port = read(s -> s.get(Port.class, w.dubai.getPortId()));
        assertEquals("UAE", port.getCountry());
        assertEquals(p(25.27, 55.30), port.getLocation());
        assertTrue(port.isActive());
    }

    @Test
    void voyageWithRouteHistoryAndNullableFieldsRoundTrip() {
        World w = new World().save();

        Voyage v = read(s -> {
            Voyage loaded = s.get(Voyage.class, w.voyage.getVoyageId());
            loaded.getHistory().size(); // the history is lazy; load it inside the session
            return loaded;
        });

        assertEquals(VoyageStatus.PLANNED, v.getStatus());
        assertEquals(RouteStatus.NO_ROUTE, v.getRouteStatus());
        assertEquals(LocalDateTime.of(2026, 11, 20, 8, 0), v.getDepartureTime());
        assertEquals("Dubai", v.getOrigin().getName());
        assertEquals("Muscat", v.getDestination().getName());
        assertEquals("admin", v.getPlannedBy().getUsername());
        assertEquals(p(25.27, 55.30), v.getOriginPoint());
        assertNull(v.getEta());
        assertNull(v.getDistanceNm());
        assertNull(v.getEstFuelT());
        assertNull(v.getFuelSufficient());
        assertNull(v.getFuelShortfallT());
        assertEquals(3, v.getRoute().size());
        assertEquals(List.of(1, 2, 3), v.getRoute().stream().map(Waypoint::getSeq).toList());
        assertEquals(p(24.5, 57.0), v.getRoute().get(1).getPoint());
        assertTrue(v.getRoute().get(1).isExitLeg());
        assertEquals(1, v.getHistory().size());
        assertEquals(VoyageEventType.CREATED, v.getHistory().get(0).getEventType());
        assertEquals("planned", v.getHistory().get(0).getNote());
    }

    @Test
    void voyageWithoutOriginPortAndWithFuelCheckRoundTrip() {
        World w = new World().save();
        Voyage atSea = new Voyage(w.vessel, null, w.muscat, w.admin, LocalDateTime.of(2026, 12, 1, 6, 30));
        atSea.setOriginPoint(p(25.5, 56.5));
        atSea.setDistanceNm(212.75);
        atSea.setEstFuelT(26.25);
        atSea.setFuelSufficient(Boolean.FALSE);
        atSea.setFuelShortfallT(3.5);
        atSea.setEta(LocalDateTime.of(2026, 12, 2, 1, 0));
        atSea.getRoute().add(new Waypoint(1, p(25.5, 56.5), false));
        inTransaction(s -> s.persist(atSea));

        Voyage v = read(s -> s.get(Voyage.class, atSea.getVoyageId()));

        assertNull(v.getOrigin());
        assertEquals(p(25.5, 56.5), v.getOriginPoint());
        assertEquals(212.75, v.getDistanceNm());
        assertEquals(26.25, v.getEstFuelT());
        assertEquals(Boolean.FALSE, v.getFuelSufficient());
        assertEquals(3.5, v.getFuelShortfallT());
        assertEquals(LocalDateTime.of(2026, 12, 2, 1, 0), v.getEta());
    }

    @Test
    void divertReplacesTheStoredWaypoints() throws SQLException {
        World w = new World().save();

        inTransaction(s -> {
            Voyage v = s.get(Voyage.class, w.voyage.getVoyageId());
            v.divert(List.of(new Waypoint(1, p(25.0, 56.0), false), new Waypoint(2, p(24.0, 57.0), false)));
        });

        assertEquals(2, count("SELECT COUNT(*) FROM route_waypoints WHERE voyage_id = ?", w.voyage.getVoyageId()));
        Voyage v = read(s -> s.get(Voyage.class, w.voyage.getVoyageId()));
        assertEquals(VoyageStatus.DIVERTED, v.getStatus());
        assertEquals(RouteStatus.ROUTED, v.getRouteStatus());
    }

    @Test
    void restrictedAreaCornersAreStoredInOrderAndCanBeReplaced() throws SQLException {
        World w = new World().save();
        RestrictedArea loaded = read(s -> s.get(RestrictedArea.class, w.zone.getAreaId()));
        assertEquals(square(26, 56), loaded.getVertices());
        assertEquals(RiskLevel.HIGH, loaded.getRiskLevel());
        assertEquals("admin", loaded.getCreatedBy().getUsername());
        assertTrue(loaded.contains(p(26.5, 56.5)));

        inTransaction(s -> s.get(RestrictedArea.class, w.zone.getAreaId())
                .setVertices(List.of(p(10, 50), p(10, 51), p(11, 51))));

        assertEquals(3, count("SELECT COUNT(*) FROM restricted_area_points WHERE restricted_area_id = ?",
                w.zone.getAreaId()));
        assertEquals(List.of(p(10, 50), p(10, 51), p(11, 51)),
                read(s -> s.get(RestrictedArea.class, w.zone.getAreaId())).getVertices());
    }

    @Test
    void navigableAreaIsStoredAsWkt() throws SQLException {
        NavigableArea water = new NavigableArea("Gulf", List.of(p(24, 51), p(24, 57), p(27, 57), p(27, 51)));
        inTransaction(s -> s.persist(water));

        try (Statement st = keepAlive.createStatement();
             ResultSet rs = st.executeQuery("SELECT polygon_wkt FROM navigable_area")) {
            rs.next();
            assertEquals("POLYGON ((51 24, 57 24, 57 27, 51 27, 51 24))", rs.getString(1));
        }
        NavigableArea loaded = read(s -> s.get(NavigableArea.class, water.getAreaId()));
        assertEquals(water.getVertices(), loaded.getVertices());
        assertTrue(loaded.contains(p(25, 54)));
        assertEquals(0, loaded.getVersion());
    }

    @Test
    void alertsRulesIncidentsRequestsAndChatRoundTrip() {
        World w = new World().save();
        Alert alert = new Alert(AlertType.VESSEL_IN_RESTRICTED_AREA, AlertSeverity.CRITICAL, "Inside Zone A", w.vessel);
        alert.setVoyage(w.voyage);
        alert.setRestrictedArea(w.zone);
        alert.acknowledge(w.admin);
        AlertRule withThreshold = new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 5.5, true,
                AlertSeverity.WARNING, w.admin);
        AlertRule withoutThreshold = new AlertRule(AlertType.NO_ROUTE, null, false, AlertSeverity.CRITICAL, w.admin);
        Incident incident = new Incident(w.vessel, w.voyage, w.operator, IncidentType.MECHANICAL,
                "Engine failure", p(25.1, 56.1), IncidentSeverity.HIGH);
        AssistanceRequest request = new AssistanceRequest(w.vessel, incident, w.operator, AssistanceType.TOWING);
        request.setAssignedTo(w.admin);
        ChatMessage message = new ChatMessage(w.vessel, w.operator, "Need a tow");
        message.setIncident(incident);
        message.setAssistanceRequest(request);
        inTransaction(s -> {
            s.persist(alert);
            s.persist(withThreshold);
            s.persist(withoutThreshold);
            s.persist(incident);
            s.persist(request);
            s.persist(message);
        });

        Alert a = read(s -> s.get(Alert.class, alert.getAlertId()));
        assertEquals(AlertType.VESSEL_IN_RESTRICTED_AREA, a.getType());
        assertEquals(AlertSeverity.CRITICAL, a.getSeverity());
        assertEquals(AlertStatus.ACKNOWLEDGED, a.getStatus());
        assertEquals("admin", a.getHandledBy().getUsername());
        assertNotNull(a.getHandledAt());
        assertEquals("Zone A", a.getRestrictedArea().getName());
        assertEquals(w.voyage.getVoyageId(), a.getVoyage().getVoyageId());

        assertEquals(5.5, read(s -> s.get(AlertRule.class, withThreshold.getRuleId())).getThreshold());
        AlertRule rule = read(s -> s.get(AlertRule.class, withoutThreshold.getRuleId()));
        assertNull(rule.getThreshold());
        assertTrue(!rule.isEnabled());

        Incident i = read(s -> s.get(Incident.class, incident.getIncidentId()));
        assertEquals(IncidentStatus.OPEN, i.getStatus());
        assertEquals("Engine failure", i.getDescription());
        assertEquals(p(25.1, 56.1), i.getLocation());
        assertEquals(IncidentSeverity.HIGH, i.getSeverity());

        AssistanceRequest r = read(s -> s.get(AssistanceRequest.class, request.getRequestId()));
        assertEquals(AssistanceType.TOWING, r.getAssistanceType());
        assertEquals(incident.getIncidentId(), r.getIncident().getIncidentId());
        assertEquals("admin", r.getAssignedTo().getUsername());

        ChatMessage m = read(s -> s.get(ChatMessage.class, message.getMessageId()));
        assertEquals("Need a tow", m.getBody());
        assertEquals("op1", m.getSender().getUsername());
        assertEquals(request.getRequestId(), m.getAssistanceRequest().getRequestId());
        assertEquals(incident.getIncidentId(), m.getIncident().getIncidentId());
    }

    @Test
    void settingsAuditReportsAndSnapshotsRoundTrip() {
        World w = new World().save();
        SystemSetting setting = new SystemSetting("fuel.reserve.t", "20", w.admin);
        AuditLog log = new AuditLog(w.admin, AuditEntityType.VOYAGE, w.voyage.getVoyageId(), "OVERRIDE", "NO_ROUTE",
                "OVERRIDDEN");
        Report report = new Report("FLEET_STATUS", w.admin, "from=2026-11-01", new byte[] {1, 2, 3, 4});
        SettingsSnapshot snapshot = new SettingsSnapshot("before-change", w.admin, new byte[] {9, 8});
        inTransaction(s -> {
            s.persist(setting);
            s.persist(log);
            s.persist(report);
            s.persist(snapshot);
        });

        SystemSetting st = read(s -> s.get(SystemSetting.class, setting.getSettingId()));
        assertEquals("fuel.reserve.t", st.getKey());
        assertEquals("20", st.getValue());
        AuditLog l = read(s -> s.get(AuditLog.class, log.getAuditId()));
        assertEquals(AuditEntityType.VOYAGE, l.getEntityType());
        assertEquals("NO_ROUTE", l.getOldValue());
        assertEquals("OVERRIDDEN", l.getNewValue());
        Report r = read(s -> s.get(Report.class, report.getReportId()));
        assertArrayEquals(new byte[] {1, 2, 3, 4}, r.getPayload());
        assertEquals("from=2026-11-01", r.getParameters());
        SettingsSnapshot sn = read(s -> s.get(SettingsSnapshot.class, snapshot.getSnapshotId()));
        assertArrayEquals(new byte[] {9, 8}, sn.getPayload());
        assertEquals("before-change", sn.getName());
    }

    @Test
    void versionGoesUpOnEveryUpdate() {
        World w = new World().save();
        assertEquals(0, w.vessel.getVersion());

        inTransaction(s -> s.get(Vessel.class, w.vessel.getVesselId()).consumeFuel(10));

        assertEquals(1, read(s -> s.get(Vessel.class, w.vessel.getVesselId())).getVersion());
    }

    @Test
    void theSecondOfTwoConcurrentSavesIsRejected() {
        World w = new World().save();
        Voyage first = read(s -> s.get(Voyage.class, w.voyage.getVoyageId()));
        Voyage second = read(s -> s.get(Voyage.class, w.voyage.getVoyageId()));

        first.hold();
        inTransaction(s -> s.merge(first));
        second.override("Urgent cargo");

        RuntimeException e = assertThrows(RuntimeException.class, () -> inTransaction(s -> s.merge(second)));
        assertTrue(e instanceof OptimisticLockException || e instanceof StaleStateException
                || e.getCause() instanceof StaleStateException, e.toString());
        Voyage stored = read(s -> s.get(Voyage.class, w.voyage.getVoyageId()));
        assertEquals(VoyageStatus.HELD, stored.getStatus());
        assertNull(stored.getOverrideReason());
    }

    @Test
    void deletingARestrictedAreaKeepsItsAlertsWithoutTheLink() throws SQLException {
        World w = new World().save();
        Alert alert = new Alert(AlertType.RESTRICTED_AREA_CONFLICT, AlertSeverity.WARNING, "Route crosses Zone A",
                w.vessel);
        alert.setRestrictedArea(w.zone);
        inTransaction(s -> s.persist(alert));

        inTransaction(s -> s.remove(s.get(RestrictedArea.class, w.zone.getAreaId())));

        assertEquals(0, count("SELECT COUNT(*) FROM restricted_areas"));
        assertEquals(0, count("SELECT COUNT(*) FROM restricted_area_points"));
        Alert kept = read(s -> s.get(Alert.class, alert.getAlertId()));
        assertNotNull(kept, "the alert stays in the history (FR-20)");
        assertNull(kept.getRestrictedArea());
        assertEquals("Route crosses Zone A", kept.getMessage());
    }

    @Test
    void deletingAVoyageRowCascadesToWaypointsAndEvents() throws SQLException {
        World w = new World().save();
        int id = w.voyage.getVoyageId();

        try (PreparedStatement ps = keepAlive.prepareStatement("DELETE FROM voyages WHERE voyage_id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }

        assertEquals(0, count("SELECT COUNT(*) FROM route_waypoints WHERE voyage_id = ?", id));
        assertEquals(0, count("SELECT COUNT(*) FROM voyage_events WHERE voyage_id = ?", id));
    }

    @Test
    void aUserWithHistoryCannotBeDeleted() {
        World w = new World().save();

        assertThrows(SQLException.class, () -> {
            try (PreparedStatement ps = keepAlive.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
                ps.setInt(1, w.operator.getUserId());
                ps.executeUpdate();
            }
        });
    }

    @Test
    void usernamesAreUnique() {
        inTransaction(s -> s.persist(new User("same", "h", "First", Role.DISPATCHER)));

        assertThrows(ConstraintViolationException.class,
                () -> inTransaction(s -> s.persist(new User("same", "h", "Second", Role.DISPATCHER))));
    }

    @Test
    void savedEntitiesGetIdsAndCompareByThem() {
        World w = new World().save();

        User reloaded = read(s -> s.get(User.class, w.admin.getUserId()));

        assertNotEquals(0, w.admin.getUserId());
        assertEquals(w.admin, reloaded);
        assertNotEquals(w.operator, reloaded);
    }

    @Test
    void codesAreStoredAndUnknownCapacityBurnRateAndCountryStayNull() throws SQLException {
        Vessel vessel = new Vessel();
        vessel.setCode("MV-1");
        vessel.setName("Aurora");
        vessel.setCargoType("crude oil");
        vessel.setFuelCurrentT(6800);
        vessel.setSpeedKnots(14);
        vessel.setHeading(105);
        vessel.setPosition(p(26.55, 56.20));
        Port port = new Port("KWT-1", "Kuwait City", null, p(29.48, 48.34));
        inTransaction(s -> {
            s.persist(vessel);
            s.persist(port);
        });

        Vessel v = read(s -> s.get(Vessel.class, vessel.getVesselId()));
        Port loaded = read(s -> s.get(Port.class, port.getPortId()));

        assertEquals("MV-1", v.getCode());
        assertNull(v.getFuelCapacityT(), "capacity is unknown");
        assertNull(v.getFuelBurnPerNm(), "no own burn rate: the system default applies");
        assertEquals("KWT-1", loaded.getCode());
        assertNull(loaded.getCountry());
        assertEquals(1, count("SELECT COUNT(*) FROM vessels WHERE fuel_burn_t_per_nm IS NULL"));
    }

    @Test
    void vesselAndPortCodesAreUnique() {
        new World().save();

        assertThrows(ConstraintViolationException.class, () -> inTransaction(s -> s.persist(
                new Vessel("V-Aurora", "Other name", "Oil", 100, 50, 0.1, 10, p(25, 55)))));
        assertThrows(ConstraintViolationException.class, () -> inTransaction(s -> s.persist(
                new Port("P-Dubai", "Other port", null, p(25, 55)))));
    }

    @Test
    void buildNeedsADataSource() {
        assertThrows(NullPointerException.class, () -> HibernateUtil.build(null));
    }
}
