# FleetOps Architecture

## Layers
```
ui  ->  service  ->  repository  ->  domain
          |              |
      strategy        (Hibernate / JDBC / MySQL)
      observer
```
Each layer depends only on the layer below. `security` and `exception` are shared helpers. `observer` carries events from services to the UI.

## Diagrams
Pictures of the version 2 diagrams (2026-12-08), exported from `docs/diagrams/*.drawio`. Export them again after changing a diagram.

![Package diagram](diagrams/png/package.png)

- [Package diagram](diagrams/png/package.png)
- [Use case diagram](diagrams/png/use-case.png)
- [ERD](diagrams/png/erd.png)
- Class diagram:
  - [Page 1: the Phase 1 classes, updated (blue: relationships added since Phase 1)](diagrams/png/class-1-phase1-classes.png)
  - [Page 2: root, frame, common and admin UI](diagrams/png/class-2-root-frame-common-admin-ui.png)
  - [Page 3: Dispatcher UI](diagrams/png/class-3-dispatcher-ui.png)
  - [Page 4: Operator UI](diagrams/png/class-4-operator-ui.png)
  - [Page 5: map UI](diagrams/png/class-5-map-ui.png)
  - [Page 6: services and strategies](diagrams/png/class-6-services-strategies.png)
  - [Page 7: domain, repositories, observer, security and exceptions](diagrams/png/class-7-domain-repository-observer-security-exception.png)

## Packages (from the package diagram)
| Package | Contents |
|---|---|
| `com.fleetops.ui.frame` | StartupWindow, FirstAdministratorDialog, LoginFrame, MainFrame |
| `com.fleetops.ui.admin` | AdminPanel |
| `com.fleetops.ui.dispatcher` | DispatcherDashboard, VoyagePlannerPanel, NoRoutePanel, AlertPanel, IncidentsTab, ChatPanel |
| `com.fleetops.ui.operator` | OperatorConsole (two pages), ProgressPanel, IncidentForm, AssistanceForm, MyReportsPanel, OperatorChatPanel |
| `com.fleetops.ui.map` | LiveMapPanel (Java2D, pan/zoom, click to pick a point) |
| `com.fleetops.ui.common` | Background (SwingWorker helper), EventReload, ErrorDialogs, UiKit, Theme |
| `com.fleetops.service.auth` | AuthService, UserService |
| `com.fleetops.service.fleet` | VesselService, PortService, RestrictedAreaService, ImportService, FleetFileReader, PolygonValidator, PositionCheck, MapService |
| `com.fleetops.service.voyage` | VoyageService, RoutingService, FuelService, ConflictDetectionService, SimulationService, DiversionAdvisor |
| `com.fleetops.service.sync` | ChangePoller, ChangeDetector (other programs' changes on the same database, row 20a) |
| `com.fleetops.service.alert` | AlertService, IncidentService, ChatService |
| `com.fleetops.service.admin` | ReportService, SettingsService, AuditService |
| `com.fleetops.strategy.route` | RouteStrategy, VisibilityGraphRouteStrategy, ExitRouteStrategy, RouteResult, RouteGraphBuilder, RouteGraph |
| `com.fleetops.strategy.fuel` | FuelStrategy, DistanceBasedFuelStrategy, SpeedAdjustedFuelStrategy |
| `com.fleetops.observer` | FleetEventListener, FleetEventPublisher, FleetEvent, FleetEventType |
| `com.fleetops.security` | PasswordHasher, AccessControl |
| `com.fleetops.exception` | FleetOpsException, NoRouteAvailableException, ValidationException, AuthenticationException, AccessDeniedException, ConcurrentUpdateException, ConfirmationRequiredException, VesselsInsideAreaException, OverlappingZoneException, PortInUseException |
| `com.fleetops.repository` | Repository<T, ID>, the entity repository interfaces, UnitOfWork, ChangeStampRepository |
| `com.fleetops.repository.hibernate` | HibernateRepository<T, ID>, HibernateUtil, HibernateUnitOfWork, Hibernate*Repository |
| `com.fleetops.repository.jdbc` | DatabaseManager, JdbcUnitOfWork, JdbcReportRepository, JdbcSettingsRepository, JdbcAuditLogRepository, JdbcChangeStampRepository |
| `com.fleetops.domain.model` | Entities and value classes (User, Vessel, Port, GeoPoint, Voyage, Waypoint, VoyageEvent, RestrictedArea, NavigableArea, Alert, Incident, AssistanceRequest, ChatMessage, SystemSetting, AlertRule, Report, SettingsSnapshot, AuditLog) |
| `com.fleetops.domain.enums` | Role, VesselStatus, VoyageStatus, RouteStatus, AlertType, AlertStatus, AlertSeverity, IncidentStatus, IncidentSeverity, IncidentType, AssistanceType, VoyageEventType, RiskLevel, AuditEntityType |

Main class: `com.fleetops.Main` (shows `StartupWindow`, builds `AppContext`, asks for the first Administrator on an empty database, then opens LoginFrame).
Allowed external dependencies: `javax.swing`, `org.hibernate`, `jakarta.persistence` (mapping annotations on the domain entities), `java.sql`, `org.locationtech.jts`, `java.io`, `com.fasterxml.jackson` (Jackson: the fleet JSON file in the import, and the bundled map labels file read by `ui.map.MapLabels`).
The layer rules are checked on the imports by `LayeringTest`.

## Patterns
- **Strategy**: `RouteStrategy` (visibility graph, exit route) and `FuelStrategy` (distance-based, speed-adjusted). `RoutingService` and `FuelService` receive the strategy through the constructor.
- **Observer**: services publish `FleetEvent`s through `FleetEventPublisher`, after their transaction has committed. `VoyageService` and `ConflictDetectionService` listen to re-check voyages and raise or clear alerts; on the UI side `LiveMapPanel`, `ChatPanel` and `EventReload` (used by the alert, incident, voyage and operator panels) implement `FleetEventListener`. Listeners update Swing only through `SwingUtilities.invokeLater`. `ChangePoller` publishes other programs' changes as external events.
- **Repository/DAO**: services use repository interfaces only. Hibernate implements entity repositories; JDBC implements report, settings, audit-log and change-stamp storage.
- **Unit of Work**: `UnitOfWork.inTransaction(...)` (Hibernate and JDBC implementations) runs a multi-table change in one transaction with rollback on error (NFR-07); `afterCommit` actions publish events only after the commit.

## Data access
- Hibernate session handling in `HibernateUtil`; transactions opened by the service method through `UnitOfWork`, never by the UI.
- `DatabaseManager` hands out JDBC connections from the MySQL data source, one per operation or one per transaction. Try-with-resources, `PreparedStatement` only (NFR-12), explicit commit/rollback.
- `version` columns give optimistic locking on users, vessels, voyages, alerts, incidents, assistance requests, restricted areas and the navigable area; a conflict is a `ConcurrentUpdateException` (FR-83).
- Reports and settings snapshots are serialized to `LONGBLOB` and can be exported to a file.

## Routing design (the hard part)
1. `RouteGraphBuilder` builds a graph from vertices of the navigable-water polygon (concave vertices matter), the start, the end and the vertices of active restricted areas (slightly buffered).
2. An edge exists if the segment lies inside navigable water and does not cross an active restricted area (JTS `Geometry.covers` / `intersects`).
3. Dijkstra or A* finds the shortest path; distance in nautical miles via haversine.
4. No path -> `NoRouteAvailableException` -> UI shows "No route available" with Hold / Divert / Override.
5. `ExitRouteStrategy`: for a vessel already inside a zone, route to the nearest point outside every active zone, then continue normally (FR-68).
6. The TA polygon has a self-crossing near Hormuz and a degenerate spike at (22.0, 60.0): the import refuses the original file (FR-13) and the adjusted copy `data/fleet_adjusted.json` is imported. See `docs/DATA_NOTES.md`.

## Concurrency
- Swing EDT for UI only. `SwingWorker` (through `Background`) for long operations. The simulated clock and the reminder heartbeat run on their own scheduled executors (one beat per second, one transaction per vessel); the change poller reads the database once a second on a daemon thread. Nothing touches Swing from these threads.
- Two dispatchers editing the same entity: second save fails with `ConcurrentUpdateException` and the UI offers reload (FR-83).

## Testing layout
`src/test/java/com/fleetops/...` mirrors main. Pure logic (routing, fuel, conflicts, alerts, simulation, password hashing) is tested with plain JUnit. Services are tested with Mockito fakes for repositories. Repository tests may use H2 in MySQL mode. JaCoCo report via `mvn verify`.
