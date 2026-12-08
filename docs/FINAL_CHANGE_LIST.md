# Final Change List for the Phase 1 Documents

What has to be updated in the Phase 1 documents (`FleetOps_SRS.docx`, the ERD, the class and package diagrams, the use
case diagram and `FleetOps_Design_Doc.docx`) so they match the delivered code. It consolidates `docs/DESIGN_CHANGES.md`
(row by row, with the reasons) and `docs/DB_MIGRATIONS.md` (the `ALTER TABLE` statements). State: branch
`chore/final-polish`, 27 Nov 2026. `docs/CLASS_CATALOG.md` and `docs/DATABASE_SCHEMA.md` already match the code.

> **Applied on 2026-12-08** (branch `docs/final-design-update`): the SRS, the four diagrams and the Design Document are version 2. The SRS numbers the new requirements FR-90 (diversion options), FR-91 (edit ports) and FR-92 (Measure tool). See the last section of `docs/DESIGN_CHANGES.md`.

## (a) SRS: new and changed requirements

| # | Change | Kind | Proposed wording |
|---|---|---|---|
| 1 | **FR-90 diversion options** (new row in 2.11-2.13; the traceability line "FR-66 to FR-89" becomes "FR-66 to FR-90") | New | "When a voyage has no route, the system shall give the Dispatcher a list of options, each marked as recommended (at most one), available, needs override or hold, and each showing its route, total distance, distance inside active restricted areas, and fuel needed against fuel on board and reserve. The system shall not change the voyage until the Dispatcher confirms an option. For a vessel outside every active restricted area, the options are the ports reachable without entering an active restricted area, the nearest one recommended, and holding position. For a vessel inside an active restricted area whose destination cannot be reached after an exit route, the options are the original destination, the other ports (at most five shelter ports) and exiting to the nearest safe point to hold there, ranked by the distance inside restricted areas and then the total distance; holding position at sea inside the area is not offered, and a vessel docked at a port inside the area is offered to stay at that port. Requesting the exit route and proceeding through the restricted area are listed but never recommended. A port inside an active restricted area, a route that enters one, or a port beyond the fuel range shall be selectable only through the override option. If the vessel has fuel on board but no option is within its fuel range, holding position is recommended, the fuel range is shown and the Operator is asked to request assistance. The 'No route available' alert shall name the recommended option and the fuel range." |
| 2 | **FR-27** hold position | Changed by FR-90 | Add: "For a vessel at sea inside an active restricted area, holding position is not offered; the options of FR-90 apply." |
| 3 | **FR-29** override route | Changed by FR-90 | "The override option shall require a written reason, shall record the Dispatcher and the time, shall mark the voyage as overridden, and shall use the route with the least distance inside active restricted areas." (Phase 1: a route ignoring the areas.) |
| 4 | **FR-23 origin rule** | Narrowed | "...by choosing a vessel, an origin (the vessel's current position, or the port the vessel is at), a destination port and a departure time." |
| 5 | **FR-72 no overlapping zones** | Changed | "When an Administrator draws or edits a restricted area, the system shall require at least three points and no self-crossing edges and shall ignore any part outside the navigable water. An active restricted area shall not overlap another active restricted area: the system shall offer to merge them into one area with the highest risk level, or the Administrator adjusts the shape." (Phase 1 allowed overlaps.) |
| 6 | **Edit ports** (new row after FR-16) | New | "The Administrator shall be able to edit a port's name, country and location; moving a port that unfinished voyages use shall require confirmation and recalculate their routes." |
| 7 | **Recalculate all** | Extension of FR-30 / FR-73 | Optional sentence for FR-30: "The Dispatcher shall also be able to recalculate all unfinished voyages at once; overridden voyages and held voyages that have a route are left as they are." |
| 8 | **Set password** | Closes a gap of FR-04 | Add to FR-04: "...and set a new password for an account (stored as a salted hash; a blocked account is unblocked)." |
| 9 | **Change poller** (several programs on one database) | Extension of FR-43 / NFR-02 | Optional sentence for FR-43: "This also applies when Dispatchers and Vessel Operators use separate program windows on the same database; changes appear within about one second." |
| 10 | **Measure tool** | UI aid, no SRS row needed | If listed: "The Dispatcher and the Administrator shall be able to measure the straight-line distance between points clicked on the map." |
| 11 | **Port cluster display**, map declutter, voyage list filters, Operator tab badges | Display only, no SRS row needed | Optional note under FR-53/FR-55: vessels at one port are drawn on a ring with a "+N" list; names are decluttered when zoomed out; the voyage list can be filtered and sorted. |
| 12 | **Use case rename** (use case diagram) | Label | "View own reports and dispatcher responses" becomes **"View own incidents, help requests and responses"** (not the generated reports of FR-61). |
| 13 | **Refuelling ship** | Not built | Remove from any Phase 1 plan text, or mark as future work. |
| 15 | **`users.last_seen_at`** (migration M005, FR-82) | New nullable column, not versioned | ERD and Design Document: add `last_seen_at DATETIME NULL` to `users`; FR-82 is now met in full (help requests created while no Dispatcher was logged in are highlighted at the next Dispatcher login). |
| 14 |**Audit Log tab, status bar, Save as Inactive, Vessels inside column** (mockup items) | Built as approved extensions (`feature/admin-ui-mockup-gaps`) | Optional notes: NFR-13, "The Administrator shall be able to read the audit log"; FR-17/FR-19, "A new area may be saved as inactive"; FR-66, "The area list shows how many vessels are inside each area". The status bar and the mockup's simulation date are not in the SRS. |

**Known simplifications to state in the SRS or the report** (not        
  requirement changes): two Dispatcher windows running the clock move     
  vessels twice per beat; FR-44 across programs can still

## (b) ERD: tables and columns

Every change since Phase 1 (`docs/DB_MIGRATIONS.md`; `schema.sql` contains all of them):

| Migration | Table | Column | Phase 1 | Now | Why |
|---|---|---|---|---|---|
| M001 | `vessels` | `code` | (none) | `VARCHAR(20) NOT NULL`, unique `uk_vessels_code` | the fleet file's ship id (MV-1) (FR-07, FR-86) |
| M001 | `vessels` | `fuel_capacity_t` | `NOT NULL` | `DECIMAL(10,2) NULL` | the fleet file has no capacity |
| M001 | `vessels` | `fuel_burn_t_per_nm` | `NOT NULL` | `DECIMAL(8,4) NULL` (NULL = system default, FR-33) | per-vessel override is optional |
| M001 | `ports` | `code` | (none) | `VARCHAR(20) NOT NULL`, unique `uk_ports_code` | the fleet file's port id (KWT-1) |
| M001 | `ports` | `country` | `NOT NULL` | `VARCHAR(60) NULL` | the fleet file has no country |
| M002 | `vessels` | `position_updated_at` | (none) | `DATETIME NULL` | the FR-80 plausibility check compares with the last position time |
| M003 | `audit_log` | `entity_type` | 6 values | adds `SETTINGS_SNAPSHOT` | audit of snapshot restores (NFR-13) |
| M004 | `audit_log` | `entity_type` | | adds `PORT` | audit of port edits (extension "Edit ports") |

No table was added or removed; no relationship changed. Optimistic locking (`version`) is on `users`, `vessels`,
`navigable_area`, `restricted_areas`, `voyages`, `alerts`, `incidents` and `assistance_requests`, as in Phase 1.

## (c) Class and package diagrams

The package diagram gets one new package, **`service.sync`**. Constructors are listed only where they take
dependencies. "+" = added class, "~" = changed class.

### `com.fleetops` (root)
- + `AppContext`: composition root; `+create()`, `+start()`, `+startChangePolling()`, `+logout()`, `+close()`, one accessor per service (`+voyages(): VoyageService`, ...). Arrows to every service, repository and unit of work.
- + `AppLogging`: `+configure(logDirectory: Path)`, `+installUncaughtExceptionHandler(...)` (NFR-28).
- ~ `Main`: start-up window, `AppContext.create()` in the background, first Administrator, login; `roleViews(AppContext)`.

### `domain`
- ~ `Vessel`: `-code: String`, `-fuelCapacityT: Double`, `-fuelBurnPerNm: Double`, `-positionUpdatedAt: LocalDateTime`, `+moveTo(target: GeoPoint, at: LocalDateTime)`.
- ~ `Port`: `-code: String`. ~ `Voyage`: transient `-routeMessage: String`.
- ~ `User`: `+isLocked(now: LocalDateTime): boolean`. ~ `RestrictedArea`, `NavigableArea`: `+distanceNmTo(point: GeoPoint): double`.
- + `GeoPolygon` (geometry without a database), + `PolygonWktConverter` (`AttributeConverter` to WKT).
- + `ReportData` (nested `VoyageSection`) and + `SettingsData` (nested `RuleEntry`): the serialized payloads, fixed `serialVersionUID` (NFR-24); `Report` and `SettingsSnapshot` store their bytes.
- + enum `ChangeSource`; `AuditEntityType` gains `SETTINGS_SNAPSHOT`, `PORT`.

### `observer`
- ~ `FleetEvent`: `+external(type, payload): FleetEvent`, `+isExternal(): boolean`; `FleetEventType` gains `PORT_CHANGED`.
- + `ChangeNotice` (payload of a polled event).

### `repository`, `repository.hibernate`, `repository.jdbc`
- + «interface» `UnitOfWork`: `+inTransaction(work: Supplier<T>): T`, `+afterCommit(action: Runnable)`; + `HibernateUnitOfWork`, + `JdbcUnitOfWork`.
- ~ `VesselRepository`, `PortRepository`: `+findByCode(code: String)`; `PortRepository`: `+saveNavigableArea(area)`; `IncidentRepository`: `+findByVessel(vesselId)`; `ChatRepository`: `+findAfter(messageId)`.
- + `JdbcAuditLogRepository` (append-only), + «interface» `ChangeStampRepository`, + `ChangeStamp`, + `JdbcChangeStampRepository` (one statement per second).

### `security`, `exception`
- + `AccessControl`: `+requireLoggedIn(user)`, `+requireRole(user, allowed: Role...)` (NFR-11).
- + `AccessDeniedException`, `ConfirmationRequiredException` (FR-80), `VesselsInsideAreaException` (FR-66), `OverlappingZoneException` (FR-72), `PortInUseException` (port edit). ~ `NoRouteAvailableException(origin, destination, reason)`.

### `strategy.route`, `strategy.fuel`
- ~ `RouteGraphBuilder(zoneMarginDeg: double)`, `RouteGraph` (`+getNodes()`), `RouteResult` (`+of(points, exitLegPoints)`, `+notFound(message)`), `ExitRouteStrategy(builder, next: RouteStrategy)` «delegates to next», `VisibilityGraphRouteStrategy(builder)`.
- + `RouteGeometry` (package-private, JTS), + `LeastExposureRouter`, + `MinExposureRouter`, + `ZoneExposure` (NM inside zones). The two routers are not `RouteStrategy`s, because they may cross a zone.
- ~ `DistanceBasedFuelStrategy(defaultBurnPerNm: DoubleSupplier)`, `SpeedAdjustedFuelStrategy(defaultBurnPerNm, referenceSpeedKnots)`.

### `service.auth`
- ~ `AuthService(users, hasher, clock: Clock)`. ~ `UserService(users, hasher, auth, audit, work)`: `+setPassword(userId, password, confirmation)`. + `AdminBootstrap` (first Administrator).

### `service.fleet`
- ~ `VesselService`: `+updateVessel`, `+searchVessels(name, status, cargoType)`, `+vesselOfOperator(userId)`.
- ~ `PortService`: `+listPorts()`, `+updatePort(portId, name, country, location, confirmed)`.
- ~ `RestrictedAreaService(areas, vessels, auth, events, audit, work)`: `+createArea(name, description, riskLevel, vertices, confirmed)`, `+update(area, confirmed)`, `+setActive(areaId, active, confirmed)`, `+listAreas()`, `+getArea(areaId)`, `+proposeMerge(...)`, `+mergeArea(...)`, `+overlapsBetweenActiveAreas()`.
- + `FleetFileReader` (Jackson), + `FleetFile`, + `PolygonValidator`, + `PositionCheck`, + `ZoneGeometry`, + `PortProximity`, + `MarkerRules`, + `MapService` (`+snapshot(): MapSnapshot`, role-filtered), + `MapSnapshot` (records `PortMark`, `VesselMark`, `RouteLine`, `ZoneShape`, `AlertMark`, enum `VesselState`).

### `service.voyage`
- ~ `VoyageService`: `+planVoyage(vesselId, originPortId, destinationId, departureTime)`, `+editVoyage(...)`, `+start`, `+cancel`, `+hold`, `+overrideRoute(voyageId, reason)`, `+divert(voyageId, portId, overrideReason)`, `+divertOptions`, `+recommendDiversion`, `+exitAndHold`, `+requestExitRoute`, `+recalculate`, `+recalculateUnfinished(progress)`, `+voyagesToRecheck()`, `+listVoyages()`, `+originPortOf(vesselId)`, `+updateProgress(position, speedKnots, fuelT, status, confirmed): Vessel`, `+myActiveVoyage()`, clock methods `+completeArrival`, `+holdOutOfFuel`, `+holdAtSafePoint`, `+arriveIfAtDestination`; implements `FleetEventListener`.
- ~ `RoutingService`: `+calculate(vessel|origin|from, destination)`, `+calculateExit(vessel, destination)`, `+calculateExitFrom`, `+calculateIgnoringZones`, `+calculateLeastExposure`, `+calculateMinExposure`, `+insideZonesNm`, `+entersActiveZone`, `+isInsideActiveZone`.
- ~ `FuelService`: `+check(route, vessel): FuelCheck`, `+requireFuelOnBoard`, `+rangeNm`, the burn and reserve settings.
- ~ `ConflictDetectionService(alerts, areas, voyages, vessels, routing, advisor)`: implements `FleetEventListener`.
- ~ `SimulationService(..., clock, executors)`: `+startHeartbeat()`, `+checkReminders()`, `+getSpeed()`, `+isRunning()`.
- + `DiversionAdvisor`, `DiversionRecommendation`, `DiversionOption`, `DiversionCategory`, `DivertOption`, `FuelCheck`, `RecalculationSummary`, `RouteProgress` (package-private).

### `service.alert`, `service.admin`
- ~ `AlertService`: `+raise(alert): Optional<Alert>`, `+raiseCritical`, `+acknowledge(alertId, expectedVersion, comment)`, `+resolve(alertId, expectedVersion, comment)`, `+autoResolve(vessel, noLongerHolds)`, `+listAlerts(type, severity, vesselId, status)`, `+listRules()`, `+updateRule(...)`, `+remindUnansweredHelpRequests(now)`.
- ~ `IncidentService`: `+respondToIncident`, `+respondToRequest`, `+updateIncidentStatus`, `+updateRequestStatus` (all with `expectedVersion`), `+assign`, `+assignToMe`, `+listIncidents`, `+listRequests`, `+myIncidents`, `+myRequests`, `+countWaitingHelpRequests`. The `user` parameters of Phase 1 were dropped (the services take the logged-in user).
- ~ `ChatService`: `+send(vesselId, body, incidentId, requestId)`, `+history(vesselId)`, `+messagesAfter(messageId)`.
- ~ `ReportService`: `+generate(type, Map<String, String>)`, `+listReports`, `+open`, `+exportReport`, `+importReport`. ~ `SettingsService`: `+restoreSnapshot(snapshotId, confirmed)`, `+restoreFromFile`, `+exportSnapshot`, `+setPositionToleranceNm`. + `SerialCodec` (package-private, filtered reading).

### `service.sync` (new package)
- + `ChangeDetector`, + `ChangePoller` (`INTERVAL_MS = 1000`) with the nested interface `NewMessages` (given `ChatService::messagesAfter` by `AppContext`). Arrows: `ChangePoller -> ChangeStampRepository`, `-> ChangeDetector`, `-> FleetEventPublisher`, `-> NewMessages`.

### `ui`
- `ui.frame`: ~ `LoginFrame(auth, onLoggedIn)`, ~ `MainFrame(user, views: RoleViews, onLogout)`, + `RoleViews`, + `FirstAdministratorDialog`, + `StartupWindow`.
- `ui.admin`: ~ `AdminPanel` (tabs), + `AdminServices`, `UsersTab`, `FleetTab`, `PortsTab`, `AreasTab`, `ImportTab`, `SettingsTab`, `ReportsTab`, `AlertRulesPanel`, `SystemLimitsPanel`, `SnapshotsPanel`, `ReportText`.
- `ui.dispatcher`: ~ `DispatcherDashboard` (tabs), ~ `VoyagePlannerPanel`, ~ `AlertPanel`, ~ `ChatPanel` (moved here from `ui.common`); + `DispatcherServices`, `DashboardTab`, `ClockPanel`, `VoyageListPanel`, `VoyageDetailPanel`, `NoRoutePanel`, `RecheckBanner`, `IncidentsTab`, `IncidentDetailPanel`, `HelpRequestBanner`, `VoyageFilter`, `VoyageSort`, `ReasonDialog`, `CaseRow`, `CaseFilter`, `CaseActions`, `ChatThread`.
- `ui.operator`: ~ `OperatorConsole(OperatorServices, User)` (two pages); + `OperatorServices`, `StatusPanel`, `ProgressPanel`, `IncidentForm`, `AssistanceForm`, `ActionsPanel`, `MyReportsPanel`, `ReportDetailPanel`, `OperatorChatPanel` (replaces the drawn `OperatorConsole -> ChatPanel`), `UnreadTracker`, `FuelFacts`.
- `ui.map`: ~ `LiveMapPanel(source: MapDataSource, publisher)` with modes, selection and `fitTo`; + `MapHost` (one map shared by tabs), `MapViewport`, `MapHitTester`, `LabelLayout`, `ZoneLabelLayout`, `PortClusters`, `PortClusterLayout`, `PortVesselList`, `ZoneEditModel`, `MeasureModel`, `OverlayState`, `MapMode`, `MapListener`, `MapDataSource`.
- `ui.common`: + `Background` (SwingWorker), `EventReload`, `ErrorDialogs`, `ErrorMessages`, `UiKit`, `Theme`, `RowTableModel`, `WrappedLabel`.

Main relationship changes: every service `-> AuthService` (the catalog leaves this arrow out); `-> UnitOfWork` for every
service that writes several tables; `VoyageService -> ConflictDetectionService` and `SimulationService ->
ConflictDetectionService` are «via events», not calls; the screens reach services only through `AdminServices`,
`DispatcherServices` and `OperatorServices`, and the map only through `MapService` and `MapSnapshot`.

## (d) Design Document: changed design decisions and patterns

- **Strategy.** `RouteStrategy` has two implementations (`VisibilityGraphRouteStrategy`, `ExitRouteStrategy`, which delegates to the next strategy after the exit leg); `RoutingService` receives them in its constructor and can swap them. The override and inside-zone options use `LeastExposureRouter` and `MinExposureRouter`, which are separate on purpose because they may cross a zone. `FuelStrategy` has `DistanceBasedFuelStrategy` and `SpeedAdjustedFuelStrategy`; both read the system default burn rate through a `DoubleSupplier`, so a changed setting applies at once.
- **Observer.** Services publish `FleetEvent`s through `FleetEventPublisher` only **after their transaction commits** (`UnitOfWork.afterCommit`). Listeners are services (`VoyageService` re-checks voyages on zone and port changes, `ConflictDetectionService` raises and clears alerts) and screens (`LiveMapPanel`, `ChatPanel`, `EventReload`, which merges bursts into one reload). A failing listener is logged and does not stop the others.
- **Change poller (new).** Separate programs share only the database, so the in-process publisher cannot reach them. `ChangePoller` reads one summary row per second (`JdbcChangeStampRepository`: row count, highest id and a change sum per watched table), compares it with the last one and publishes the matching events as **external** events, which the services ignore (no duplicate alerts or audit entries). It runs for every logged-in session and survives database outages.
- **Repository/DAO.** Services depend only on repository interfaces. Hibernate implements the entity repositories; JDBC (`PreparedStatement` only, NFR-12) implements reports, settings, the audit log for JDBC transactions and the change stamps.
- **Unit of Work (new pattern).** `UnitOfWork.inTransaction` (Hibernate and JDBC implementations) runs a multi-table change in one transaction with rollback on error (NFR-07); inner units join the outer one; `afterCommit` defers events until the data is committed.
- **Optimistic locking (FR-83).** `version` columns on eight tables; a stale save throws `ConcurrentUpdateException` and the screens ask the user to reload. Alerts, incidents, help requests, restricted areas and voyages carry the version the user saw (`expectedVersion`); voyage actions send it too (`expectedVersion` on `VoyageService`). The clock moves each vessel in its own transaction, so a conflict skips only that vessel for one beat.
- **Permissions (NFR-11).** Every role-limited service method starts with `AccessControl.requireRole`; the services take the logged-in user from `AuthService` instead of a `user` parameter, so nobody acts in someone else's name.
- **Composition root.** `AppContext` builds and wires everything once; `Main` shows a start-up window, creates the first Administrator on an empty database (`AdminBootstrap`, no default account) and opens the login. The clock starts paused (FR-87); a reminder heartbeat runs every 30 s for Dispatchers.
- **Map design.** The UI never sees entities: `MapService` builds an immutable, role-filtered `MapSnapshot`, and `LiveMapPanel` draws it with Java2D from stored data (no internet, NFR-26); pure helper classes (viewport, hit testing, label and cluster layout) are unit-tested without a display.
- **Serialization (NFR-24).** Reports and snapshots serialize `ReportData` and `SettingsData` (fixed `serialVersionUID`), not the entities; `SerialCodec` reads files through an `ObjectInputFilter` that admits only the expected classes.
- **Data import.** `FleetFileReader` (Jackson) checks the file; the original TA file is refused (spike, crossing at Hormuz) and the adjusted copy is imported in one transaction with skip or update for existing ids (FR-13, FR-15, FR-86).
- **Time.** `AuthService`, `VoyageService` and `SimulationService` take a `java.time.Clock`, so time-based rules (5-minute block, FR-80 speed check, reminders, clock steps) are tested without waiting.
- **Java level.** Built for Java 17 (`maven.compiler.release` 17) and runs on JDK 17 or later (NFR-26); tested on JDK 17, 21 and 26. Every file read names UTF-8.
- **Testing.** 2315 JUnit 5 tests with Mockito and H2 in MySQL mode, including end-to-end tests on the real application (`FleetWorld`), a permission matrix, two-user concurrency tests and a layering check; JaCoCo requires at least 70 percent lines of `service` + `domain` and of the whole project (91.8 percent overall, 98.5 percent for service and domain).
