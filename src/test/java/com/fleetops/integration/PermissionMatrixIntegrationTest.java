package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * NFR-11: role permissions are enforced in the service layer, not only by hiding buttons. Every public service
 * method that is limited to some roles is called, on the real application and database ({@link FleetWorld}), by
 * every role that must not use it. Each call must be refused with {@link AccessDeniedException} and must leave
 * the database exactly as it was (row counts and versions of every table). Nobody logged in gets an
 * {@link AuthenticationException} for every method that needs a login.
 *
 * <p>The table is written by hand from the SRS roles (FR-02 to FR-89) and checked against the code; a method
 * missing here is a gap in this test, so new service methods must be added.
 */
@Tag("integration")
class PermissionMatrixIntegrationTest {

    /** A service call with the roles that may make it. */
    private record Call(String name, Set<Role> allowed, Action action) {
    }

    /** A call that may throw anything. */
    @FunctionalInterface
    private interface Action {
        void run(AppContext window) throws Exception;
    }

    private static final Path EXPORT = Path.of("target", "nfr11-must-not-exist.bin");

    private FleetWorld world;
    private final Map<Role, AppContext> windows = new LinkedHashMap<>();
    private int vesselId;
    private int otherVesselId;
    private int portId;
    private int voyageId;
    private int alertId;
    private int incidentId;
    private int requestId;
    private int areaId;
    private int userId;
    private int snapshotId;
    private RestrictedArea area;

    @BeforeEach
    void setUp() throws Exception {
        world = FleetWorld.create();
        windows.put(Role.ADMINISTRATOR, world.open("ada"));
        windows.put(Role.DISPATCHER, world.open("dina"));
        windows.put(Role.VESSEL_OPERATOR, world.open("olga"));
        AppContext admin = windows.get(Role.ADMINISTRATOR);
        AppContext dispatcher = windows.get(Role.DISPATCHER);
        AppContext operator = windows.get(Role.VESSEL_OPERATOR);

        vesselId = world.vessel("MV-3").getVesselId();
        otherVesselId = world.vessel("MV-5").getVesselId();
        portId = world.port("DOH-1").getPortId();
        area = world.createHormuzZone();
        areaId = area.getAreaId();
        voyageId = dispatcher.voyages().planVoyage(vesselId, 0, world.port("MCT-1").getPortId(), FleetWorld.START)
                .getVoyageId();
        alertId = dispatcher.alerts().listAlerts(AlertType.NO_ROUTE, null, vesselId, null).get(0).getAlertId();
        Incident incident = new Incident();
        incident.setIncidentType(IncidentType.MECHANICAL);
        incident.setSeverity(IncidentSeverity.LOW);
        incident.setDescription("Pump noise");
        incidentId = operator.incidents().reportIncident(incident).getIncidentId();
        AssistanceRequest request = new AssistanceRequest();
        request.setAssistanceType(AssistanceType.FUEL_SUPPLY);
        requestId = operator.incidents().requestAssistance(request).getRequestId();
        userId = world.user("omar").getUserId();
        snapshotId = admin.settings().saveSnapshot("Before the matrix").getSnapshotId();
        Files.deleteIfExists(EXPORT);
    }

    @AfterEach
    void tearDown() {
        world.close();
    }

    private static Set<Role> only(Role... roles) {
        return roles.length == 0 ? EnumSet.noneOf(Role.class) : EnumSet.of(roles[0], roles);
    }

    private static final Set<Role> ADMIN = EnumSet.of(Role.ADMINISTRATOR);
    private static final Set<Role> DISPATCHER = EnumSet.of(Role.DISPATCHER);
    private static final Set<Role> OPERATOR = EnumSet.of(Role.VESSEL_OPERATOR);
    private static final Set<Role> ADMIN_DISPATCHER = EnumSet.of(Role.ADMINISTRATOR, Role.DISPATCHER);

    private static List<GeoPoint> square() {
        return List.of(new GeoPoint(25.0, 53.0), new GeoPoint(25.0, 53.2), new GeoPoint(25.2, 53.2),
                new GeoPoint(25.2, 53.0));
    }

    /** Every role-limited public service method, with the roles that may call it. */
    private List<Call> calls() {
        List<Call> c = new ArrayList<>();
        // Accounts (FR-03, FR-04, FR-84)
        c.add(new Call("UserService.createUser", ADMIN,
                w -> w.users().createUser(new User("newbie", null, "New Body", Role.DISPATCHER), "secret-1")));
        c.add(new Call("UserService.updateUser", ADMIN, w -> w.users().updateUser(userId, "omar2", "Omar Two")));
        c.add(new Call("UserService.changeRole", ADMIN, w -> w.users().changeRole(userId, Role.DISPATCHER)));
        c.add(new Call("UserService.deactivate", ADMIN, w -> w.users().deactivate(userId)));
        c.add(new Call("UserService.activate", ADMIN, w -> w.users().activate(userId)));
        c.add(new Call("UserService.setPassword", ADMIN, w -> w.users().setPassword(userId, "new-pass-1", "new-pass-1")));
        c.add(new Call("UserService.listUsers", ADMIN, w -> w.users().listUsers()));
        c.add(new Call("AuditService.history", ADMIN, w -> w.audit().history(AuditEntityType.USER, userId)));
        // Fleet, ports, water, import (FR-05, FR-07 to FR-16)
        c.add(new Call("VesselService.addVessel", ADMIN, w -> w.vessels().addVessel(new Vessel("MV-99", "Test", "oil",
                1000, 500, 0.5, 12, new GeoPoint(25.7, 53.1)))));
        c.add(new Call("VesselService.updateVessel", ADMIN, w -> w.vessels().updateVessel(vesselId, world.vessel("MV-3"))));
        c.add(new Call("VesselService.assignOperator", ADMIN, w -> w.vessels().assignOperator(otherVesselId, userId)));
        c.add(new Call("VesselService.retire", ADMIN, w -> w.vessels().retire(otherVesselId)));
        c.add(new Call("VesselService.updatePosition", only(Role.ADMINISTRATOR, Role.VESSEL_OPERATOR),
                w -> w.vessels().updatePosition(vesselId, new GeoPoint(25.71, 53.01))));
        c.add(new Call("VesselService.searchVessels", ADMIN_DISPATCHER, w -> w.vessels().searchVessels(null, null, null)));
        c.add(new Call("PortService.addPort", ADMIN, w -> w.ports().addPort(new Port("XX-1", "Nowhere", null,
                new GeoPoint(25.7, 53.1)))));
        c.add(new Call("PortService.updatePort", ADMIN, w -> w.ports().updatePort(portId, "Doha Two", null,
                world.port("DOH-1").getLocation(), true)));
        c.add(new Call("PortService.listPorts", ADMIN_DISPATCHER, w -> w.ports().listPorts()));
        c.add(new Call("PortService.updateNavigableArea", ADMIN,
                w -> w.ports().updateNavigableArea(new NavigableArea("Pond", square()))));
        c.add(new Call("ImportService.importFleet", ADMIN,
                w -> w.imports().importFleet(new java.io.File("data/fleet_adjusted.json"), "update")));
        c.add(new Call("ImportService.validatePolygon", ADMIN,
                w -> w.imports().validatePolygon(new NavigableArea("Pond", square()))));
        c.add(new Call("ImportService.checkPositions", ADMIN, w -> w.imports().checkPositions()));
        // Restricted areas (FR-17 to FR-21, FR-66, FR-72)
        c.add(new Call("RestrictedAreaService.createArea", ADMIN,
                w -> w.areas().createArea("Square", "test", RiskLevel.LOW, square(), true)));
        c.add(new Call("RestrictedAreaService.update", ADMIN, w -> w.areas().update(area, true)));
        c.add(new Call("RestrictedAreaService.setActive", ADMIN, w -> w.areas().setActive(areaId, false, true)));
        c.add(new Call("RestrictedAreaService.delete", ADMIN, w -> w.areas().delete(areaId)));
        c.add(new Call("RestrictedAreaService.listAreas", ADMIN, w -> w.areas().listAreas()));
        c.add(new Call("RestrictedAreaService.getArea", ADMIN, w -> w.areas().getArea(areaId)));
        c.add(new Call("RestrictedAreaService.proposeMerge", ADMIN,
                w -> w.areas().proposeMerge(areaId, "Merged", "test", RiskLevel.HIGH, FleetWorld.hormuz())));
        c.add(new Call("RestrictedAreaService.mergeArea", ADMIN, w -> w.areas().mergeArea(areaId, area.getVersion(),
                "Merged", "test", RiskLevel.HIGH, FleetWorld.hormuz(), "Merged", true)));
        c.add(new Call("RestrictedAreaService.overlapsBetweenActiveAreas", ADMIN,
                w -> w.areas().overlapsBetweenActiveAreas()));
        // Settings, fuel, alert rules, snapshots (FR-33, FR-40, FR-63, FR-64)
        c.add(new Call("SettingsService.setPositionToleranceNm", ADMIN, w -> w.settings().setPositionToleranceNm(1.0)));
        c.add(new Call("SettingsService.saveSnapshot", ADMIN, w -> w.settings().saveSnapshot("Another")));
        c.add(new Call("SettingsService.listSnapshots", ADMIN, w -> w.settings().listSnapshots()));
        c.add(new Call("SettingsService.exportSnapshot", ADMIN, w -> w.settings().exportSnapshot(snapshotId, EXPORT)));
        c.add(new Call("SettingsService.restoreSnapshot", ADMIN, w -> w.settings().restoreSnapshot(snapshotId, true)));
        c.add(new Call("SettingsService.restoreFromFile", ADMIN, w -> w.settings().restoreFromFile(EXPORT, true)));
        c.add(new Call("FuelService.setDefaultBurnPerNm", ADMIN, w -> w.fuel().setDefaultBurnPerNm(0.4)));
        c.add(new Call("FuelService.setMinimumReserveT", ADMIN, w -> w.fuel().setMinimumReserveT(40)));
        c.add(new Call("AlertService.listRules", ADMIN, w -> w.alerts().listRules()));
        c.add(new Call("AlertService.updateRule", ADMIN,
                w -> w.alerts().updateRule(AlertType.LOW_FUEL, false, AlertSeverity.INFORMATION, null)));
        // Reports (FR-61, FR-62)
        c.add(new Call("ReportService.generate", ADMIN_DISPATCHER,
                w -> w.reports().generate("VOYAGE", Map.of("voyageId", String.valueOf(voyageId)))));
        c.add(new Call("ReportService.saveReport", ADMIN_DISPATCHER, w -> w.reports().saveReport(new Report())));
        c.add(new Call("ReportService.loadReport", ADMIN_DISPATCHER, w -> w.reports().loadReport(1)));
        c.add(new Call("ReportService.listReports", ADMIN_DISPATCHER, w -> w.reports().listReports()));
        c.add(new Call("ReportService.open", ADMIN_DISPATCHER, w -> w.reports().open(new Report())));
        c.add(new Call("ReportService.exportReport", ADMIN_DISPATCHER, w -> w.reports().exportReport(new Report(), EXPORT)));
        c.add(new Call("ReportService.importReport", ADMIN_DISPATCHER, w -> w.reports().importReport(EXPORT)));
        // Voyages (FR-23 to FR-32, FR-68, FR-73, FR-90)
        c.add(new Call("VoyageService.listVoyages", ADMIN_DISPATCHER, w -> w.voyages().listVoyages()));
        c.add(new Call("VoyageService.voyagesToRecheck", DISPATCHER, w -> w.voyages().voyagesToRecheck()));
        c.add(new Call("VoyageService.planVoyage", DISPATCHER,
                w -> w.voyages().planVoyage(otherVesselId, 0, portId, FleetWorld.START)));
        c.add(new Call("VoyageService.editVoyage", DISPATCHER, w -> w.voyages().editVoyage(voyageId, 0, portId,
                FleetWorld.START)));
        c.add(new Call("VoyageService.start", DISPATCHER, w -> w.voyages().start(voyageId)));
        c.add(new Call("VoyageService.cancel", DISPATCHER, w -> w.voyages().cancel(voyageId)));
        c.add(new Call("VoyageService.hold", DISPATCHER, w -> w.voyages().hold(voyageId)));
        // The clock's methods: only the Dispatcher's clock calls them (NFR-11, finding 2 of row 21).
        c.add(new Call("VoyageService.completeArrival", DISPATCHER, w -> w.voyages().completeArrival(voyageId)));
        c.add(new Call("VoyageService.arriveIfAtDestination", DISPATCHER,
                w -> w.voyages().arriveIfAtDestination(voyageId)));
        c.add(new Call("VoyageService.holdOutOfFuel", DISPATCHER, w -> w.voyages().holdOutOfFuel(voyageId)));
        c.add(new Call("VoyageService.holdAtSafePoint", DISPATCHER, w -> w.voyages().holdAtSafePoint(voyageId)));
        c.add(new Call("VoyageService.overrideRoute", DISPATCHER, w -> w.voyages().overrideRoute(voyageId, "Escorted")));
        c.add(new Call("VoyageService.divertOptions", DISPATCHER, w -> w.voyages().divertOptions(voyageId)));
        c.add(new Call("VoyageService.recommendDiversion", DISPATCHER, w -> w.voyages().recommendDiversion(voyageId)));
        c.add(new Call("VoyageService.divert", DISPATCHER, w -> w.voyages().divert(voyageId, portId, null)));
        c.add(new Call("VoyageService.recalculateUnfinished", DISPATCHER,
                w -> w.voyages().recalculateUnfinished((done, total) -> { })));
        c.add(new Call("VoyageService.recalculate", DISPATCHER, w -> w.voyages().recalculate(voyageId)));
        c.add(new Call("VoyageService.requestExitRoute", DISPATCHER, w -> w.voyages().requestExitRoute(voyageId)));
        c.add(new Call("VoyageService.exitAndHold", DISPATCHER, w -> w.voyages().exitAndHold(voyageId, "test")));
        c.add(new Call("VoyageService.originPortOf", DISPATCHER, w -> w.voyages().originPortOf(vesselId)));
        c.add(new Call("VoyageService.updateProgress", OPERATOR,
                w -> w.voyages().updateProgress(new GeoPoint(25.71, 53.01), 10, 100, VoyageStatus.IN_TRANSIT, true)));
        c.add(new Call("VoyageService.myActiveVoyage", OPERATOR, w -> w.voyages().myActiveVoyage()));
        // Clock (FR-57)
        c.add(new Call("SimulationService.start", DISPATCHER, w -> w.simulation().start()));
        c.add(new Call("SimulationService.resume", DISPATCHER, w -> w.simulation().resume()));
        c.add(new Call("SimulationService.stop", DISPATCHER, w -> w.simulation().stop()));
        c.add(new Call("SimulationService.setSpeed", DISPATCHER, w -> w.simulation().setSpeed(60)));
        // Alerts (FR-41, FR-42)
        c.add(new Call("AlertService.acknowledge", DISPATCHER, w -> w.alerts().acknowledge(alertId, 0, "seen")));
        c.add(new Call("AlertService.resolve", DISPATCHER, w -> w.alerts().resolve(alertId, 0, "done")));
        c.add(new Call("AlertService.listAlerts", DISPATCHER, w -> w.alerts().listAlerts(null, null, null, null)));
        // Incidents, help requests, chat (FR-45 to FR-52, FR-82)
        c.add(new Call("IncidentService.reportIncident", OPERATOR, w -> {
            Incident draft = new Incident();
            draft.setIncidentType(IncidentType.OTHER);
            draft.setSeverity(IncidentSeverity.LOW);
            draft.setDescription("x");
            w.incidents().reportIncident(draft);
        }));
        c.add(new Call("IncidentService.requestAssistance", OPERATOR, w -> {
            AssistanceRequest draft = new AssistanceRequest();
            draft.setAssistanceType(AssistanceType.OTHER);
            w.incidents().requestAssistance(draft);
        }));
        c.add(new Call("IncidentService.myIncidents", OPERATOR, w -> w.incidents().myIncidents()));
        c.add(new Call("IncidentService.myRequests", OPERATOR, w -> w.incidents().myRequests()));
        c.add(new Call("IncidentService.assign", DISPATCHER,
                w -> w.incidents().assign(requestId, 0, world.user("dina").getUserId())));
        c.add(new Call("IncidentService.assignToMe", DISPATCHER, w -> w.incidents().assignToMe(requestId, 0)));
        c.add(new Call("IncidentService.countWaitingHelpRequests", DISPATCHER, w -> w.incidents().countWaitingHelpRequests()));
        c.add(new Call("IncidentService.respondToIncident", DISPATCHER,
                w -> w.incidents().respondToIncident(incidentId, 0, "ok")));
        c.add(new Call("IncidentService.respondToRequest", DISPATCHER,
                w -> w.incidents().respondToRequest(requestId, 0, "ok")));
        c.add(new Call("IncidentService.updateIncidentStatus", DISPATCHER,
                w -> w.incidents().updateIncidentStatus(incidentId, 0, IncidentStatus.RESOLVED)));
        c.add(new Call("IncidentService.updateRequestStatus", DISPATCHER,
                w -> w.incidents().updateRequestStatus(requestId, 0, IncidentStatus.RESOLVED)));
        c.add(new Call("IncidentService.listIncidents", DISPATCHER, w -> w.incidents().listIncidents(null, null, null)));
        c.add(new Call("IncidentService.listRequests", DISPATCHER, w -> w.incidents().listRequests(null, null)));
        c.add(new Call("ChatService.send", only(Role.DISPATCHER, Role.VESSEL_OPERATOR),
                w -> w.chat().send(vesselId, "hello", null, null)));
        c.add(new Call("ChatService.history", only(Role.DISPATCHER, Role.VESSEL_OPERATOR), w -> w.chat().history(vesselId)));
        c.add(new Call("ChatService.messagesAfter", only(Role.DISPATCHER, Role.VESSEL_OPERATOR),
                w -> w.chat().messagesAfter(0)));
        return c;
    }

    /** Methods every logged-in role may call (the map and the checks behind it), but nobody logged out. */
    private List<Call> loginOnlyCalls() {
        Set<Role> all = EnumSet.allOf(Role.class);
        List<Call> c = new ArrayList<>();
        c.add(new Call("MapService.snapshot", all, w -> w.map().snapshot()));
        c.add(new Call("PortService.getNavigableArea", all, w -> w.ports().getNavigableArea()));
        c.add(new Call("RestrictedAreaService.getActiveAreas", all, w -> w.areas().getActiveAreas()));
        c.add(new Call("SettingsService.getSetting", all, w -> w.settings().getSetting("fuel.reserve.t")));
        c.add(new Call("VesselService.vesselOfOperator", all, w -> w.vessels().vesselOfOperator(userId)));
        c.add(new Call("FuelService.defaultBurnPerNm", all, w -> w.fuel().defaultBurnPerNm()));
        c.add(new Call("FuelService.minimumReserveT", all, w -> w.fuel().minimumReserveT()));
        c.add(new Call("AlertService.approachDistanceNm", all, w -> w.alerts().approachDistanceNm()));
        c.add(new Call("AlertService.reminderMinutes", all, w -> w.alerts().reminderMinutes()));
        return c;
    }

    /** Row counts of every table and the sum of the versions of the versioned ones. */
    private Map<String, Long> fingerprint() throws SQLException {
        Map<String, Long> marks = new LinkedHashMap<>();
        List<String> tables = List.of("users", "vessels", "ports", "navigable_area", "restricted_areas",
                "restricted_area_points", "voyages", "route_waypoints", "voyage_events", "alerts", "alert_rules",
                "incidents", "assistance_requests", "chat_messages", "system_settings", "audit_log", "reports",
                "settings_snapshots");
        try (Connection connection = world.db().databaseManager().getConnection();
                Statement statement = connection.createStatement()) {
            for (String table : tables) {
                marks.put(table + " rows", single(statement, "SELECT COUNT(*) FROM " + table));
            }
            List<String> versioned = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery("SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.COLUMNS "
                    + "WHERE COLUMN_NAME = 'VERSION' AND TABLE_SCHEMA = SCHEMA() ORDER BY 1")) {
                while (rows.next()) {
                    versioned.add(rows.getString(1));
                }
            }
            assertFalse(versioned.isEmpty(), "the schema has versioned tables (FR-83)");
            for (String table : versioned) {
                marks.put(table + " versions", single(statement, "SELECT COALESCE(SUM(version), 0) FROM " + table));
            }
        }
        return marks;
    }

    private static long single(Statement statement, String sql) throws SQLException {
        try (ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    @TestFactory
    List<DynamicTest> everyRoleThatMayNotCallAMethodIsRefusedAndNothingChanges() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Call call : calls()) {
            for (Role role : Role.values()) {
                if (call.allowed().contains(role)) {
                    continue;
                }
                tests.add(dynamicTest(call.name() + " refused for " + role, () -> {
                    Map<String, Long> before = fingerprint();
                    assertThrows(AccessDeniedException.class, () -> call.action().run(windows.get(role)),
                            call.name() + " must be refused for " + role);
                    assertEquals(before, fingerprint(), "a refused call changes nothing");
                    assertFalse(Files.exists(EXPORT), "a refused call writes no file");
                }));
            }
        }
        return tests;
    }

    @TestFactory
    List<DynamicTest> nobodyLoggedInIsAskedToLogInForEveryMethodThatNeedsALogin() {
        List<DynamicTest> tests = new ArrayList<>();
        List<Call> all = new ArrayList<>(calls());
        all.addAll(loginOnlyCalls());
        for (Call call : all) {
            tests.add(dynamicTest(call.name() + " needs a login", () -> {
                AppContext loggedOut = world.open("dina");
                loggedOut.auth().logout();
                Map<String, Long> before = fingerprint();
                assertThrows(AuthenticationException.class, () -> call.action().run(loggedOut));
                assertEquals(before, fingerprint());
            }));
        }
        return tests;
    }

    @Test
    void theMatrixNamesEveryRoleLimitedMethodOnce() {
        List<String> names = calls().stream().map(Call::name).toList();
        assertEquals(names.size(), names.stream().distinct().count(), "no method is listed twice");
        assertEquals(92, names.size(), "update this count when a role-limited service method is added");
    }

    @Test
    void aClockBeatAskedForByNobodyDoesNothing() throws Exception {
        AppContext loggedOut = world.open("dina");
        loggedOut.auth().logout();
        Map<String, Long> before = fingerprint();

        loggedOut.simulation().tick();
        loggedOut.simulation().checkReminders();

        assertEquals(before, fingerprint());
    }

    @Test
    void aClockBeatInAnAdministratorOrOperatorWindowDoesNothing() throws Exception {
        Map<String, Long> before = fingerprint();

        windows.get(Role.ADMINISTRATOR).simulation().tick();
        windows.get(Role.VESSEL_OPERATOR).simulation().tick();

        assertEquals(before, fingerprint());
    }
}
