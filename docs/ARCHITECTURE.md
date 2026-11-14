# FleetOps Architecture

## Layers
```
ui  ->  service  ->  repository  ->  domain
          |              |
      strategy        (Hibernate / JDBC / MySQL)
      observer
```
Each layer depends only on the layer below. `security` and `exception` are shared helpers. `observer` carries events from services to the UI.

## Packages (from the package diagram)
| Package | Contents |
|---|---|
| `com.fleetops.ui.frame` | LoginFrame, MainFrame |
| `com.fleetops.ui.admin` | AdminPanel |
| `com.fleetops.ui.dispatcher` | DispatcherDashboard, VoyagePlannerPanel, AlertPanel |
| `com.fleetops.ui.operator` | OperatorConsole |
| `com.fleetops.ui.map` | LiveMapPanel (Java2D, pan/zoom, click to pick a point) |
| `com.fleetops.ui.common` | ChatPanel |
| `com.fleetops.service.auth` | AuthService, UserService |
| `com.fleetops.service.fleet` | VesselService, PortService, RestrictedAreaService, ImportService |
| `com.fleetops.service.voyage` | VoyageService, RoutingService, FuelService, ConflictDetectionService, SimulationService |
| `com.fleetops.service.alert` | AlertService, IncidentService, ChatService |
| `com.fleetops.service.admin` | ReportService, SettingsService, AuditService |
| `com.fleetops.strategy.route` | RouteStrategy, VisibilityGraphRouteStrategy, ExitRouteStrategy, RouteResult, RouteGraphBuilder, RouteGraph |
| `com.fleetops.strategy.fuel` | FuelStrategy, DistanceBasedFuelStrategy, SpeedAdjustedFuelStrategy |
| `com.fleetops.observer` | FleetEventListener, FleetEventPublisher, FleetEvent, FleetEventType |
| `com.fleetops.security` | PasswordHasher |
| `com.fleetops.exception` | FleetOpsException, NoRouteAvailableException, ValidationException, AuthenticationException, ConcurrentUpdateException |
| `com.fleetops.repository` | Repository<T, ID> and the entity repository interfaces |
| `com.fleetops.repository.hibernate` | HibernateRepository<T, ID>, HibernateUtil, Hibernate*Repository |
| `com.fleetops.repository.jdbc` | DatabaseManager, JdbcReportRepository, JdbcSettingsRepository |
| `com.fleetops.domain.model` | Entities and value classes (User, Vessel, Port, GeoPoint, Voyage, Waypoint, VoyageEvent, RestrictedArea, NavigableArea, Alert, Incident, AssistanceRequest, ChatMessage, SystemSetting, AlertRule, Report, SettingsSnapshot, AuditLog) |
| `com.fleetops.domain.enums` | Role, VesselStatus, VoyageStatus, RouteStatus, AlertType, AlertStatus, AlertSeverity, IncidentStatus, IncidentSeverity, IncidentType, AssistanceType, VoyageEventType, RiskLevel, AuditEntityType |

Main class: `com.fleetops.Main` (opens LoginFrame).
Allowed external dependencies: `javax.swing`, `org.hibernate`, `java.sql`, `org.locationtech.jts`, `java.io`, `com.fasterxml.jackson` (Jackson, only for reading the fleet JSON file in the import).

## Patterns
- **Strategy**: `RouteStrategy` (visibility graph, exit route) and `FuelStrategy` (distance-based, speed-adjusted). `RoutingService` and `FuelService` receive the strategy through the constructor.
- **Observer**: services publish `FleetEvent`s through `FleetEventPublisher`; `AlertPanel`, `LiveMapPanel`, `ChatPanel` implement `FleetEventListener`. Listeners update Swing only through `SwingUtilities.invokeLater`.
- **Repository/DAO**: services use repository interfaces only. Hibernate implements entity repositories; JDBC implements report and settings storage and any bulk or reporting queries.

## Data access
- Hibernate session handling in `HibernateUtil`; transactions opened by the service method that needs them (or a small helper), never by the UI.
- `DatabaseManager` hands out JDBC connections (simple pool or one per operation). Use try-with-resources, `PreparedStatement`, explicit commit/rollback.
- `version` columns give optimistic locking on voyage, alert, incident, assistance request, restricted area and navigable area.
- Reports and settings snapshots are serialized to `LONGBLOB` and can be exported to a file.

## Routing design (the hard part)
1. `RouteGraphBuilder` builds a graph from vertices of the navigable-water polygon (concave vertices matter), the start, the end and the vertices of active restricted areas (slightly buffered).
2. An edge exists if the segment lies inside navigable water and does not cross an active restricted area (JTS `Geometry.covers` / `intersects`).
3. Dijkstra or A* finds the shortest path; distance in nautical miles via haversine.
4. No path -> `NoRouteAvailableException` -> UI shows "No route available" with Hold / Divert / Override.
5. `ExitRouteStrategy`: for a vessel already inside a zone, route to the nearest point outside every active zone, then continue normally (FR-68).
6. Fix the TA polygon problems first: self-crossing near Hormuz and a degenerate spike at (22.0, 60.0). See `docs/DATA_NOTES.md`.

## Concurrency
- Swing EDT for UI only. `SwingWorker` for long operations. The simulated clock runs on a `javax.swing.Timer` or scheduled executor and publishes events; do not touch Swing from non-EDT threads.
- Two dispatchers editing the same entity: second save fails with `ConcurrentUpdateException` and the UI offers reload (FR-83).

## Testing layout
`src/test/java/com/fleetops/...` mirrors main. Pure logic (routing, fuel, conflicts, alerts, simulation, password hashing) is tested with plain JUnit. Services are tested with Mockito fakes for repositories. Repository tests may use H2 in MySQL mode. JaCoCo report via `mvn verify`.
