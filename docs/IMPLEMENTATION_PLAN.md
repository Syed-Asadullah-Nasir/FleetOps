# Implementation Plan

Work top to bottom. One branch per row, small commits, PR into `main`, then tick the box in the last commit of the branch. Model column: see `MANUAL_GUIDE.md` (O = Opus 5.5, S = Sonnet 5.5, H = Haiku 5.5).

| # | Done | Branch | Scope | Requirements | Model |
|---|---|---|---|---|---|
| 0 | [x] | `chore/project-setup` | Maven `pom.xml` (Java 26, Hibernate, MySQL driver, JTS, JUnit 5, Mockito, JaCoCo, JavaDoc), folder tree, `Main`, `.gitignore`, `config.properties.example`, logging | NFR-14, 17, 20, 21, 26, 28 | S |
| 1 | [x] | `feature/domain-model` | All enums and entities from `CLASS_CATALOG.md`, `GeoPoint` math (haversine, distance in NM), `Serializable` classes | NFR-24, 25 | S |
| 2 | [x] | `feature/database-schema` | `db/schema.sql` from `DATABASE_SCHEMA.md`, Hibernate config, `HibernateUtil`, `DatabaseManager`, entity mappings with `version` | NFR-22, 23 | O |
| 3 | [x] | `feature/repositories` | `Repository<T,ID>`, `HibernateRepository`, all entity repositories, `JdbcReportRepository`, `JdbcSettingsRepository`, H2 tests | NFR-07, 12, 23 | S |
| 4 | [x] | `feature/security-auth` | `PasswordHasher`, `AuthService` (lockout), `UserService`, role checks in services, exceptions | FR-01..06, NFR-10, 11, 27 | S |
| 5 | [x] | `feature/observer-events` | `FleetEvent`, `FleetEventType`, `FleetEventPublisher`, `FleetEventListener` + tests | NFR-16 | S |
| 6 | [x] | `feature/fleet-data-import` | `ImportService` for `fleet.json`, polygon validation (closed, self-crossing, spike), position checks, adjusted copy, `VesselService`, `PortService` | FR-07..16, FR-86 | O |
| 7 | [x] | `feature/restricted-areas` | `RestrictedAreaService` (create/edit/activate/delete, risk level), re-check hook | FR-17..22 | S |
| 8 | [x] | `feature/routing-engine` | `RouteGraphBuilder`, `RouteGraph`, `VisibilityGraphRouteStrategy`, `ExitRouteStrategy`, `RouteResult`, `NoRouteAvailableException`, thorough tests incl. blocked strait | FR-23..32, FR-66..73, NFR-01, 19 | O |
| 9 | [x] | `feature/fuel-strategies` | `FuelStrategy`, distance-based and speed-adjusted, `FuelService`, sufficiency check, edge cases | FR-33..37, FR-74..80 | S |
| 10 | [x] | `feature/voyage-service` | `VoyageService` (plan, start, hold, divert, override, cancel, recalculate, exit route), `RoutingService`, events, audit | FR-23..32, 74..80 | O |
| 11 | [x] | `feature/alerts-conflicts` | `ConflictDetectionService`, `AlertService`, alert rules, reminders, auto-resolve, optimistic locking | FR-38..44, FR-81..89 | O |
| 12 | [x] | `feature/incidents-chat` | `IncidentService`, assistance requests, status history in audit log, `ChatService` with incident/request context | FR-45..52 | S |
| 13 | [x] | `feature/simulation-clock` | `SimulationService` (start, pause, resume, speed), vessel movement, fuel burn, arrivals; `VoyageService.updateProgress` with the FR-80 speed check (adds `vessels.position_updated_at`); calls the help-request reminder check regularly | FR-57, FR-80, FR-82, FR-87, NFR-02 | O |
| 14 | [x] | `feature/reports-snapshots` | `ReportService`, `SettingsService`, serialization with `serialVersionUID`, DB blob + file export, restore | FR-61..65, NFR-24 | S |
| 15 | [x] | `feature/audit-log` | Audit hooks in the remaining services (`AuditService` was built in row 10) | NFR-13, FR-52 | S |
| 16 | [x] | `feature/ui-shell-login` | Look and feel, `LoginFrame`, `MainFrame` with role routing, error dialogs; start-up wiring (pending from rows 10-13): subscribe `VoyageService` and `ConflictDetectionService` to the publisher, call `SimulationService.startHeartbeat()` at start-up and `shutdownHeartbeat()` and `stop()` on exit | FR-01, NFR-04..06 | S |
| 17 | [x] | `feature/ui-live-map` | `LiveMapPanel` (Java2D: polygon, ports, vessels, routes, zones, pan/zoom, click to pick point) | FR-22, FR-53..60, NFR-02, 26 | O |
| 18 | [x] | `feature/ui-admin` | `AdminPanel`: users, vessels, ports, import, draw restricted area (list the vessels already inside it and ask to confirm), settings, snapshots, reports | FR-01..22, FR-61..65, FR-66 | S |
| 19 | [x] | `feature/ui-dispatcher` (split: 19a `feature/ui-dispatcher-voyages`, 19b `feature/ui-dispatcher-alerts`) | `DispatcherDashboard`, `VoyagePlannerPanel` (No route available + Hold/Divert/Override), `AlertPanel`, incident handling, clock control, `ChatPanel`, highlight help requests created while no Dispatcher was logged in | FR-23..52, FR-82 | S |
| 20 | [x] | `feature/ui-operator-console` (split: 20a `feature/change-poller`, 20b `feature/ui-operator-console`) | `OperatorConsole`: own vessel, map, report incident, request assistance, chat; shared change poller so separate windows see each other | FR-43, FR-45..60, FR-85, NFR-02 | S |
| 21 | [x] | `test/edge-cases-coverage` | JUnit for SRS 2.11-2.13 behaviours, coverage gaps, JaCoCo >= 70 percent on service + domain (and the whole project), `docs/TEST_TRACEABILITY.md`, `docs/TEST_PLAN.md` | NFR-19, 20, 29 | S |
| 22 | [x] | `chore/final-polish` (with row 23) | JavaDoc gaps, `README`, run instructions, screenshots, sample data notes | NFR-17 | H |
| 23 | [x] | `chore/final-polish` (with row 22) | Full review against SRS, remove dead code, fix warnings, final `mvn verify` | all | O |

## Definition of done for every row
- Compiles, `mvn -q test` passes, new logic has JUnit tests.
- JavaDoc on public classes and methods.
- Commits are small and follow `docs/GIT_WORKFLOW.md`; branch pushed; PR opened with FR/NFR IDs listed.
- Checkbox above ticked in the last commit.
