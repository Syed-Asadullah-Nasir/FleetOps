# Design Changes

Everything in the code that differs from the Phase 1 design: the diagrams in `docs/diagrams/*.drawio` and the original `docs/CLASS_CATALOG.md` and `docs/DATABASE_SCHEMA.md` (as merged in PR #1). Until 2026-12-08 the `.drawio` files were not updated and this file was the bridge between them and the code; since then the diagrams, the SRS and the Design Document are version 2 and match the code (last section). Read it before changing the catalog.

Each row lists:
- tables and columns
- changed signatures (before and after)
- new classes and methods
- relationship arrows
- behaviour decisions

Each section says whether the catalog already shows the change. The SQL for table changes is in `docs/DB_MIGRATIONS.md`.

**Covered so far:** rows 6 to 18 and 19a (rows 6 to 13 are PRs #8 to #15, row 14 is PR #17, row 15 is PR #18, row 16 is PR #19, row 17 is PR #20 and row 18 is PR #22; rows 14 to 19a were written together with their code), collected from their git history, code and PR descriptions. Rows 1 to 5 did not change the catalog or the tables (the only catalog edit was the Java version in its introduction, `b4aaf26`). Classes and members they added without a catalog entry, such as helpers, have not been checked yet. Each later row that changes the design adds its own section. Work outside the plan rows, such as the diversion recommendation, gets its own section at the end too.

---

## Java language level (decision of 2026-11-21)

The project stays on **Java 26**: `maven.compiler.release` is not changed until after the evaluation. The SRS (NFR-26) only asks for "JDK 17 or later", so the rule for all new code is:
- **Only Java 17 language features and APIs.** Not allowed: pattern matching in `switch`, record patterns, sequenced collections (`getFirst()`, `getLast()`, `reversed()` on lists), virtual threads, and anything else added after Java 17. Allowed and already used: records, `instanceof` patterns, switch expressions, text blocks, sealed types, `Stream.toList()`.
- **UTF-8 is named explicitly for any file I/O** (`StandardCharsets.UTF_8`), so the result does not depend on the platform default charset.

**Dry run, 2026-11-21:** all of `src/main` (245 files) and `src/test` (193 files) compiled at `--release 17` with zero errors, and all 1745 tests passed on JDK 26 and on JDK 21. Nothing in the build was changed because of it.

Recorded in `CLAUDE.md` ("Tech stack"). No code, table or diagram changes.

**Update, 2026-12-08 (after the evaluation): the build targets Java 17.** `maven.compiler.release` is 17, so the compiler itself refuses anything newer than Java 17, and the maven-enforcer-plugin stops the build on a JDK older than 17 (NFR-26: "JDK 17 or later"). The surefire flag `-XX:+EnableDynamicAgentLoading`, which JDK 17 does not know, moved to the `jdk21-agents` profile that is active on JDK 21 and later. `mvn clean verify` (2315 tests and the JaCoCo minimums) passed on JDK 17, JDK 21 and JDK 26. No code changes were needed.

---

## Row 6: fleet data import (`feature/fleet-data-import`, PR #8)

### Tables and columns (migration M001)

| Table | Column | Phase 1 | Now |
|---|---|---|---|
| `vessels` | `code` | (none) | `VARCHAR(20) NOT NULL`, unique (`uk_vessels_code`) |
| `vessels` | `fuel_capacity_t` | `DECIMAL(10,2) NOT NULL` | `DECIMAL(10,2) NULL` |
| `vessels` | `fuel_burn_t_per_nm` | `DECIMAL(8,4) NOT NULL` | `DECIMAL(8,4) NULL` (NULL = system default, FR-33) |
| `ports` | `code` | (none) | `VARCHAR(20) NOT NULL`, unique (`uk_ports_code`) |
| `ports` | `country` | `VARCHAR(60) NOT NULL` | `VARCHAR(60) NULL` (the fleet file gives no country) |

Why: the fleet file identifies ports and vessels by IDs such as `KWT-1` and `MV-1` (FR-07, FR-86) and has no capacity, burn rate or country. Commits `01e9778` (schema doc), `ebd63dc` (schema and entities).

### Changed classes and signatures (catalog updated in `65f7987`)

| Class | Phase 1 | Now |
|---|---|---|
| `Vessel` | no `code` | `-code: String` |
| `Vessel` | `-fuelCapacityT: double`, `-fuelBurnPerNm: double` | `-fuelCapacityT: Double`, `-fuelBurnPerNm: Double` (may be unknown) |
| `Vessel` | `Vessel(name, cargoType, fuelCapacityT, fuelCurrentT, fuelBurnPerNm, speedKnots, position)` | `Vessel(code, name, cargoType, fuelCapacityT, fuelCurrentT, fuelBurnPerNm, speedKnots, position)` (constructors are not drawn in the catalog) |
| `Port` | no `code` | `-code: String` |
| `Port` | `Port(name, country, location)` | `Port(code, name, country, location)` (not drawn in the catalog) |
| `VesselRepository` | `findByOperator` only | adds `+findByCode(code: String): Vessel` |
| `PortRepository` | `findByName`, `getNavigableArea` | adds `+findByCode(code: String): Port` |

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `PortRepository` | `+saveNavigableArea(area: NavigableArea): NavigableArea` |
| `GeoPolygon`, `NavigableArea` | `+distanceNmTo(point: GeoPoint): double` (0 inside, otherwise NM to the nearest edge) |
| `VesselService` | `+updateVessel(vesselId: int, changes: Vessel): Vessel` (FR-08), `+searchVessels(name: String, status: VesselStatus, cargoType: String): List<Vessel>` (FR-10), `+vesselOfOperator(userId: int): Vessel` (FR-85) |
| `PortService` | `+listPorts(): List<Port>` (FR-16) |
| `ImportService` | constants `SKIP = "skip"` and `UPDATE = "update"` for the `onDuplicate` argument |

### New classes (not in the catalog)

| Class | Package | Purpose |
|---|---|---|
| `UnitOfWork` (interface), `HibernateUnitOfWork` | `repository`, `repository.hibernate` | Several repository calls in one transaction (NFR-07, FR-86). The catalog only had arrows to it until row 13 added a section. |
| `PositionCheck` | `service.fleet` | Is a position in the navigable water within the tolerance (FR-14, FR-71) |
| `PolygonValidator` | `service.fleet` | Closed, at least 3 points, no crossing edges, no spike; problems listed with point numbers (FR-13, also used for FR-72) |
| `FleetFileReader` | `service.fleet` | Reads and checks the TA's fleet JSON with Jackson (FR-11, FR-12) |
| `FleetFile` (record, with `PortRecord` and `VesselRecord`) | `service.fleet` | The checked content of a fleet file |
| `Inputs` (package-private) | `service.fleet` | Shared text and range checks (NFR-09) |

### Relationship arrows in the code but not in the catalog
Services also depend on `AuthService`. The catalog leaves that arrow out for every service.
- `ImportService -> UnitOfWork`
- `ImportService -> PositionCheck`
- `VesselService -> VoyageRepository` (FR-76: no retiring with an unfinished voyage)
- `VesselService -> UserRepository` (FR-05: linking operators)
- `VesselService -> PortRepository` (the navigable water for position checks)
- `VesselService -> PositionCheck`

### Behaviour decisions
- **Position tolerance (FR-14):** a system setting `position.tolerance.nm`, default 0.5 NM, allowed 0 to 10 NM.
- **Import in two steps (FR-86):** everything is checked first and every problem is reported at once. Then everything is saved in one transaction, so all or nothing is imported.
- **Existing IDs:** a port or vessel ID that already exists is skipped or updated, as the Administrator chooses (`skip`/`update`). An update keeps the stored tank capacity, burn rate and voyage status. A name that belongs to another ID is an error.
- **Positions outside the water:** imported vessels outside the water get the status Position Invalid and are excluded from routing until corrected (FR-71). Ports outside the water are imported and listed.
- **Fleet file (FR-15):** the file is never changed. `data/fleet_adjusted.json` fixes the Hormuz crossing and the spike, as explained in `docs/DATA_NOTES.md`. `.gitattributes` keeps both data files byte for byte.
- **New vessels:** a new vessel can only be Idle or Retired; the system sets every other status. Correcting the position of a Position Invalid vessel makes it Idle.
- **No navigable water yet:** before any navigable water is imported, positions cannot be checked and are accepted.
- **Who may do what:** ports are listed for Administrators and Dispatchers. Any logged-in user may read the navigable water, because every role sees the map. There is only one navigable area; saving a new one replaces it.
- **Build:** `jackson-databind` added for reading the fleet file (`ee326f5`).

---

## Row 7: restricted areas (`feature/restricted-areas`, PR #9)

### Tables and columns
None.

### Changed signatures (catalog updated in `5ae07e5`)

| Class | Phase 1 | Now |
|---|---|---|
| `RestrictedAreaService` | `+createArea(name: String, vertices: List<GeoPoint>): RestrictedArea` | `+createArea(name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>): RestrictedArea` (FR-17 asks for a description and a risk level) |

### New members (catalog updated in `5ae07e5`)
- **`RestrictedAreaService`:**
  - `+listAreas(): List<RestrictedArea>`: all areas, active or not, so the Administrator can edit and reactivate them.
  - `+getArea(areaId: int): RestrictedArea`.

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `RestrictedAreaService` | constants `MAX_NAME_LENGTH = 100` and `MAX_DESCRIPTION_LENGTH = 255` (the column sizes) |

### Relationship arrows
- Added to the catalog in `5ae07e5`: `RestrictedAreaService -> FleetEventPublisher`.
- In the code but not in the catalog: `RestrictedAreaService -> PolygonValidator` (row 6).

### Behaviour decisions
- **Re-check hook (FR-21):** create, edit, activate, deactivate and delete each publish `ZONE_CHANGED` with the area as payload. A delete publishes the deleted area, so voyages it blocked can be re-checked. The listeners came later: voyage recalculation in row 10 and conflict detection in row 11.
- **Checks:**
  - The polygon is checked with `PolygonValidator` from row 6: at least 3 points and no crossing edges (part of FR-72).
  - The name is required and unique, ignoring case.
- **New areas** are active.
- **Edit (FR-18):** `update` changes the name, description, risk level and corners, but not the active flag. It saves with the version of the object the user loaded, so a stale copy gives `ConcurrentUpdateException` (FR-83).
- **Activate (FR-19):** `setActive` does nothing if the area already has that state.
- **Delete (FR-20):** the caller asks the user to confirm. Alerts that refer to the area stay in the history without an area, because the schema already has `alerts.restricted_area_id` `ON DELETE SET NULL`.
- **Who may do what (NFR-11):**
  - Only the Administrator writes, lists all areas and reads one area.
  - Any logged-in user may read the active areas, because every role sees them on the map (FR-22).
- **Deferred:**
  - The rest of FR-72 (parts outside the water ignored, overlapping areas joined) was done in row 8.
  - FR-73 was done in row 11.
  - FR-66 (list the vessels already inside a new area and ask to confirm) went to row 18.

---

## Row 8: routing engine (`feature/routing-engine`, PR #10)

### Tables and columns
None.

### Changed signatures (catalog updated in `463dc5d`)

| Class | Phase 1 | Now |
|---|---|---|
| `ExitRouteStrategy` | `-nearestSafePoint(point: GeoPoint): GeoPoint` | `-nearestSafePoint(geometry: RouteGeometry, point: GeoPoint): GeoPoint` |
| `VisibilityGraphRouteStrategy` | `-shortestPath(graph: RouteGraph): List<GeoPoint>` | `-shortestPath(graph: RouteGraph, from: GeoPoint, to: GeoPoint): List<GeoPoint>` |

### New members (catalog updated in `463dc5d`)
- **`ExitRouteStrategy`:** `-builder: RouteGraphBuilder`, `-next: RouteStrategy` and the constructor `+ExitRouteStrategy(builder: RouteGraphBuilder, next: RouteStrategy)`.
- **`NoRouteAvailableException`:** `+NoRouteAvailableException(origin: String, destination: String, reason: String)`, `+getOrigin()`, `+getDestination()`.
- **`RouteGraph`:** `-geometry: RouteGeometry`, `+getNodes(): List<GeoPoint>`, `~withPoints(points: GeoPoint...): RouteGraph` (adds the start and end points).
- **`RouteGraphBuilder`:**
  - `+DEFAULT_ZONE_MARGIN_DEG: double = 0.005` and `-zoneMarginDeg: double`.
  - `+RouteGraphBuilder(zoneMarginDeg: double)`.
  - `~geometry(area: NavigableArea, zones: List<RestrictedArea>): RouteGeometry`.
- **`RouteResult`:** static `+of(points: List<GeoPoint>, exitLegPoints: int)` and `+notFound(message: String)`; `+getPoints()`, `+getDistanceNm()`, `+getMessage()`.
- **`VisibilityGraphRouteStrategy`:** `-builder: RouteGraphBuilder` and `+VisibilityGraphRouteStrategy(builder: RouteGraphBuilder)`.

### New classes
- **`RouteGeometry`** (package-private, `strategy.route`, in the catalog since `463dc5d`): holds the JTS work, so the public API stays as drawn.
  - Fields: `-zones`, `-water`, `-margin`.
  - Methods: `~inWater`, `~isBlocked`, `~zoneNamesAt`, `~isClear`, `~staysInWater`, `~nodes`, `~exitCandidates`.

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `RouteGraph` | `~geometry(): RouteGeometry` (the accessor the strategies use) |
| `RouteGeometry` | the private prepared geometries `preparedWater` and `preparedBlocked`, kept for speed |
| `ExitRouteStrategy`, `RouteGraphBuilder`, `VisibilityGraphRouteStrategy` | no-argument constructors with the defaults (constructors are not drawn unless they take dependencies) |

### Relationship arrows (catalog updated in `463dc5d`)
- `ExitRouteStrategy -> RouteGraphBuilder`.
- `ExitRouteStrategy -> RouteStrategy «delegates to next»`.
- `RouteGraph -> RouteGeometry`.
- `RouteGraphBuilder -> RouteGeometry «create»`.
- `VisibilityGraphRouteStrategy -> NoRouteAvailableException «throws»`.
- `ExitRouteStrategy -> NoRouteAvailableException «throws»`.

### Behaviour decisions
- **Graph (FR-25):**
  - The nodes are the corners of the navigable water, plus the corners of a thin margin around the union of the **active** restricted areas.
  - An edge exists when the water covers the leg and the leg does not touch the blocked region. Edge weights are haversine distances in NM.
- **Search:** A* with a great-circle heuristic.
- **Inactive areas** are ignored (FR-19).
- **Overlapping areas (FR-72):** they are joined into one blocked region, and the parts outside the water are ignored.
- **Endpoints (FR-69):** a start or destination on land or inside an active area gives `NoRouteAvailableException`, and the message names the area. The same start and end gives a zero-length route.
- **Exit route (FR-68):**
  - A vessel inside an area first sails to the nearest safe point that can be reached without crossing land. Both points of that leg are marked `exitLeg`.
  - The normal route follows from there. With no exit path there is no route.
- **Margin:** 0.005° (about 0.3 NM), so a route passes an area at a small distance instead of touching its edge. It is small enough that the narrowest channel of the TA's Strait of Hormuz (about 1.3 NM) stays open while no area is active there.
- **Speed (NFR-01):** tested on the TA data. All 15 vessels to all 10 ports take about 1.6 s in total, each well under 3 s.

---

## Row 9: fuel strategies (`feature/fuel-strategies`, PR #11)

### Tables and columns
None. The two fuel settings are rows in the existing `system_settings` table.

### Changed signatures (catalog updated in `1b35aea`)

| Class | Phase 1 | Now |
|---|---|---|
| `DistanceBasedFuelStrategy` | no fields, no constructor | `-defaultBurnPerNm: DoubleSupplier` and `+DistanceBasedFuelStrategy(defaultBurnPerNm: DoubleSupplier)`, so the system default is read when it is needed |
| `SpeedAdjustedFuelStrategy` | `-speedFactor: double` | `+DEFAULT_REFERENCE_SPEED_KNOTS: double = 14.0`, `-defaultBurnPerNm: DoubleSupplier`, `-referenceSpeedKnots: double`, `+SpeedAdjustedFuelStrategy(defaultBurnPerNm: DoubleSupplier, referenceSpeedKnots: double)`, `+speedFactor(vessel: Vessel): double` (the factor depends on each vessel's speed, so it cannot be one stored number) |

### New members (catalog updated in `1b35aea`)
- **`FuelService`:**
  - `-settings: SettingsRepository`.
  - `+check(route: RouteResult, vessel: Vessel): FuelCheck`.
  - `+requireFuelOnBoard(vessel: Vessel): void` (FR-77).
  - `+defaultBurnPerNm()`, `+minimumReserveT()`, `+setDefaultBurnPerNm(tonsPerNm)`, `+setMinimumReserveT(tons)` (FR-33).

### New classes
- **`FuelCheck`** (record, `service.voyage`, in the catalog since `1b35aea`): `estimateT`, `reserveT`, `onBoardT`, `+requiredT()`, `+isSufficient()`, `+shortfallT()` (FR-34, FR-35, FR-37).
- **`BurnRates`** (package-private, `strategy.fuel`, not in the catalog): the shared part of both strategies. It takes the vessel's own burn rate or the system default, and checks the route and vessel arguments.

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `FuelService` | constants `BURN_KEY = "fuel.burn.default.t_per_nm"`, `RESERVE_KEY = "fuel.reserve.min.t"`, `DEFAULT_BURN_PER_NM = 1.0`, `DEFAULT_RESERVE_T = 100.0`. The catalog names the keys and defaults in its text, not as members. |
| `SpeedAdjustedFuelStrategy` | the one-argument constructor that uses the 14 kn reference |

### Relationship arrows (catalog updated in `1b35aea`)
- `FuelService -> SettingsService` became `FuelService -> SettingsRepository`: `SettingsService` only comes in row 14.
- Added: `FuelService -> FuelCheck «create»`.

### Behaviour decisions
- **Sufficient fuel (FR-34):** the fuel on board must be at least the estimate plus the minimum reserve. Equal counts as enough. A zero-length route needs only the reserve.
- **Burn rate (FR-33):** the vessel's own rate wins. A vessel without one (NULL since row 6) uses the system default.
- **Defaults:** 1.0 t/NM and a 100 t reserve when no setting is stored. Both are our own choice, because the SRS gives no numbers. A blank stored value also uses the default. A stored value that is not a number, or is out of range, gives a `ValidationException` asking for the setting to be corrected.
- **Settings:** stored in `system_settings` under `fuel.burn.default.t_per_nm` and `fuel.reserve.min.t`. Only the Administrator changes them.
- **Speed-adjusted formula:** burn rate × (vessel speed / 14 kn)². This is our own choice; the SRS has no formula. Distance × burn rate stays the default strategy.
- **No fuel (FR-77):** `requireFuelOnBoard` rejects a vessel with zero, negative or missing fuel.
- **Deferred:** the low-fuel alert went to row 11 and running dry during the simulation (FR-78) to row 13. `VoyageService` (row 10) calls the check after every route change (FR-36).

---

## Row 10: voyage service (`feature/voyage-service`, PR #12)

### Tables and columns
None.

### Changed signatures (catalog updated in `7b7087a`)

| Class | Phase 1 | Now |
|---|---|---|
| `VoyageService` | `+planVoyage(vesselId: int, originId: int, destinationId: int): Voyage` | `+planVoyage(vesselId: int, originPortId: int, destinationId: int, departureTime: LocalDateTime): Voyage`. FR-23 needs a departure time and planning from the current position (`originPortId` 0 = the vessel's current position). |
| `VoyageService` | `+divert(voyageId: int): Voyage` | `+divert(voyageId: int, portId: int, overrideReason: String): Voyage`. FR-28 lets the Dispatcher pick the port; FR-79 needs a reason for a port the fuel cannot reach. |
| `RoutingService` | `+calculateExit(vessel: Vessel): RouteResult` | `+calculateExit(vessel: Vessel, destination: Port): RouteResult` (the exit leg is followed by the route to the destination, FR-68) |

### New members (catalog updated in `7b7087a`)
- **`VoyageService`:**
  - `+editVoyage(voyageId, originPortId, destinationId, departureTime): Voyage` (FR-32).
  - `+start(voyageId): void`.
  - `+divertOptions(voyageId): List<DivertOption>` (FR-28).
  - `+onEvent(fleetEvent: FleetEvent): void`, because it now implements `FleetEventListener`.
- **`RoutingService`:**
  - `+calculate(origin: Port, destination: Port)` and `+calculate(from: GeoPoint, destination: Port)`.
  - `+calculateIgnoringZones(from: GeoPoint, destination: Port)` for overrides (FR-29).
  - `+CAUSE_BLOCKED` and `+CAUSE_NO_CONNECTION` (FR-75).
- **`AuditService`:** `+record(user, type, id, action, oldValue: String, newValue: String): void`.
- **`NoRouteAvailableException`:** `-reason: String` and `+getReason(): String`.
- **`Voyage`:** `-routeMessage: String`, transient and not stored: the last route message, for example why there is no route.
- **`updateProgress`** was marked "(row 13)" in the catalog; it was built and changed there.

### New classes
- **`DivertOption`** (record, `service.voyage`, in the catalog since `7b7087a`): `port`, `route`, `fuel`, `+selectableWithoutOverride()` (false if the fuel cannot reach the port, FR-79).
- **`AuditService`** was drawn in Phase 1 but planned for row 15. It was built here, because overrides must be audited (NFR-13). Row 15 now only adds audit hooks to the remaining services.

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `AuditService` | constants `MAX_ACTION_LENGTH = 40` and `MAX_VALUE_LENGTH = 60` (the `audit_log` column sizes; longer text is cut) |
| `VoyageService` | constant `MAX_NOTE_LENGTH = 255` (override reasons) |
| `RoutingService` | a second constructor that also takes the exit strategy (constructors are not drawn) |
| `Voyage` | getter and setter of `routeMessage` (not drawn) |

### Relationship arrows
- Added to the catalog in `7b7087a`:
  - `VoyageService -> PortRepository`, `-> UnitOfWork`, `-> FleetEventPublisher`.
  - `VoyageService -> FleetEventListener «implements»`, `VoyageService -> DivertOption «create»`.
  - `RoutingService -> PositionCheck`.
- In the code but not in the catalog: `VoyageService -> PositionCheck` (FR-71: no voyage for a vessel with an invalid position).

### Behaviour decisions
- **One transaction per action (NFR-07):** the voyage with its route, a voyage event, and where needed the vessel status and an audit entry are saved together. `VOYAGE_CHANGED` is published afterwards.
- **Who may do what (NFR-11):** every `VoyageService` action is for the Dispatcher.
- **Planning (FR-23, FR-24, FR-74):**
  - One active voyage per vessel, and no retired or invalid-position vessels (FR-71).
  - The origin and destination must differ.
  - The fuel check is stored with the voyage and repeated after every route change (FR-34 to FR-36).
- **No route (FR-26, FR-75):**
  - Saved as `NO_ROUTE` with no route drawn. The reason is kept in the transient `Voyage.routeMessage`, so the planner can offer Hold, Divert and Override.
  - The reason starts with the cause: blocked by an active restricted area, or no connection inside the navigable water.
- **Positions near the coast:** a position just outside the water but within the FR-14 tolerance is moved onto the water before routing.
- **Override (FR-29):**
  - The route ignores the restricted areas and the voyage is marked Overridden. The reason, user and time go into the voyage history and the audit log.
  - The override is refused with `NoRouteAvailableException` if even the navigable water alone has no connection.
  - A held voyage continues.
- **Divert (FR-28, FR-79):**
  - The options are every active port other than the destination (and, before the start, the origin) that can be reached without crossing an active area, nearest by route first.
  - A port the fuel cannot reach needs an override reason. The voyage is then also marked Overridden and the override is audited.
- **Cancel (FR-32, FR-76):** allowed for every unfinished voyage, not only planned ones, because FR-76 needs it before a vessel is retired.
- **Recalculation (FR-30):**
  - On `ZONE_CHANGED`, planned, in-transit and diverted voyages are recalculated.
  - Held voyages are left for the Dispatcher (FR-73). Overridden voyages keep the route the Dispatcher accepted.
  - A voyage that cannot be saved is logged and skipped, so the others are still updated.
- **Plan changes:**
  - `updateProgress` and FR-80 moved to row 13, which needs the simulated clock and a position time.
  - Row 15 was reworded, because `AuditService` was built here.
  - The FR-26 and FR-35 alerts went to row 11, listening to `VOYAGE_CHANGED`.

---

## Row 11: alerts and conflicts (`feature/alerts-conflicts`, PR #13)

### Tables and columns
None. Alert rules and their thresholds use the existing `alert_rules` table.

### Changed signatures (catalog updated in `8863b0d`)

| Class | Phase 1 | Now |
|---|---|---|
| `AlertService` | `+raise(alert: Alert): void` | `+raise(alert: Alert): Optional<Alert>`: empty if the rule is disabled or the same condition is still open (FR-40, FR-44) |
| `AlertService` | `+acknowledge(alertId: int, user: User): void` | `+acknowledge(alertId: int, expectedVersion: int, comment: String): void` |
| `AlertService` | `+resolve(alertId: int, user: User, note: String): void` | `+resolve(alertId: int, expectedVersion: int, comment: String): void` |

The `user` parameters were dropped: the service takes the logged-in user from `AuthService` (NFR-11). `expectedVersion` makes FR-83 work for alerts. FR-42 allows a comment on both actions.

### New members (catalog updated in `8863b0d`)
- **`AlertService`:**
  - `+AUTO_RESOLVED: String = "auto-resolved"`.
  - `+autoResolve(vessel: Vessel, noLongerHolds: Predicate<Alert>): List<Alert>` (FR-81).
  - `+listAlerts(type, severity, vesselId, status): List<Alert>` (FR-41).
  - `+listRules(): List<AlertRule>` and `+updateRule(type, enabled, severity, threshold: Double): void` (FR-40).
  - `+approachDistanceNm(): double`, `+reminderMinutes(): double`.
  - `+remindUnansweredHelpRequests(now: LocalDateTime): List<Alert>` (FR-82).
- **`ConflictDetectionService`:** `+onEvent(fleetEvent: FleetEvent): void`, because it now implements `FleetEventListener`.
- **`RestrictedArea`** (domain): `+distanceNmTo(point: GeoPoint): double`, for the approach check (FR-40).

### In the code but not yet in the catalog

| Class | Member |
|---|---|
| `AlertService` | constants `MAX_TEXT_LENGTH = 255` (comments), `DEFAULT_APPROACH_NM = 5.0`, `MAX_APPROACH_NM = 500.0`, `DEFAULT_REMINDER_MINUTES = 15.0`, `MAX_REMINDER_MINUTES = 1440.0`. The catalog names the defaults in its text, not as members. |

### Relationship arrows (catalog updated in `8863b0d`)
- `VoyageService -> ConflictDetectionService` is now marked «via VOYAGE_CHANGED events». `VoyageService` never calls it directly.
- Added: `AlertService -> SettingsRepository` (where the rules are read and saved), `-> AssistanceRequestRepository` (reminders), `-> UnitOfWork`.
- Added: `ConflictDetectionService -> VoyageRepository`, `-> VesselRepository`, `-> RoutingService`, `-> FleetEventListener «implements»`.

### Behaviour decisions
- **Raising (FR-40, FR-44):**
  - The alert rule decides whether the type is enabled and its severity.
  - A new alert is skipped while an alert of the same condition is not resolved. The same condition means the same type, vessel, voyage and area. Row 12 added the message for incident and help-request alerts, and row 13 added the severity.
  - Each new alert is announced with `ALERT_RAISED` (FR-43).
- **Default rules** when none is stored:
  - Critical for NO_ROUTE, VESSEL_IN_RESTRICTED_AREA and HELP_REQUEST_REMINDER; warning for the others.
  - An approach distance of 5 NM: our own choice, because the SRS gives none.
  - A reminder time of 15 minutes, from the SRS.
  - The distance and the time are the thresholds of those two rules.
- **Handling (FR-42, FR-83, NFR-13):**
  - Acknowledge and resolve are Dispatcher actions on the version the user saw. A stale copy gives `ConcurrentUpdateException`. Both are audited.
  - Comments go into `resolution_note` as "Acknowledged: …; Resolved: …".
- **Auto-resolve (FR-81):** the note is "auto-resolved", and the alert stays in the history.
- **Listing (FR-41):** most severe first, then newest. Without a status filter only active alerts (open or acknowledged) are listed; with Resolved, the history.
- **Who may do what (NFR-11):** Dispatchers list and handle alerts. Only the Administrator lists and changes rules. Raising, auto-resolving and reminders need only a login, because other services call them.
- **Conflict checks:**
  - Voyage checks:
    - No route, only while the router confirms there is still none (FR-26, FR-73).
    - Insufficient fuel, from the voyage's fuel check (FR-35).
    - A route crossing an active area, for example an overridden route. An exit leg does not count.
  - Vessel checks: inside an area is critical and replaces "approaching" (FR-67). Approaching means within the rule's distance (FR-40).
  - Each check raises what holds and auto-resolves the rest.
- **Events:**
  - `VOYAGE_CHANGED` checks that voyage and its vessel.
  - `VESSEL_MOVED` checks the vessel.
  - `ZONE_CHANGED` re-checks every voyage, including held ones, and every vessel (FR-21).
- **FR-73:** once a route is possible again, the no-route alert is resolved and the Dispatcher recalculates. Held voyages are not recalculated automatically (row 10).
- **Reminders (FR-82):**
  - A critical reminder is raised for a help request still open after the reminder time, at most one per vessel.
  - It is resolved once no such request is left.
- **Plan changes:**
  - Row 13 got the regular reminder check (FR-82).
  - Row 19 got the highlight of help requests created while no Dispatcher was logged in (FR-82).

---

## Row 12: incidents, help requests and chat (`feature/incidents-chat`, PR #14)

### Tables and columns
None.

### Changed signatures (catalog updated in `dcadb6e`)

| Class | Phase 1 | Now |
|---|---|---|
| `IncidentService` | `+requestAssistance(assistanceRequest: AssistanceRequest): void` | `+requestAssistance(request: AssistanceRequest): AssistanceRequest` (the caller needs the saved record) |
| `IncidentService` | `+assign(requestId: int, dispatcherId: int): void` | `+assign(requestId: int, expectedVersion: int, dispatcherId: int): AssistanceRequest` |
| `IncidentService` | `+respond(id: int, text: String, user: User): void` | `+respondToIncident(incidentId: int, expectedVersion: int, text: String): Incident` and `+respondToRequest(requestId: int, expectedVersion: int, text: String): AssistanceRequest` (one `id` could not tell an incident from a request) |
| `IncidentService` | `+updateStatus(id: int, status: IncidentStatus, user: User): void` | `+updateIncidentStatus(incidentId: int, expectedVersion: int, status: IncidentStatus): Incident` and `+updateRequestStatus(requestId: int, expectedVersion: int, status: IncidentStatus): AssistanceRequest` |
| `IncidentService` | `+reportIncident(incident: Incident): Incident` | Same signature; only type, severity and description of the draft are used |
| `ChatService` | `+send(vesselId: int, sender: User, body: String, contextId: Integer): ChatMessage` | `+send(vesselId: int, body: String, incidentId: Integer, requestId: Integer): ChatMessage` (the sender is always the logged-in user; one `contextId` could not tell an incident from a request) |

The `user` parameters were dropped: the services take the logged-in user from `AuthService`, so nobody can act in someone else's name (NFR-11). The `expectedVersion` parameters make FR-83 work for incidents and help requests: a stale copy gives `ConcurrentUpdateException`.

### New members (catalog updated in `dcadb6e`)
- **`IncidentService`:**
  - `+listIncidents(status: IncidentStatus, severity: IncidentSeverity, vesselId: Integer): List<Incident>`
  - `+listRequests(status: IncidentStatus, vesselId: Integer): List<AssistanceRequest>` (FR-49)
  - `+myIncidents(): List<Incident>`, `+myRequests(): List<AssistanceRequest>` (FR-51)
  - `+MAX_TEXT_LENGTH = 2000`
- **`ChatService`:** `+MAX_MESSAGE_LENGTH = 2000`.
- **`IncidentRepository`:** `+findByVessel(vesselId: int): List<Incident>` (`c69db01`).

### New classes (not in the catalog)
- `Texts` (package-private, `service.alert`): the shared required-text check (NFR-09).

### Relationship arrows (catalog updated in `dcadb6e`)
- Added: `IncidentService -> VesselRepository`, `-> VoyageRepository`, `-> UserRepository`, `-> UnitOfWork`.
- Added: `ChatService -> VesselRepository`, `-> IncidentRepository`, `-> AssistanceRequestRepository`.

### Behaviour decisions
- **Reports come from the account:** the vessel of a report is taken from the operator's account, never from the input. The position, time and active voyage are added automatically (FR-45). An operator without a vessel, or with a retired one, gets a clear message (FR-85).
- **One transaction (NFR-07):** a new incident or help request is saved together with its alert.
- **One alert per record (FR-47 together with FR-44):** for INCIDENT and HELP_REQUEST alerts the message, which names the record number, is part of the "same condition", so a second incident is not hidden by the first one's open alert (`1c5027c`, in `AlertService`).
- **Responding:** a response on an Open record moves it to Acknowledged, so the FR-82 reminder stops for answered requests.
- **Status changes:** any status can be set except on a Resolved record, and setting the same status again is rejected. Resolving a record auto-resolves its alert (FR-81). Every status change is written to the audit log with old status, new status, user and time (FR-52).
- **`assign`:** built as drawn in the catalog, although no SRS row asks for it; it requires an active Dispatcher.
- **Vessel status:** a help request does not set the vessel to `UNDER_ASSISTANCE`, because no SRS row asks for it. The "help requested" map colour (FR-54) comes from open requests.
- **Events:**
  - `FleetEventType.INCIDENT_REPORTED` carries either an `Incident` or an `AssistanceRequest`; the Javadoc was updated (`d675382`).
  - `CHAT_MESSAGE` carries the `ChatMessage`.
- **Chat access:** a Dispatcher may use any vessel's chat, an operator only the assigned vessel's. Administrators have no chat. A message belongs to at most one incident or help request of the same vessel.
- **Known limitation, fixed in row 13:** the alert's own event was published before the incident's transaction committed.

---

## Row 13: simulated clock (`feature/simulation-clock`, PR #15)

### Tables and columns (migration M002)

| Table | Column | Phase 1 | Now |
|---|---|---|---|
| `vessels` | `position_updated_at` | (none) | `DATETIME NULL`: when the position last changed; FR-80 compares a progress update with it (`def4fdd`) |

### Changed signatures (catalog updated in `8fe1946`)

| Class | Phase 1 | Now |
|---|---|---|
| `VoyageService` | `+updateProgress(voyageId: int, percent: double): void` | `+updateProgress(position: GeoPoint, speedKnots: double, fuelT: double, status: VoyageStatus, confirmed: boolean): Vessel`. The old one could not express FR-58 (position, speed, fuel, status) or the FR-80 confirmation. It acts on the operator's own vessel; the status may be In Transit, Held or null. |
| `SimulationService` | `-tickSeconds: int`, `-running: boolean`, `start`, `stop`, `tick`, `resume`, `setSpeed` | Constants `TICK_SECONDS = 1`, `DEFAULT_SPEED = 600`, `MIN_SPEED = 1`, `MAX_SPEED = 3600`, `HEARTBEAT_SECONDS = 30`; `-speed: double`, `-running: boolean`; the same five methods, with `stop()` now shutting the clock's executor down |

### New members (catalog updated in `8fe1946`, unless noted)
- **`SimulationService`:**
  - Constructors with a `Clock`, and with a `Clock` and a `Supplier<ScheduledExecutorService>`.
  - `+getSpeed(): double`, `+isRunning(): boolean`.
  - `+startHeartbeat(): void`, `+shutdownHeartbeat(): void`, `+checkReminders(): void`.
- **`VoyageService`:**
  - `+completeArrival(voyageId: int): Voyage` and `+holdOutOfFuel(voyageId: int): Voyage`, for the clock; they need only a login.
  - A constructor overload that takes a `Clock`. Not in the catalog; constructors are not drawn there.
- **`AlertService`:** `+raiseCritical(alert: Alert): Optional<Alert>`.
- **`Vessel`:**
  - `-positionUpdatedAt: LocalDateTime`, `+moveTo(target: GeoPoint, at: LocalDateTime): void`.
  - Its getter and setter, which are not drawn.
- **`UnitOfWork`:** now has its own catalog section, with `+inTransaction(work: Supplier<T>): T` (from row 6) and the new `+afterCommit(action: Runnable): void`.
- **`ConflictDetectionService`:** `+OUT_OF_FUEL_PREFIX: String = "Out of fuel: "`.

### New classes
- **`ConfirmationRequiredException`** (`exception`, in the catalog): `-distanceNm`, `-limitNm`, `+getDistanceNm()`, `+getLimitNm()`; thrown by `updateProgress` for an implausible jump (FR-80).
- **`RouteProgress`** (package-private, `service.voyage`, in the catalog): `~advance(...)` returns a `Step` record with position, heading, distance, path, remaining route and arrival; `~bearing(...)`.
- **Test support only:** `FakeUnitOfWork` and `MutableClock`.

### Relationship arrows (catalog updated in `8fe1946`)
- `SimulationService -> VesselService` became `SimulationService -> VesselRepository`; the clock saves vessels directly.
- Added: `SimulationService -> VoyageRepository`, `-> FuelService`, `-> AlertService`, `-> UnitOfWork`.
- `SimulationService -> ConflictDetectionService` is now marked "via VESSEL_MOVED events". The clock never calls it directly; `ConflictDetectionService` listens to the events.

### Behaviour decisions
- **One transaction per vessel within a tick:** a version conflict skips only that vessel for that beat and the others still move (FR-83). A vessel's events go through `FleetEventPublisher` only after its own commit.
- **Events after commit:** `UnitOfWork.afterCommit` runs an action after the outermost transaction commits and drops it on rollback. `AlertService` now announces alerts through it, which fixes the row 12 limitation.
- **Who moves (FR-70):**
  - Only a voyage In Transit or Diverted, with a route, whose vessel is On Voyage and has a speed above zero.
  - A held voyage never moves, even if its vessel still shows On Voyage.
  - Planned or route-less voyages, and retired, invalid or assisted vessels, do not move.
- **Movement and fuel (FR-57):**
  - A vessel advances by speed × simulated step, the heading follows the leg, and positions move on straight lines in latitude and longitude.
  - Fuel per step is the fuel strategy's estimate for the path sailed (distance × burn rate by default).
- **Arrival (FR-59):** the voyage becomes Completed and the vessel Idle.
- **Low fuel during the voyage:** too little fuel for the rest of the route plus the reserve raises a low-fuel warning through `AlertService`. The voyage's fuel check is saved only when its result flips.
- **Running dry (FR-78):** the vessel stops where the fuel ran out, its voyage is held and a critical out-of-fuel alert is raised with `raiseCritical`. The "enough fuel again" auto-resolve never resolves that alert while the fuel on board is zero.
- **Severity in the "same condition" (FR-44):** an alert's severity is now part of it, so an open warning cannot hide a critical alert of the same type.
- **Progress updates (FR-58, FR-80):**
  - Rejected for a vessel without an active voyage, and for a position outside the water (FR-71).
  - A jump farther than the vessel's speed allows since `position_updated_at` throws `ConfirmationRequiredException` until it is sent again confirmed. Without a previous time there is no check.
  - Held holds the voyage. In Transit continues a held voyage only if it had started and has a route.
- **The clock acts as the system:** `completeArrival` and `holdOutOfFuel` need only a login, and the logged-in user is recorded. The clock does nothing while nobody is logged in.
- **Clock control (FR-57, FR-87):**
  - The clock starts paused and runs on its own `ScheduledExecutorService`, never the Swing thread.
  - The Dispatcher starts, stops, resumes and sets the speed: 1 to 3600 times real time, default 600 (FR-57 lists no fixed speeds).
  - `stop()` shuts the executor down: shutdown, wait up to 5 s, then shutdownNow. A failing beat is logged and does not cancel the next ones.
- **Reminder heartbeat (FR-82):** a separate heartbeat checks for unanswered help requests every 30 s, also while the clock is stopped. Its start-up wiring is pending in row 16.
- **Plan changes:**
  - FR-66 (list the vessels inside an area and confirm) was given to row 18.
  - The start-up wiring was added to row 16: subscribe `VoyageService` and `ConflictDetectionService`, start the heartbeat, and stop the clock and heartbeat on exit.

---

## Row 14: reports and settings snapshots (`feature/reports-snapshots`, PR #17)

### Tables and columns
None. `reports`, `settings_snapshots`, `system_settings` and `alert_rules` already had everything this row needs. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in `ba710a1`)

| Class | Phase 1 | Now |
|---|---|---|
| `SettingsService` | `+restoreSnapshot(snapshotId: int): void` | `+restoreSnapshot(snapshotId: int, confirmed: boolean): void`. FR-64 asks for a confirmation; the service refuses with a `ValidationException` (field `confirmed`) until it is called with `true`, and only after the snapshot passed every check. |
| `ReportService` | `+generate(type: String, parameters: Map): Report` | The map is `Map<String, String>`: `voyageId`, or `from` and `to` as `yyyy-MM-dd`. The other two Phase 1 methods are unchanged. |

### New members (catalog updated in `ba710a1`)
- **`ReportService`:**
  - Constants `TYPE_VOYAGE = "VOYAGE"`, `TYPE_PERIOD = "PERIOD"`, `PARAM_VOYAGE_ID`, `PARAM_FROM`, `PARAM_TO`.
  - `+listReports(): List<Report>` (newest first), `+open(report: Report): ReportData`, `+exportReport(report: Report, file: Path): void`, `+importReport(file: Path): ReportData`.
- **`SettingsService`:**
  - Constants `MAX_NAME_LENGTH = 100` and `MAX_VALUE_LENGTH = 255`.
  - `+listSnapshots(): List<SettingsSnapshot>` (newest first), `+exportSnapshot(snapshotId: int, file: Path): void`, `+restoreFromFile(file: Path, confirmed: boolean): void`.
- **`AlertService`:** `+checkThreshold(type: AlertType, threshold: Double): Double` was private and is now `public static`, so a restored snapshot uses the same ranges as a new rule.

### New classes (catalog updated in `ba710a1`, except the test support classes)

| Class | Package | Purpose |
|---|---|---|
| `ReportData` (with nested `VoyageSection`) | `domain.model` | What is serialized for a report: title, parameters, author name, a message, and one section per voyage (vessel, route as `[lat, lng]` pairs, distance, fuel, alert lines, incident lines). Fixed `serialVersionUID = 1L` on both classes. |
| `SettingsData` (with nested `RuleEntry`) | `domain.model` | What is serialized for a snapshot: the settings map and the alert rules. Alert type and severity are kept as text, so a bad name is rejected by the FR-89 check and not by the reader. Fixed `serialVersionUID = 1L` on both classes. |
| `SerialCodec` (package-private) | `service.admin` | Writes and reads these objects as bytes and files. Reading only allows the expected class and basic `java.*` types (an `ObjectInputFilter`), because files come from outside. |
| `JdbcUnitOfWork` | `repository.jdbc` | `UnitOfWork` for the JDBC repositories, built on `DatabaseManager.begin/commit/rollback`. |
| Test support only | `src/test` | `ListRepository`, `FakeReportRepository`, `FakeVoyageRepository`, `FakeAlertRepository`, `FakeIncidentRepository`, `FakeSettingsRepository`. |

### Relationship arrows (catalog updated in `ba710a1`)
- Kept: `ReportService -> ReportRepository`, `SettingsService -> SettingsRepository`, `Report -> Serializable`, `SettingsSnapshot -> Serializable`. The two entities are still serializable with a fixed UID, but the bytes in `payload` are a `ReportData` or `SettingsData`, not the entity.
- Added: `ReportService -> VoyageRepository`, `-> AlertRepository`, `-> IncidentRepository`, `-> AuthService`, `-> SerialCodec`.
- Added: `SettingsService -> ReportRepository` (snapshots are stored there, as in Phase 1 `JdbcReportRepository.saveSnapshot`), `-> UnitOfWork`, `-> AuthService`, `-> SerialCodec`, and `-> AlertService`, `PositionCheck`, `FuelService`, `VesselService` for the ranges.
- Added: `ReportData -> Serializable`, `SettingsData -> Serializable`, `JdbcUnitOfWork -> UnitOfWork`, `JdbcUnitOfWork -> DatabaseManager`.

### Behaviour decisions
- **Permissions (NFR-11):**
  - Reports (generate, save, list, open, export, import): Dispatcher and Administrator only (FR-61).
  - A Vessel Operator gets no access to generated reports. FR-51 ("view their own reports") is about the incident and help-request reports of FR-45 and FR-46, which `IncidentService` already serves.
  - Snapshots (save, list, export, restore): Administrator only (FR-63, FR-64). Any logged-in user may read one setting with `getSetting`.
- **Report types:** a voyage report takes a voyage id. A period report takes the voyages whose departure time falls on a day from `from` to `to`, both days included; voyages without a departure time are not in any period. A start after the end is rejected with "The start date must not be after the end date."
- **No data (FR-88):** a valid period with no voyages is not an error. It returns, and can save, a report whose message says "There is no data: no voyage departed from ... to ...", with `noData` set.
- **Storing and files (FR-62, FR-63):** `reports.payload` and `settings_snapshots.payload` hold the serialized `ReportData` or `SettingsData`. An export file is exactly those bytes. Opening a report file only displays it and does not store it; restoring a snapshot from a file applies it and does not add it to the database.
- **Bad files (FR-65, NFR-24, NFR-28):** a damaged file, a file of another kind and a file with another `serialVersionUID` each give one `FleetOpsException` message ("...cannot be opened because it is damaged or is not a FleetOps ... file" or "...was made by an incompatible version of FleetOps..."), always ending "Nothing was changed". Details go to the log, never to the user. The check happens before anything is written.
- **Why `ReportData` and not a record:** the serialVersionUID match is not applied to records, which would defeat NFR-24.
- **Restore (FR-64, FR-89):**
  - The snapshot is read, then every value is checked, then the confirmation is required, then it is applied. Nothing is written before all three.
  - Allowed settings: `position.tolerance.nm` 0 to 10, `fuel.burn.default.t_per_nm` above 0 up to 9999.9999, `fuel.reserve.min.t` 0 to 99,999,999.99. Any other setting name is rejected. Rules use the `AlertService` threshold ranges; a repeated alert type, an unknown type or an unknown severity is rejected.
  - All problems are listed together (the first 10, then "and N more"), followed by "The current settings were not changed."
  - Settings and rules that are not in the snapshot are kept; nothing is deleted. A threshold on an alert type that has none is dropped.
  - The writes run in one transaction through `UnitOfWork`; a failure part-way undoes all of them.
- **Why `JdbcUnitOfWork`:** `HibernateUnitOfWork` only opens a Hibernate transaction, which the JDBC settings and report repositories do not join. Without `JdbcUnitOfWork` a restore through the existing `UnitOfWork` would not have been all-or-nothing. Wiring note for row 16: give `SettingsService` a `JdbcUnitOfWork` built on the same `DatabaseManager` as the JDBC repositories.
- **Background work (NFR-03):** the services are synchronous; the UI must call them from a `SwingWorker`.
- **Not in this row:** audit-log entries for snapshots and restores (row 15), and all screens.

---

## Row 15: audit hooks (`feature/audit-log`, PR #18)

### Tables and columns (migration M003)

| Table | Column | Phase 1 | Now |
|---|---|---|---|
| `audit_log` | `entity_type` | `ENUM('USER','ALERT','INCIDENT','ASSISTANCE_REQUEST','VOYAGE','RESTRICTED_AREA')` | the same values plus `'SETTINGS_SNAPSHOT'` |

Why: a snapshot restore needs its own kind of audit record. Commit `41f8060` (enum, `schema.sql`, `docs/DATABASE_SCHEMA.md`, `docs/DB_MIGRATIONS.md`). The `ALTER TABLE` is in `docs/DB_MIGRATIONS.md` (M003); it lists all seven values. **It is not applied on the local database yet**: the user runs it in Workbench, and until then a snapshot restore on that database fails when it writes its audit entry (and is rolled back).

### Changed signatures (catalog updated in `8f57da9`)

| Class | Before | Now |
|---|---|---|
| `UserService` | `UserService(users, hasher, auth)` | `UserService(users, hasher, auth, audit: AuditService, work: UnitOfWork)`: the account change and its audit entry are saved in one transaction (NFR-07) |
| `SettingsService` | `SettingsService(settings, snapshots, work, auth)` | `SettingsService(settings, snapshots, work, auth, audit: AuditService)` |

### New members and classes (catalog updated in `8f57da9`)
- **`AuditEntityType.SETTINGS_SNAPSHOT`**
- **`SettingsService`:** constants `ACTION_RESTORE = "RESTORE"`, `ACTION_RESTORE_FILE = "RESTORE_FILE"` and `FILE_SNAPSHOT_ID = 0`.
- **`JdbcAuditLogRepository`** (`repository.jdbc`): `AuditLogRepository` on `DatabaseManager`, so that an audit entry can join a JDBC transaction. It is append-only: `save` of a saved entry throws `IllegalArgumentException`, `delete` throws `UnsupportedOperationException`.
- Test support only: `AuditIntegrationTest`, `UserServiceAuditTest`, `SettingsServiceAuditTest`.

### Relationship arrows (catalog updated in `8f57da9`)
- Added: `UserService -> AuthService`, `UserService -> UnitOfWork` (the `UserService -> AuditService` arrow was already in Phase 1), `SettingsService -> AuditService`, `JdbcAuditLogRepository -> AuditLogRepository`, `JdbcAuditLogRepository -> DatabaseManager`.

### Audit coverage review (NFR-13, FR-52)

NFR-13 says: "Overrides, alert actions, incident status changes and account changes shall be recorded with the user and the time in the audit log." FR-52 asks for the status history of incidents and help requests (old status, new status, user and time). NFR-13 does **not** list Administrator configuration changes, so `AlertService.updateRule` was left without a hook.

| Service and action | Audited | Entity type and action |
|---|---|---|
| `VoyageService` overrides (`overrideRoute`, and a `divert` to a port the fuel cannot reach, which needs a reason) | yes (row 10) | `VOYAGE`, `OVERRIDE` |
| `AlertService.acknowledge`, `resolve` | yes (row 11) | `ALERT`, `ACKNOWLEDGE`, `RESOLVE` |
| `IncidentService` incident and help request status changes, including a response that acknowledges (FR-52) | yes (row 12) | `INCIDENT` / `ASSISTANCE_REQUEST`, `STATUS` with old and new status |
| `UserService` create, update, change role, deactivate, activate | **yes (this row)** | `USER`, `CREATE`, `UPDATE`, `ROLE_CHANGE`, `DEACTIVATE`, `ACTIVATE` |
| `SettingsService` restore from the database or a file | **yes (this row)** | `SETTINGS_SNAPSHOT`, `RESTORE`, `RESTORE_FILE` |
| `SettingsService` save and export of a snapshot | no: they do not change the live settings | |
| `AlertService.updateRule`, `RestrictedAreaService`, `VesselService`, `PortService`, `ImportService` | no: not in NFR-13 (decision of the user) | |
| `AlertService.autoResolve`, `AuthService` lockouts | no: no acting user, and `audit_log.user_id` is `NOT NULL` | |
| Voyage and vessel status changes (start, hold, cancel, arrival, ...) | not in the audit log: voyage changes are in `voyage_events`; NFR-13 does not list them | |

### Behaviour decisions
- **Account changes:** `CREATE` stores the new role as the new value. `UPDATE` stores "user name (full name)" before and after, and only when one of them changed. `ROLE_CHANGE` stores the old and new role. `DEACTIVATE` and `ACTIVATE` store `ACTIVE` and `INACTIVE`. A password, plain or hashed, is never written to the log (tested).
- **Nothing is logged for a change that did not happen:** a refused change (permission, validation, last Administrator, own account), a change that sets the value it already has, and a conflicting save (FR-83) write no entry.
- **Restores:** a restore of a stored snapshot uses the snapshot id and the snapshot name as the new value. A restore from a file has no stored snapshot, so it uses id 0 and the name inside the file. An unconfirmed, rejected (FR-89), damaged (FR-65) or refused restore changes nothing and logs nothing.
- **One transaction (NFR-07):** the audit entry is written inside the same transaction as the change. If the entry cannot be written, the change is undone (tested on the real repositories for both account changes and restores).
- **Why `JdbcAuditLogRepository`:** `SettingsService` restores through `JdbcUnitOfWork`, which the Hibernate audit repository does not join. A second `AuditService`, built on the JDBC repository, is given to `SettingsService`. Entries written through JDBC are read back by `AuditService.history` through Hibernate (tested).
- **Wiring note for row 16:** build `UserService` with `HibernateUnitOfWork` and an `AuditService` on `HibernateAuditLogRepository`. Build `SettingsService` with `JdbcUnitOfWork` and an `AuditService` on `JdbcAuditLogRepository`, both on the same `DatabaseManager` as the JDBC settings and report repositories. The two `AuditService` instances may share one `AuthService`.
- **Row 14 note closed:** row 14 listed "audit-log entries for snapshots and restores (row 15)" as not done; they are done here.
- **Catalog drift found and fixed:** the `UserService` entry of the catalog still showed the Phase 1 members (`createUser(user)` and three methods). The code has had `createUser(user, password)`, `updateUser` and `listUsers` since the account row; the catalog now shows them. They were not recorded in this file before.

---

## Row 16: UI shell and login (`feature/ui-shell-login`, PR #19)

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row)

| Class | Phase 1 | Now |
|---|---|---|
| `LoginFrame` | fields only, `+onLogin()` | `+LoginFrame(auth: AuthService, onLoggedIn: Consumer<User>)`, `+MINIMUM_SIZE`; `onLogin()` is unchanged |
| `MainFrame` | `-currentUser`, `+showRoleView(role)`, `+onLogout()` | adds `-views: RoleViews`, `+MainFrame(user: User, views: RoleViews, onLogout: Runnable)` and `+MINIMUM_SIZE` |
| `Main` | printed a start-up message | builds `AppContext`, runs the first-start check, opens the login window (see "Start-up flow") |

### New classes

| Class | Package | In the catalog | Purpose |
|---|---|---|---|
| `AppContext` | `com.fleetops` | yes | Composition root: builds and wires all repositories and services, subscribes the listeners, starts the heartbeat, shuts down on exit. |
| `AdminBootstrap` | `service.auth` | yes | Creates the first Administrator on an empty system. |
| `FirstAdministratorDialog` | `ui.frame` | yes | The "Create first administrator" dialog. |
| `RoleViews` (interface) | `ui.frame` | yes | Which screen each role gets in `MainFrame`; `placeholders()` until rows 18 to 20. |
| `StartupWindow` | `ui.frame` | no | Small window shown while the application connects to the database (see "Start-up flow"). |
| `RoleHomePanel`, `RoleLabels` | `ui.common` | no | The welcome page of a role and the words used for a role (FR-02). |
| `Theme`, `LogoBadge` | `ui.common` | no | Nimbus colours and fonts from the mockups; the anchor logo drawn with Java2D, so no image file is needed (NFR-04, NFR-26). |
| `ErrorMessages`, `ErrorDialogs` | `ui.common` | no | Turn an exception into plain text; log it and show it (NFR-06, NFR-28). |
| `Background` | `ui.common` | no | Runs a service call in a `SwingWorker` and hands the result back on the Swing thread (NFR-03). |
| `WrappedLabel`, `FixedWidthPanel`, `Html` | `ui.common` | no | A label that wraps plain text without cutting it off; a fixed-width row for forms; HTML escaping for them. |
| `AccountRules` (package-private) | `service.auth` | no | The user name and password rules of `UserService`, moved out unchanged so `AdminBootstrap` uses the same ones. |

### Relationship arrows (catalog updated in this row)
- Added: `MainFrame -> RoleViews`, `FirstAdministratorDialog -> AdminBootstrap`, `AdminBootstrap -> UserRepository`, `-> PasswordHasher`, `-> AuditService`, `-> UnitOfWork`, `AppContext -> ` every service, repository and unit of work, `AppContext -> FleetEventPublisher`, and the subscriptions and heartbeat of `AppContext`.
- Changed: `MainFrame -> LoginFrame` is now "via the onLogout callback in Main". `MainFrame` does not know the login window; `Main` opens it. The arrows `MainFrame -> AdminPanel`, `-> DispatcherDashboard` and `-> OperatorConsole` are realised through `RoleViews`, as those screens are built in rows 18 to 20.

### Wiring (`AppContext`)
- **One database, two ways in.** One `DatabaseManager` is created from `config.properties`. Hibernate is built on its data source with `HibernateUtil.build`. The JDBC repositories and `JdbcUnitOfWork` share that one `DatabaseManager`, so they join the same JDBC transaction.
- **`UserService`** gets `HibernateUnitOfWork` and an `AuditService` on `HibernateAuditLogRepository`.
- **`SettingsService`** gets `JdbcUnitOfWork` and an `AuditService` on `JdbcAuditLogRepository`. Both `AuditService` instances share one `AuthService`.
- **Events:** `VoyageService` (zone changes) and `ConflictDetectionService` (voyage, vessel and zone events) are subscribed to the one `FleetEventPublisher` that all services publish to.
- **Clock and heartbeat (FR-87):** the simulated clock is paused at start-up. `AppContext.start()` starts only the reminder heartbeat (FR-82). Vessels, voyages and alerts live in the database only, so there is nothing to restore in memory.
- **Test support:** a constructor that takes the publisher, so a test can see who subscribes. `AppContextTest` runs the wiring on H2.

### Start-up flow (`Main`)
1. Logging is configured. Uncaught exceptions are logged and shown as the standard plain message in a dialog (NFR-28).
2. The theme is installed and the **start-up window** opens. `AppContext.create()` runs in a `SwingWorker`, because connecting to MySQL can take seconds (NFR-03).
3. If the system has no account, **`FirstAdministratorDialog`** opens. Cancelling ends the program.
4. The heartbeat starts and the login window opens. On login the main window opens for the user's role; closing the main or login window ends the program after the clock and heartbeat have been stopped.
5. A start-up failure (missing or incomplete `config.properties`, MySQL not running) shows one plain dialog and ends the program with the details in `logs/fleetops.log`.

**Why a start-up window:** Java ends a program when no window is open and the Swing thread is idle. The first version of `Main` had no window while the database connection was built in the background, so the program exited a second after Hibernate started. This was found by running it against the local MySQL database.

### Behaviour decisions
- **First Administrator (FR-03):**
  - Asked on the first start, when there is no account at all. The person chooses user name, password and its confirmation. **There is no default password anywhere in the source**, and nothing is printed or logged.
  - The rules are those of `UserService` through `AccountRules`: a user name is required and has at most 50 characters, a password must not be empty or blank. The SRS has no stronger password rule. If one is wanted later, it changes in one place, `AccountRules.requirePassword`.
  - The two passwords must be the same. The password is stored only as a PBKDF2 salted hash (NFR-10).
  - The account (role Administrator, full name "Administrator") and its audit entry (`USER`, `CREATE`) are saved in one transaction (NFR-07). The new Administrator is the user of that entry, because `audit_log.user_id` is `NOT NULL` and nobody else exists yet. The password is never written to the log.
  - If an account exists when the form is submitted (for example another instance created one first), nothing is created.
  - The SRS has no "change password" feature, so the first password stays until one is added.
- **Login (FR-01):** the call runs in the background and the fields are locked meanwhile. Messages are the exception texts of `AuthService`: unknown user and wrong password give the same text, a blocked account says "Please try again in N minutes." (NFR-27), and a deactivated account is only reported after the right password. The password field is emptied after a failure.
- **Role routing (FR-02):** `MainFrame` asks `RoleViews` for the screen of the user's role and puts "Administrator Console", "Dispatcher Console" or "Vessel Operator Console" in the window title. Until rows 18 to 20 each role sees a welcome page with what the role can do. The services still enforce the permissions (NFR-11).
- **Logout (FR-06):** back to a new login window. A Dispatcher's running clock is **paused first**, because only a Dispatcher may pause it and a clock that keeps running with nobody logged in would be confusing (it does nothing without a login). This is our own decision; the SRS does not say. The pause can take a few seconds while a beat finishes, so it runs in the background.
- **Exit:** `AppContext.close()` pauses a Dispatcher's running clock, stops the heartbeat and closes the session factory, off the Swing thread. It is idempotent and also runs as a JVM shutdown hook. A problem in one step is logged and does not stop the others.
- **Errors (NFR-06, NFR-08, NFR-28):** a `FleetOpsException` shows its own message. A lost database connection shows "FleetOps cannot reach the database. Check that MySQL is running, then try again. Data that was already saved is not lost." Anything else is logged with its stack trace and shown as "An unexpected error occurred. The details were saved in the log file." The log line carries the user name (`AppLogging.setCurrentUser` on login and logout).
- **Background work (NFR-03):** every service call of this row (create context, first-start check, first administrator, login, logout, exit) runs through `Background` or a `SwingWorker`.
- **Look and feel (NFR-04):** Nimbus with the colours of the mockups, no new dependency. Two things were learnt from screenshots: the Nimbus colour keys must be set before the look and feel is created, and the font must be set as Nimbus's `defaultFont`; and Swing reads CSS `px` in HTML labels as points, so a label with an HTML width is laid out wider than the label and the text is cut off. `WrappedLabel` computes the wrapped height itself instead.
- **Window sizes:** the login window is at least 560 x 680, the first-administrator dialog at least 480 x 520 and the main window at least 1024 x 680 (it opens at 1280 x 800, or the screen size if that is smaller).

### Differences from the mockups (the SRS wins)

| Mockup | Code | Why |
|---|---|---|
| Login error "Invalid username or password. 2 attempts remaining." | The message without the attempts. A blocked account shows the minutes to wait. | `AuthService` deliberately gives one text for an unknown user and a wrong password, so that user names cannot be probed. NFR-27 only asks for the 5-attempt, 5-minute block. |
| "Database: connected" footer | None | The SRS has no indicator. NFR-08 only asks for a clear message when the connection is lost, which `ErrorMessages` gives. |
| Status bar with the simulation clock and "Restricted areas active" | None in the shell | The clock display belongs to the Dispatcher screen (FR-57, row 19). The area count is not in the SRS. |
| Role tabs (Users, Fleet, Ports, ... / Dashboard, Voyages, ... / My Vessel, ...) | A welcome page per role | The tabs come with the real screens in rows 18 to 20. |
| Signed-in text in the tab bar | In the header next to Log out | The tab bar does not exist yet; FR-06 needs a Log out button. |
| "Illustrative mockup - sample data" label, and the role sentence under the login button | Not shown. The note about the 5-minute block is kept. | Mockup decoration. |
| Anchor icon | Drawn with Java2D (`LogoBadge`) | No image file or font needed (NFR-26). |

### Not in this row
- **FR-85** (message for a Vessel Operator without a vessel, or with a retired one) goes with the operator screen in row 20. `VesselService.vesselOfOperator` already exists.
- The simulation clock display goes with row 19.
- There are no screens to test the other roles' permissions in the UI yet. Dispatcher and operator accounts have to be created by hand until the user screen of row 18 exists (see the PR description).
- UI tests of the windows are skipped on a machine without a display (headless).

---

## Row 17: live map (`feature/ui-live-map`, PR #20)

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row)

| Class | Phase 1 | Now |
|---|---|---|
| `LiveMapPanel` | `-vessels: List<Vessel>`, `-zones: List<RestrictedArea>`, `-routes: List<Voyage>` | `-snapshot: MapSnapshot`, `-viewport: MapViewport`, `-mode: MapMode`, `-listeners: List<MapListener>`; constructor `LiveMapPanel(source: MapDataSource, publisher: FleetEventPublisher)`; methods for modes, listeners, refresh, fit to water, the drawn polygon and the picked point. `paintComponent`, `toGeoPoint` and `onEvent` are kept as drawn. |
| `AppContext` | (row 16) | adds `+map(): MapService` |

### New classes

| Class | Package | In the catalog | Purpose |
|---|---|---|---|
| `MapService` | `service.fleet` | yes | Read-only: collects the map data for the current user, filters it by role (FR-60) and decides each vessel's colour state (FR-54, FR-67). |
| `MapSnapshot` (record with nested records and `VesselState`) | `service.fleet` | yes | Immutable values the map draws, so the UI never sees an entity, a repository or Hibernate. |
| `MapViewport` | `ui.map` | yes | Projection, pan, zoom, fit, scale bar length and grid spacing (no Swing, unit-tested). |
| `MapHitTester` | `ui.map` | yes | Point in polygon, nearest vessel or port to a click, area under the mouse (no Swing, unit-tested). |
| `LabelLayout` | `ui.map` | yes | Which names are shown at the current zoom without overlapping (no Swing, unit-tested). |
| `MapSnapshotDiff` | `ui.map` | yes | What changed between two snapshots, for partial repaints (no Swing, unit-tested). |
| `MapLabel`, `MapLabels` | `ui.map` | yes | A bundled place name; reading `map/labels.json` from the class path. |
| `MapMode`, `MapListener`, `MapDataSource` | `ui.map` | yes | The small interfaces rows 18 to 20 use to embed the map. |
| `MapPainter` (package-private) | `ui.map` | no | The Java2D drawing of every layer; holds no state. |
| `MapStyle` | `ui.map` | no | Colours, strokes and the legend entries. |
| `MapFormat` | `ui.map` | no | Texts on the map: positions, distances, speed, heading, fuel, status words (unit-tested). |

New resource: `src/main/resources/map/labels.json` (7 countries, 2 seas, 1 strait, as `[lat, lng]`).

### Relationship arrows (catalog updated in this row)
- Added: `LiveMapPanel -> MapDataSource`, `-> FleetEventPublisher` «subscribes while shown», `-> MapViewport`, `-> MapListener` «notifies», `-> MapHitTester`, `-> LabelLayout`, `-> MapSnapshotDiff`, `-> MapLabels` «use», `-> MapSnapshot` «draws»; `MapService -> VesselRepository`, `-> PortRepository`, `-> RestrictedAreaRepository`, `-> VoyageRepository`, `-> AlertRepository`, `-> AssistanceRequestRepository`, `-> AuthService`, `-> MapSnapshot` «create»; `MapLabels -> MapLabel` «create»; `AppContext -> MapService` «create»; `AdminPanel -> LiveMapPanel` «from row 18».
- Kept: `DispatcherDashboard -> LiveMapPanel` and `OperatorConsole -> LiveMapPanel` (rows 19 and 20 embed the panel).

### Behaviour decisions
- **Why a new service.** No existing service could feed the map for every role: no service lists voyages, and alerts and help requests can only be listed by a Dispatcher. FR-60 must also be enforced in the service layer (NFR-11), not by the map. `MapService.snapshot()` needs a login; Administrators and Dispatchers get every vessel that is not retired, a Vessel Operator only the assigned vessel, its active voyage and its alerts. An operator without a vessel, or with a retired one, gets no vessel (the FR-85 message comes with row 20). Everybody gets the water, the active ports and the active areas.
- **Colour states (FR-54).** Help requested: a help request that is not resolved, or an open help-request or reminder alert. Route blocked: inside an active area (checked with the geometry, so FR-67 holds even if that alert type is switched off), a voyage without a route, or an open no-route, area-conflict or inside-area alert. Low fuel: an open low-fuel alert, a failed fuel check on the voyage, or no fuel on board. When several apply the order is **help requested > route blocked > low fuel > normal**. The SRS fixes no order; this was approved by the user and is written in the JavaDoc of `MapSnapshot.VesselState`.
- **What is drawn.** Retired vessels are not drawn; Position Invalid vessels are drawn with their status in the details. Each active voyage (planned, in transit, held, diverted) draws its whole stored route; a voyage without waypoints draws no line. The first `exitLegPoints` points of a route form the exit leg (FR-68), drawn dashed in its own colour. Active alerts are a badge on the vessel, coloured by the worst severity (FR-43, FR-53).
- **Live updates (NFR-02, NFR-03).** The panel subscribes in `addNotify` and unsubscribes in `removeNotify`, so a screen that is closed (for example after logout) does not leak or keep loading. Vessel moved, voyage changed, alert raised, area changed and incident or help request events lead to a reload; chat messages do not. The listener moves the event to the Swing thread; a 150 ms timer that is not restarted merges a burst (one clock step moves every vessel) into one load, so a change shows well within 1 second. The snapshot is loaded in a `SwingWorker`; a reload asked for during a load runs once after it. Resolving an alert or a help request publishes no event, so the screens of rows 19 and 20 call `refresh()` after such actions.
- **Partial repaints.** Land, grid, water, areas, routes, ports and place names are drawn once into a cached image (at the screen's scale factor, so it stays sharp on high-DPI screens). It is redrawn only when the view or those layers change. When only vessels changed, `MapSnapshotDiff` names them and only their old and new screen areas (and names that appeared or disappeared) are repainted. Tests check that a refresh after an event repaints only the moved vessel, and that 15 vessels paint on the cached background well under the limit.
- **Errors (NFR-06, NFR-28).** A failed load keeps the last picture and shows "The map could not be loaded." with the plain message; unexpected errors are logged. With nothing imported yet the map says "No navigable water has been imported yet. An Administrator can import the fleet file."
- **Modes.** View: a click within 12 px selects the nearest vessel, Escape clears. Pick point: a click gives the position; the map does not check it, the receiving service does. Draw polygon: click adds a corner, double-click closes (at least 3 corners; the service checks FR-72), Backspace removes the last corner, Escape clears; a closed polygon takes no more corners. Dragging (more than 4 px) always pans; the wheel zooms around the cursor; the first load fits the water. Switching mode clears the picked point and the drawing.
- **Jackson for the label file.** `docs/ARCHITECTURE.md` allows Jackson "only for reading the fleet JSON file in the import". `MapLabels` now also uses it, to read the bundled `map/labels.json` from the class path. No network is involved; the alternative was a hand-written parser.
- **NFR-26.** The map needs no internet: everything is drawn with Java2D from the stored water, ports, areas, vessels and routes, plus the label file shipped inside the application. NFR-26 names the stored data as the source; the label file is additional shipped data, not a network source.

### Differences from the mockups and extra details (the SRS wins)

| Mockup | Code | Why |
|---|---|---|
| Vessel colours green, red, amber, blue | Same colours | The SRS names the four states (FR-54) but no colours, so the mockup colours were kept. |
| Active area red with hatching, label "RED ZONE - Strait of Hormuz" | Red hatched fill, label "name · risk level" above the area; tooltip with name, risk level and description | FR-22 asks for name **and** risk level. |
| Exit leg not shown | Dashed magenta | FR-68 asks for a different colour; dashed so it also differs without colour. |
| Legend: four vessel states and the active area | Also planned route, exit leg, port and active alert | FR-53 puts routes, ports and alerts on the map; the legend explains every symbol. |
| Inactive areas in grey hatching (Administrator mockup) | Not drawn | FR-22 draws active areas. **Row 18 decides how the Administrator sees inactive areas.** |
| "Route blocked here" cross and "Suggested diversion" line (planner mockup) | Not in the panel | They belong to the planner of row 19. |
| Status bar (clock, active areas, database) | Not part of the map | Clock display is row 19; the others are not in the SRS (see row 16). |
| Sea names along the gulf, rotated | Horizontal | Simpler to keep apart from other names; same text and style. |
| Vessel names always shown | Shown when zoomed in far enough and when they do not overlap | Requested for this row: no clutter when zoomed out. |

**Extra details added in this row (requested by the user; not asked by the SRS):**
1. Country, sea and strait names from the bundled `map/labels.json` (Iran, Saudi Arabia, Kuwait, Qatar, U.A.E., Oman, Bahrain; Persian Gulf, Gulf of Oman, Strait of Hormuz): countries in muted spaced capitals, seas in blue italics. `LabelLayout` decides which are shown at each zoom.
2. Scale bar in nautical miles.
3. North arrow.
4. Degree grid with labels.
5. Cursor position (latitude, longitude) while hovering.
6. Route length on the selected vessel's route.
7. The selected vessel's destination port marked with a ring.
8. Port and vessel names shown only when zoomed in enough, hidden when crowded.

Also part of the panel, as the way FR-53 to FR-55 are delivered: the details card of the selected vessel (FR-55), the header with the vessel and port counts (as in the mockup), the "Fit to water", "+" and "-" buttons, tooltips, and a ring around the selected vessel.

### Not in this row
- The panel is not yet placed in a screen: the Administrator, Dispatcher and Vessel Operator screens of rows 18 to 20 embed it. Until then it can be tried with a throwaway launcher (see the PR description).
- **Inactive areas are not drawn by the panel yet**; row 18 decides how the Administrator sees them while editing.
- FR-56 (fleet table) and the clock controls of FR-57 are the Dispatcher screen (row 19); the progress form of FR-58 is the operator screen (row 20). The map already shows their effects through events.
- Selecting a vessel from a table (row 19) would need a small `selectVessel` method; it is not added before it is needed.

---

## Row 18: Administrator screen (`feature/ui-admin`)

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row)

| Class | Before | Now |
|---|---|---|
| `RestrictedAreaService` | constructor `(areas, auth, events)` | `(areas, vessels: VesselRepository, auth, events)`, to find the vessels inside an area (FR-66) |
| `RestrictedAreaService` | `createArea(name, description, riskLevel, vertices)` | adds `confirmed: boolean` (FR-66) |
| `RestrictedAreaService` | `update(area)` | `update(area, confirmed: boolean)` (FR-66) |
| `RestrictedAreaService` | `setActive(areaId, active)` | `setActive(areaId, active, confirmed: boolean)`; `confirmed` is ignored when deactivating |
| `MapSnapshot` | `(water, ports, vessels, routes, zones)` | adds `inactiveZones`; the five-argument constructor stays and gives no inactive areas |
| `AdminPanel` | fields `userTable`, `vesselTable`, `draftVertices` and four methods | a set of tabs built from `AdminServices`; the four Phase 1 methods are kept and select their tab first; the fields moved into the tabs (the drawn corners are the map's draft polygon) |
| `Main` | `RoleViews.placeholders()` for every role | `roleViews(context)`: `AdminPanel` for Administrators, the welcome page for the other roles until rows 19 and 20 |

### New members (catalog updated in this row)
- `VoyageService.listVoyages(): List<Voyage>`: every voyage, newest first, for Administrators and Dispatchers. No service listed voyages yet; the voyage report needs a voyage to choose (FR-61). Row 19 can reuse it.
- `SettingsService.setPositionToleranceNm(double)`: FR-14 says the tolerance is configurable, but until now only a snapshot restore could change it. Administrator only; the range is the one the restore checks (0 to 10 NM, FR-89).
- `Main.roleViews(AppContext)` and `Main.adminServices(AppContext)` (package-private, not in the catalog's `Main`, which has no section).

### New classes

| Class | Package | In the catalog | Purpose |
|---|---|---|---|
| `VesselsInsideAreaException` | `exception` | yes | FR-66: the vessels inside an area that is created, edited or activated; nothing was saved. |
| `AdminPanel` (rewritten), `AdminServices`, `AdminTab` | `ui.admin` | yes | The screen, the services it gets, and the "tab was selected" call. |
| `UsersTab`, `FleetTab`, `PortsTab`, `AreasTab`, `ImportTab`, `SettingsTab`, `ReportsTab` | `ui.admin` | yes | One class per tab. |
| `AlertRulesPanel`, `SystemLimitsPanel`, `SnapshotsPanel` | `ui.admin` | yes | The three parts of the Settings tab. |
| `MapHost` | `ui.admin` | yes | One `LiveMapPanel` shared by the Fleet, Ports and Restricted Areas tabs. |
| `ReportText` | `ui.admin` | yes | A report as plain text (no Swing, unit-tested). |
| `AdminKit` (package-private) | `ui.admin` | no | Buttons, headings, form rows, tables, confirmation dialog, number fields, background calls through `Background` and `ErrorDialogs`. |
| `RowTableModel` | `ui.admin` | no | A read-only table whose columns take their text from each row. |
| `MapStyle.INACTIVE_ZONE`, `INACTIVE_ZONE_STROKE`, `INACTIVE_LEGEND_ITEM`, `legend(boolean)`; `MapPainter.paintInactiveZones`, `inactiveZoneLabel` | `ui.map` | no (helpers of row 17) | Drawing of inactive areas. |
| Test support only | `src/test` | no | `Ui.waitFor` (waits for background loads in UI tests). |

### Relationship arrows (catalog updated in this row)
- Added: `AdminPanel -> AdminServices`, `-> MapHost` «create», `-> ` each tab «create»; each tab to the services it calls (`UsersTab -> UserService`, `-> VesselService`; `FleetTab -> VesselService`; `PortsTab -> PortService`; `AreasTab -> RestrictedAreaService`, `-> VesselsInsideAreaException` «handles»; `ImportTab -> ImportService`; `AlertRulesPanel -> AlertService`; `SystemLimitsPanel -> FuelService`, `-> SettingsService`; `SnapshotsPanel -> SettingsService`; `ReportsTab -> ReportService`, `-> VoyageService`, `-> ReportText`); the map tabs `-> MapHost` and `-> MapListener` «implements»; every tab `-> AdminTab` «implements»; `MapHost -> LiveMapPanel`; `RestrictedAreaService -> VesselRepository`, `-> VesselsInsideAreaException` «throws».
- Replaced: the Phase 1 arrows `AdminPanel -> UserService`, `VesselService`, `PortService`, `RestrictedAreaService`, `SettingsService`, `ReportService`, `ImportService` now go through the tabs. `AdminPanel -> LiveMapPanel` and `RoleViews -> AdminPanel` are no longer "from row 18".

### Behaviour decisions
- **FR-66 wording and choice (approved).** The SRS says: "When an Administrator creates, edits or activates a restricted area that already contains one or more vessels, the system shall list the affected vessels and ask for confirmation before applying the change." "Edits" is not limited to active areas, so **every edit asks**, also of an inactive area and also when only the name or description changes. The vessels are those inside the shape that would be saved (the new shape for an edit), not retired. **Deactivating never asks**; deleting has its own FR-20 confirmation. The rule is enforced in `RestrictedAreaService` with a `confirmed` flag, the same pattern as `SettingsService.restoreSnapshot(…, confirmed)`, so the screen does not repeat it: it sends the change, shows the listed vessels in a warning box like the mockup's, and sends it again as confirmed.
- **Inactive areas (approved).** `MapService` gives them to Administrators only (`inactiveZones`), so the rule is in the service layer (NFR-11). The painter draws whatever it is given: a grey dashed outline without fill (it blocks nothing), the label "name · inactive", a tooltip with the risk level, and a legend row only when such areas are shown. Routing never uses the snapshot.
- **One shared map.** Three maps would each subscribe to events and reload on every clock step. `MapHost` moves one `LiveMapPanel` into the selected tab and gives its clicks to that tab only; moving it unsubscribes and resubscribes it and reloads the snapshot.
- **Loading.** Every list is loaded in the background (NFR-03) each time its tab is selected, because another tab, another user or the clock may have changed the data. Errors go through `ErrorDialogs` (NFR-06, NFR-28); the services' messages are shown as they are.
- **Numbers.** Typed numbers are read in the background call; a text that is not a number gives "X must be a number, for example 12.5." Ranges are the services'. Coordinates are never typed: vessel and port positions and area corners come from the map (FR-17, FR-23).
- **Users (FR-03 to FR-05, FR-84).** The SRS has no password confirmation and `UserService.createUser` takes one password, so the form has one password field. Linking a vessel uses `VesselService.assignOperator`; moving an operator to another vessel means choosing "No vessel" first, as the service says.
- **Ports (approved).** List and add only; the SRS has no editing or retiring of ports (FR-12, FR-16).
- **Fleet (FR-71).** The tab counts the vessels with status Position Invalid and explains how to correct one: filter, select, "Correct position on map", click. `VesselService.updatePosition` checks the water and makes the vessel Idle.
- **Editing an area's shape.** The map has no corner dragging: editing loads the corners as a closed drawing; Backspace removes corners from the end (and reopens the shape), clicks add corners, double-click closes. Before an edit is sent, the service's `PolygonValidator` is called so a drawing with fewer than 3 corners gives the FR-72 message instead of an unexpected error from the entity.
- **Import (FR-86).** `data/fleet_adjusted.json` is preselected when it exists. The summary area shows the service's summary, or the problem list of a refused file (`fleet.json`), in red; nothing is imported then.
- **Files.** Exported snapshots get the extension `.snapshot`, exported reports `.report`, when the chosen name has none.
- **Saved messages.** The Settings panels show "Saved." or "N alert rules saved." next to their button instead of a dialog.

### Differences from the mockups (the SRS wins; agreed by the user)

| Mockup | Code | Why |
|---|---|---|
| Audit Log tab | Built later (`feature/admin-ui-mockup-gaps`, approved extension) | Read-only list of the audit entries; NFR-13 itself still only asks for them to be recorded. |
| "Vessels inside" column in the area list | Built later (`feature/admin-ui-mockup-gaps`, approved extension) | A count per area, red when a vessel is inside; the FR-66 warning box stays. |
| "Draft" row in the area list | The draft is on the map and titled "New area (not saved)" | A draft is not a stored area. |
| "Save as Inactive" | Built later (`feature/admin-ui-mockup-gaps`, approved extension) | For a new area only. It does not skip FR-66: vessels inside are still listed and confirmed. |
| No Activate/Deactivate button | Added | FR-19. |
| Status bar (clock, active areas, database) | Built later (`feature/admin-ui-mockup-gaps`, approved extension) | Clock text as on the Dispatcher screen (no simulated date), see the section at the end. |
| Inactive area grey hatched | Grey dashed outline, no fill | Approved decision; it does not look like a blocking area. |
| Corners field "4 (drawn on the map)" | Same, read-only, updated while drawing | |

### Not in this row
- Dispatcher and operator screens (rows 19 and 20); they keep the welcome page.
- No audit log viewer (see above).
- Corner dragging on the map.

---

## Row 19a: Dispatcher screen, dashboard, clock and voyage planner (`feature/ui-dispatcher-voyages`)

Row 19 is split in two pull requests (agreed with the user): **19a** (this section) builds the Dispatcher screen with the Dashboard, Voyages and Reports tabs; **19b** (`feature/ui-dispatcher-alerts`) adds the Alerts and Incidents tabs and the chat, and ticks row 19 in the plan.

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row)

| Class | Before | Now |
|---|---|---|
| `DispatcherDashboard` | `-fleetTable`, `refreshFleet`, `openPlanner`, `controlClock`, `respondToIncident` | a set of tabs built from `DispatcherServices`; `fleetTable` moved to `DashboardTab`; the first three methods are kept and select their tab; `respondToIncident` comes with the Incidents tab (19b) |
| `VoyagePlannerPanel` | three combo boxes, `onCalculate`, `onHold`, `onOverride` | adds the departure field, a constructor that takes its services and the shared map, `shown`, `openVessel`, `openVoyage`, `showHeldAndBlocked`; the three methods are kept |
| `MapHost` | package-private in `ui.admin` | public in `ui.map`, unchanged otherwise, because the Dispatcher screen shares its map the same way |
| `MapListener` | four methods | adds the default method `snapshotLoaded(MapSnapshot)` |
| `Main` | `roleViews`: `AdminPanel` or the welcome page | the Dispatcher gets the `DispatcherDashboard`; new package-private `dispatcherServices(AppContext)` (not in the catalog's `Main`, which has no section) |
| `AdminKit` (not in the catalog) | package-private in `ui.admin` | `ui.common.UiKit`, public, unchanged in behaviour |
| `RowTableModel` (not in the catalog) | `ui.admin` | `ui.common` |

### New members (catalog updated in this row)
- `VoyageService.voyagesToRecheck(): List<Voyage>`: Dispatcher only; the unfinished voyages that are Held or have the route status No route, oldest first (FR-73). It reads the database, so it also covers areas changed while no Dispatcher was logged in.
- `MapListener.snapshotLoaded(snapshot)`: called after the map shows a snapshot; the fleet status table uses it, so a clock step loads the fleet once.

### New classes

| Class | Package | In the catalog | Purpose |
|---|---|---|---|
| `DispatcherServices`, `DispatcherTab` | `ui.dispatcher` | yes | The services the screen gets from `Main`; the "tab was selected" call. |
| `DashboardTab`, `ClockPanel` | `ui.dispatcher` | yes | Map, clock controls, active alerts, fleet status table (FR-41, FR-43, FR-53 to FR-57). |
| `VoyageListPanel`, `VoyageDetailPanel`, `NoRoutePanel` | `ui.dispatcher` | yes | The voyage list, the selected voyage with its actions, the "No route available" box with the options. |
| `RecheckBanner` | `ui.dispatcher` | yes | The FR-73 banner above the tabs. |
| `DispatcherText`, `VoyageActions` | `ui.dispatcher` | yes | Texts and enabled buttons, without Swing (unit-tested). |
| `ReasonDialog` | `ui.dispatcher` | no | Asks for the written override reason (FR-29) and keeps asking while it is empty. |
| `EventReload` | `ui.common` | no | Reloads part of a screen after events of chosen types while it is on screen (FR-43, NFR-02). |
| Test support only | `src/test` | no | `DispatcherFixtures`; `Ui.waitFor` moved to the `ui.common` test package. |

### Relationship arrows (catalog updated in this row)
- Added: `DispatcherDashboard -> DispatcherServices`, `-> MapHost` «create», `-> DashboardTab`, `ReportsTab`, `RecheckBanner` «create»; `DashboardTab`, `VoyagePlannerPanel -> DispatcherTab` «implements», `-> MapListener` «implements», `-> MapHost`; `DashboardTab -> ClockPanel` «create», `-> AlertService`; `ClockPanel -> SimulationService`; `VoyagePlannerPanel -> VoyageListPanel`, `VoyageDetailPanel` «create», `-> VesselService`, `-> PortService`; `VoyageDetailPanel -> NoRoutePanel` «create», `-> VoyageActions`; `VoyageListPanel`, `VoyageDetailPanel`, `NoRoutePanel`, `RecheckBanner -> VoyageService`; `NoRoutePanel -> DiversionRecommendation` «shows»; the screen classes `-> DispatcherText` «use»; `RoleViews -> DispatcherDashboard` «Main.roleViews».
- Changed: `DispatcherDashboard -> LiveMapPanel` is now «create, shared through MapHost»; `DispatcherDashboard -> ReportService` goes «through ReportsTab»; `DispatcherDashboard -> AlertPanel` is marked «row 19b».

### Behaviour decisions
- **Permissions (NFR-11).** Every rule is in the services. The screen only enables or disables buttons (`VoyageActions`) and hides retired vessels and inactive ports from the choices; the services refuse the same things with their own message.
- **Thin Swing classes.** The screen classes call services and format results through `DispatcherText`; they decide nothing. Every service call runs in the background through `UiKit` and `Background` (NFR-03), and errors go through `ErrorDialogs` (NFR-06, NFR-28). Only `Main` touches `AppContext`.
- **Planning (FR-23 to FR-25, FR-32 to FR-37).** "Calculate Route" calls `planVoyage`, which saves the voyage as Planned with its route, or with the route status No route and the cause. There is no unsaved preview; an unwanted plan is cancelled. The departure time is typed as `yyyy-MM-dd HH:mm` (it is not a coordinate) and defaults to the next full hour. Speed and fuel on board are shown read-only from the vessel. Edit loads a planned voyage into the form and saves it with `editVoyage`.
- **Map clicks (FR-23).** "Pick on map" lets the next click choose the origin or destination: the nearest active port. A free point is never a destination, because FR-23 makes the destination a port; the origin can also be the vessel's current position. A click on a vessel in view mode selects it in the form and its active voyage in the list.
- **Route messages.** `Voyage.routeMessage` is transient, so the planner keeps the last message of each voyage it changed and shows it under the details (for example the cause of No route, FR-75).
- **Resume.** There is no separate resume method: Resume calls `recalculate`, which lets a held voyage continue when a route exists (row 10). A held voyage without a route **stays held**, and the result ("still no route, stays held" with the cause) is shown as a message under the details, not as an error.
- **No route available (FR-26 to FR-29, FR-68, FR-69, FR-75, FR-79, FR-90).** The box uses `VoyageService.recommendDiversion`, not `divertOptions`. Each option shows its category (Recommended, Available, Needs override shown as **Dangerous**, Hold), total distance, distance inside restricted areas, fuel needed and a short fuel verdict. The fuel on board, the reserve and the fuel range are shown once above the table, and the full comparison under the selected option. The recommended option is selected first. When no option to move is within the fuel range, the box says: "No option is within the fuel range. Hold position and ask the Vessel Operator to request assistance (refuelling)."
- **Confirming.** A port calls `divert`, Hold calls `hold`, and Exit and hold calls `exitAndHold`. An option that needs an override, or is Dangerous, asks for the written reason first (FR-29); the others ask for a plain confirmation. The Override button asks for a reason and calls `overrideRoute`. "Request exit route" (`requestExitRoute`) is shown when the advisor finds that the exit route reaches the destination (FR-68). Exit and hold is offered whenever the vessel is inside a zone and the options start at its position (see "Changes after testing").
- **Cost of the options (NFR-01).** They are worked out in the background and only again when the voyage's version changes, so the list reloading after every clock step does not recalculate them.
- **FR-73 banner.** `RecheckBanner` asks `voyagesToRecheck()` when the Dispatcher screen opens and after every restricted-area change. While it is shown it also follows voyage changes, so a voyage that got a route leaves it. "Recalculate all" calls `recalculate` for each listed voyage and shows a line per voyage; "Show in Voyages" opens the list filtered to held or route-less voyages; "Dismiss" hides it until the next area change. `VoyageService` already recalculates planned, in-transit and diverted voyages on a zone change (row 10), so in practice the banner mostly lists held voyages once a zone is deactivated (seen in the running application).
- **Dashboard.** The fleet table shows each vessel with destination, fuel, vessel status and the map's colour state (FR-54, FR-56), from the map's snapshot. The active alerts are listed most severe first and reloaded when an alert is raised (FR-41, FR-43); a double click on an alert about a voyage opens it in the Voyages tab, and a double click on a vessel opens its voyage. The clock has one button (Start, then Pause or Resume) and a speed field from 1 to 3600 with "Set speed"; it is paused at start-up (FR-57, FR-87).
- **Reports (FR-61).** The Reports tab is the Administrator's `ReportsTab`, unchanged; `ReportService` already lets Dispatchers generate, save, export and open reports.
- **Live updates (FR-43, NFR-02).** `EventReload` subscribes a list to the publisher only while it is on screen and merges a burst of events into one reload after 200 ms. When two loads overlap (a tab switch and a filter change), only the newest result is shown.
- **Found by running the application** (on H2 with the adjusted fleet file and a red zone over Hormuz): the list could show an older load under a newer filter; the plan form stretched when the column was taller than its content; the "No route available" box of a selected voyage was below the fold; the option columns were cut off. All four are fixed in this row.

### Differences from the mockups (the SRS wins; agreed by the user)

| Mockup | Code | Why |
|---|---|---|
| Destination picked anywhere on the map | A click picks the nearest port; origin can also be the current position | FR-23: the destination is a port. |
| Speed and Fuel on board as fields | Read-only values from the vessel | `planVoyage` takes no speed; fuel is reported by the Vessel Operator (FR-58). |
| Route preview before saving | "Calculate Route" saves the voyage as Planned | `planVoyage` saves; an unwanted plan is cancelled. |
| "Route blocked here" cross and green "Suggested diversion" line | The options in a table; the route is drawn after the Dispatcher confirms | The map draws stored routes (row 17); FR-27 needs a confirmation first. |
| "Straight-line distance" in the no-route box | Not shown | The SRS asks for the cause (FR-75); each option shows its own distances. |
| Clock "08 Nov 2026 12:00" | "Running at 600× (1 s = 10 min)" or "Paused (600×)" | `SimulationService` has no simulated date; adding one would be a new feature. |
| Hold, Divert, Override buttons on dashboard alert cards; a grouped "10 more voyages blocked" card | A read-only alert list; a double click opens the voyage in the Voyages tab | FR-44 alerts are per voyage; the actions live in one place (NFR-05, within three clicks). |
| Fleet tab | No separate tab; the fleet table is on the dashboard | FR-56. |
| Severity "High" on a help request | Help requests have no severity (row 19b shows "–") | The schema has no severity column for help requests. |
| Footer "Database: connected", "Restricted areas active: 1" | Built later (`feature/admin-ui-mockup-gaps`, approved extension) | The status bar of the main window, shown for every role. |
| Chat history as FR-81 | Chat history is FR-48 (row 19b); FR-81 is alerts kept after an auto-resolve | SRS wording. |

### Changes after testing (on PR #23)

**1. Exit the zone and hold outside is a normal option.** Case: MV-15 Orca inside the Hormuz zone, its Planned voyage to Jebel Ali without a route, showed only diversions.
- *Why it was missing:* both `DiversionAdvisor.inside()` and `VoyageService.exitAndHold` required a started voyage (a `STARTED` event), on the idea that a vessel before the start is not at sea. A voyage planned from the current position does start at the vessel, so that idea was wrong for it.
- *Service change (the smallest one):* the advisor offers the exit row whenever the options start at the vessel's own position: a started voyage, or a Planned or Held one planned from the current position (`startsAtTheVessel`). `exitAndHold` starts such a voyage for the exit leg only: In transit, vessel On voyage, a `STARTED` event ("Started for the exit leg only") before `EXIT_ROUTE`; the clock sails the leg and `holdAtSafePoint` holds it. A voyage planned from a port is still refused, because the vessel does not sail from where it is. Tests: the advisor offers the row for a Planned voyage from the current position; `exitAndHold` starts a Planned and a Held voyage; the clock holds it at the safe point outside the zone.
- The row is offered also when the destination is unreachable for another reason, such as a destination inside another zone (that already led to rule 4). Without a zone around the vessel, the Hold row is unchanged.
- *Found while taking the screenshots:* when the exit route does reach the destination (rule 3), the advisor gave no options at all, so the row was still missing for MV-15 in the demo data. Rule 3 now also lists "Exit the zone and hold outside" and "Hold here" (dangerous) when the options start at the vessel's position; none is recommended, because requesting the exit route stays the main action and keeps its button. The alert text is unchanged ("Request an exit route"). The empty option table is hidden when there is nothing to choose.
- *Screen:* the row reads "Exit the zone and hold outside" with category, total NM (the exit leg), NM inside zones, fuel and fuel check like the others; its reason says the vessel stops outside the zone and nothing else changes until the Dispatcher confirms. The option table grows with its rows, so every row, including the exit row and Hold, is visible.

**2. A vessel at a port.**
- *Rule:* a vessel within the position tolerance setting (FR-14, `position.tolerance.nm`, default 0.5 NM) of a port is "At port <name>". The pure `PortProximity` decides it from the position and the ports; nothing is stored (no column). `MapService` gives each `VesselMark` its `atPort`, with the tolerance from `PositionCheck` (new `MapService` constructor; `AppContext` passes it).
- *Screens:* a Location column in the Dashboard fleet table, a Location row on the map's info card and a "Vessel location" row in the voyage details. On the map a vessel at a port gets a small port ring, the port's name moves to the left of the ring so it does not print over the vessel (the vessel's own name stays on the right and the layout still drops names that collide), and the legend explains "Vessel at port".
- *Service change in `DiversionAdvisor` (used by `VoyageService.recommendDiversion` and the no-route alert):* the port the vessel is at is never offered (MV-1 was offered "Bandar Abbas (0.0 NM, 0.0 t)"). A vessel already at its voyage's destination gets the new situation `AT_DESTINATION` with no options and the message "<vessel> is already at <port>."; the planner shows a neutral "Vessel already at port" box instead of the no-route box, and the alert text says the vessel is already at its destination. `RoutingService.positionToleranceNm()` gives the advisor the tolerance.
- *V-47 (MV-1, In transit, 0 NM, ETA now), checked read-only in the local database:* MV-1 lies exactly on Bandar Abbas, which is inside the user's Hormuz zone. Diverting to Bandar Abbas gave a route of **one point** (`VisibilityGraphRouteStrategy` returns a single point when start and end are equal), and the clock only moves voyages with at least two waypoints (`SimulationService.underWay`). So it was **a bug, not a wait**: the voyage would never have been completed. The rule above stops the advisor from offering that port. `VoyageService.divert` itself still accepts it if called directly; making it refuse, or letting the clock complete such a voyage, is left for the user to decide.

**3. Selecting a voyage selects its vessel on the map, and the other way round.**
- `LiveMapPanel.selectVessel(vesselId, centre)` (new, no business logic): highlight ring, info card, and the map centres on the vessel while the zoom stays (`MapViewport.centreOn`). It does **not** call the listeners, so the list and the map cannot select each other in a loop; the planner also skips work when the selected voyage already belongs to the clicked vessel.
- Voyages tab: a voyage row selects its vessel. A click on a vessel selects its active voyage in the list as it is (`VoyageListPanel.selectVoyageOfVessel`); only if the list does not show it does it switch to the active voyages. A vessel without a voyage is only selected on the map.
- Dashboard: a fleet table row selects the vessel on the map; a click on the map selects the row (a flag stops the echo).
- The role filter is unchanged: `selectVessel` only selects vessels the snapshot contains, so the Operator screen (row 20) cannot select another vessel.

**4. Collapsible overlays and adjustable map size.**
- Each overlay has a clickable header with an arrow drawn with Java2D (no font character): the legend, the vessel card with its alerts, the title chip, the zone labels and the position readout. Collapsing leaves a small chip with the overlay's name ("Legend", "Zones", "Vessel MV-3", "Position"); a click opens it again. Hand cursor and a tooltip on every header. The legend starts collapsed; the others start open. The scale bar and the north arrow stay as they are.
- *"Risk banner" (agreed with the user):* the zone label chips ("Zone · Medium risk"). They collapse together into one "Zones" chip.
- *Overlaps:* the zone labels are now drawn on top of the map instead of in the cached background, kept inside the map edges, below the header with the title chip, and below the top-left chips and the vessel card. The readout moves to the right of the legend, or above it when there is no room before the scale bar. The vessel card moves below the top-left chips on a narrow map and is drawn as its chip when the map is too short for it (it stays open in the state). Test: on a 360 × 320 map no two overlays or chips intersect.
- A "Layers" button next to Fit to water: "Hide all overlays" (chips too; scale bar and north arrow stay) and "Show all overlays" (all open). Clicks anywhere on an overlay never pan the map or select a vessel underneath. The state lives in the new pure `OverlayState` for the session.
- *Splitters:* on the Voyages tab, plan form | map and map | voyage list are one-touch expandable `JSplitPane`s that keep their divider while the screen is open. The Dashboard and the Administrator's Fleet, Ports and Restricted Areas tabs also use the shared map; no splitter was added there (asked first, as agreed).

**5. Measure tool (approved extension, UI only).**
- A "Measure" toggle in the map toolbar (`MapMode.MEASURE`), offered only where a screen calls `setMeasureEnabled(true)`: the Dispatcher and Administrator screens; the Vessel Operator screen will not.
- While on, clicks add points; a dashed line runs through them with a "12.3 NM" label per leg, and a collapsible "Measure" overlay in the top-left stack shows the total, "Straight-line distance - ignores restricted areas" and a Clear link. Right-click or Backspace removes the last point; Escape or Clear clears; Measure again turns it off.
- Clicks never select vessels, pick ports or draw zones meanwhile. "Pick on map" and zone drawing switch the map's mode, which turns Measure off (and clears it), and turning Measure on ends a pick or a drawing.
- Distances come from the pure `MeasureModel` with `GeoPoint.distanceNmTo`, the same great-circle distance `RouteResult` uses for route lengths. It is not a route. Memory only: no database, no audit.
- Recorded in `CLAUDE.md` under "Approved extensions beyond the SRS" and in "Extensions beyond the SRS" below. That section and the `CLAUDE.md` list came from commit `ce82eed`, which was pushed after PR #21 had merged and so never reached `main`; it was cherry-picked onto this branch.

### Changes after testing, third round (on PR #23)

**FR-67 takes precedence over marker colours.** The SRS was checked as asked: FR-67 says a vessel inside an active restricted area gets a critical "vessel inside restricted area" alert and "shall show the vessel in the blocked colour on the map", with no exception for a docked vessel. FR-44 (no duplicate alert for the same condition) and FR-38 (the alert types) say nothing about docking. So, agreed with the user: inside an active zone the marker is always the blocked colour (red), docked or at sea; only help requested is drawn above it. Violet (waiting at port) and the orange low-fuel body colour apply outside zones only. The FR-67 alert, the alert rules and their severities are unchanged.

**Service changes.**
- `VoyageService.divert` refuses the port the vessel is already at (within the FR-14 tolerance): "<vessel> is already at <port>." It used to save a one-point route the clock never moved (V-47).
- Arrival comes first in the clock step: `SimulationService.tick` asks `VoyageService.arriveIfAtDestination` before any route or zone check. A started voyage (In transit, Diverted or Held) whose vessel is within the FR-14 tolerance of its destination port is completed and the vessel released on the next step, even when the port lies inside a zone and no route can be calculated. A cheap distance check (at most the largest tolerance, 10 NM) and then the configured tolerance come first, so no extra transaction runs for vessels that are not there. Tests: the V-47 case, a held voyage, just outside the tolerance, a voyage not started, the refused diversion.

**Marker = what the Dispatcher must do** (new pure `MarkerRules`, used by `MapService`).
- Order: help requested (blue) > inside an active zone (red, FR-67) > low fuel (orange) > sheltering (violet #7b4bb7: at a port outside zones that is not its destination, with a voyage that waits: no route, held or diverted) > route blocked (red) > normal (green, which includes a vessel that has arrived at its destination port, even with no route).
- Badges, a fixed pixel size at every zoom: the at-port anchor in a small dark square (bottom-right of the marker; it replaces the port ring), the low-fuel droplet (top-right, always when low on fuel, inside or outside a zone), the alert circle (smaller, moved to top-left). A docked low-fuel vessel shows both badges. With the selection ring (marker size plus 3 px, thinner line) the badges sit on the ring's line; they are drawn on top and stay readable.
- Legend: "Vessel - at port, waiting for a route" (violet), "Vessel at port (anchor badge)", "Low fuel (droplet badge)", besides the existing colours.
- Texts (display only; service statuses unchanged): info card, fleet table and voyage details say "At port X - waiting for a route to Y" when sheltering, and "At port X, inside restricted area Z" in amber when the port lies in an active zone. The voyage list and details show "At port · waiting for a route" instead of a red "no route", and "At destination - <port>" for a voyage whose vessel is already at its destination until the next clock step completes it.
- Tests: arrived, sheltering outside a zone, docked inside a zone, at sea inside a zone, low fuel outside and inside a zone, low fuel while docked, help requested over all of them, not near any port.

**Banner.** The FR-73 banner is one line, collapsed by default ("8 voyages held or without a route", Recalculate all, Show in Voyages, Dismiss, and an arrow that shows the list), so the map keeps its height. Behaviour unchanged.

**Not in this change:** the port cluster from the user's reference picture (vessels fanned out around a port, at most six plus a "+N" list, one chip per port when zoomed out). It is a separate later task after row 19b.

### Changes after testing, fourth round (on PR #23)

**Standing rule from the user:** when a request contradicts the SRS, build it as an approved extension and record it here and in `CLAUDE.md` with the FR it extends or changes, instead of stopping to ask. The one exception is the FR-67 marker-colour decision above, where the SRS wins. `docs/SRS.md` is **not edited**; the SRS rows below say what they would become.

**Diversion rules for a vessel inside a restricted area (FR-90, approved extension; they replace rules 3 to 7 of the table in "Diversion recommendation" for this case).** Found with MV-4 Dragon inside the Hormuz Red Zone: the table offered only "Exit the zone and hold outside" (59 NM, 29 NM inside) and "Hold position", and Bandar Abbas, 14.4 NM away and the better shelter, was missing.

| # | Start | Options |
|---|---|---|
| A | Inside a zone, at sea | **No "Hold position"** (a vessel cannot hold inside a restricted area). Up to **five shelter ports** (all ports with a route, never the destination, never the port the vessel is at), always listed, also when an exit route to the destination exists; routed with the least-exposure router. **Exit the zone and hold outside**: the point outside every active zone, in any direction, with the least distance inside the zones, plus the 0.005 degree (about 0.3 NM) margin. **Request exit route to <destination>** (FR-68) when the exit route reaches it: listed with total NM, NM inside and fuel, **never recommended**. **Proceed through the restricted area to <destination>**: always listed, never recommended, shown as Dangerous (`NEEDS_OVERRIDE`) with its numbers and fuel check. |
| B | Outside every zone, no route | As before: ports reachable without entering a zone, Hold position (last), plus the new **Proceed through** row. |
| C | At a port (outside or inside a zone) | **"Stay at <port>"** replaces "Hold position" (`STAY_AT_PORT`, same action as the voyage's Hold, FR-30); never offered the port it is already at. |
| D | Recommended | Among the shelter ports and exit and hold: the **least NM inside the zones**, ties by the shortest total NM, then the port. The first ranked option within the fuel range; if none, nothing is recommended and the message says "No option is within the fuel range of X NM", asks the Operator for assistance (refuelling); the options stay listed as `NEEDS_OVERRIDE`. |
| E | Table order | Recommended first, then by NM inside zones, then total NM. Every row keeps its fuel estimate against fuel on board and the reserve. |

*Which category does a shelter port inside a zone get (for example Bandar Abbas for MV-4)?* `RECOMMENDED` when it is the first ranked option within the fuel range (it is for MV-4: 14.4 NM against 28.4 NM to leave), otherwise `AVAILABLE`, or `NEEDS_OVERRIDE` ("Dangerous") when the fuel does not reach it. Its `overrideRequired` flag is set because the route stays inside an active zone (`entersActiveZone`), so confirming it needs a written reason (FR-29, audited), even though it is recommended. The reason text says "a port inside a restricted area".

*SRS text that changes (extension FR-90):* FR-27 lists "hold position" as an option for a vessel without a route; for a vessel inside a zone at sea it is no longer offered (the voyage's own Hold button, FR-30, is unchanged). FR-29 describes the override route as a route ignoring the zones; it now follows the route that crosses the zones as little as possible.

**The override route.** `VoyageService.overrideRoute` used to take the **shortest route ignoring the zones** (`calculateIgnoringZones`). It now takes `RoutingService.calculateMinExposure`: the route with the fewest NM inside active zones, then the shortest. "Proceed through the restricted area" confirms this same action (`overrideRoute` with a written reason, FR-29). Nothing changed for a route that crosses no zone.

**The hold point was too far (bug, fixed).** MV-4's exit leg was 58.7 NM in total but only 28.6 NM inside the zone: the hold point lay about 30 NM past the zone edge. `ExitRouteStrategy.nearestSafePoint` took the first reachable of the per-piece nearest points and corners of the blocked region, not the point where the line first leaves the zone. It now uses `RouteGeometry.bestExitPoint` (candidates: the exit candidates and a densified rim at 0.02 degrees, kept when the leg stays in water; the least distance inside the zones, rounded to 0.1 NM, then the shortest). On the real data: 28.6 NM in total, 28.4 NM inside. This also changes the exit leg of FR-68 "Request exit route" (same bug).

**New classes.** `MinExposureRouter` (strategy.route); `RoutingService.calculateMinExposure`; `RouteGeometry.insideNm`, `bestExitPoint`, `exposureNodes`; `DiversionOption.Kind` gains `STAY_AT_PORT`, `REQUEST_EXIT_ROUTE`, `PROCEED_THROUGH`. No tables changed.

**Performance.** MV-4 on the TA data (10 ports, one zone): about 1.9 to 2.6 seconds on a cold JVM in the test, well under the 3 seconds of NFR-01 once the routing code is warm (the planner has routed before this screen opens); the test measures the second call.

**Map drawing (shared `LiveMapPanel`, drawing only).**
- A port is **always drawn** as a black square and its name, also with a vessel at it and inside a zone. Draw order: land, water, zones, routes, zone label chips, selected route, **ports and port names**, vessels, then the overlays (legend, readout, card). A port under a vessel has a larger square (15 px against 8 px) so it shows around the marker, and its name goes to the left of the marker, the vessel's name stays on the right.
- A port name is **never dropped**: if its first place is taken it moves to another side of the port (new `LabelLayout.placeAlways`, tested).
- Zone label chips are placed by the new pure `ChipLayout`: they never overlap each other, the legend (open or collapsed), the cursor readout, the scale bar, the north arrow or the chips of the top-left stack, and stay inside the map. Checked at the Dashboard size (1280 x 800) and the Voyages-tab size (900 x 520).
- The legend and all panels are **opaque** (`MapStyle.PANEL` alpha 235 to 255) and are drawn after the zone labels.
- Still not done: the port cluster (fan-out, "+N" list, zoomed-out chips); it comes after row 19b.

### Not in this row
- Row 19b: the Alerts tab (filters, acknowledge and resolve with a comment, "please reload" on a stale copy; FR-41, FR-42, FR-81, FR-83), the Incidents tab (filters, respond, status, "Assign to me" with the assignee shown; FR-49, FR-50, FR-52), the FR-82 highlight of open help requests at login (with its known simplification), the chat (FR-48) and `DispatcherDashboard.respondToIncident`.
- (Done on PR #23: the map now selects and centres a vessel when its voyage is selected.)

---

## Extensions beyond the SRS (approved by the team)

The team decided to add these features, which the SRS does not ask for. `docs/SRS.md` is **not changed**; the proposed wording is kept here until the user adds it. Everything else still follows the SRS only.

| Extension | Status | Branch | Proposed SRS row |
|---|---|---|---|
| Diversion options for voyages without a route | Implemented, PR #21 (see the next section) | `feature/diversion-recommendation` | **FR-90**, below |
| Diversion rules for a vessel inside a restricted area (no Hold position at sea inside a zone, Stay at port, shelter ports always, Request exit route, Proceed through, least-exposure override route) | Implemented on PR #23 (row 19a, "Changes after testing, fourth round") | `feature/ui-dispatcher-voyages` | **FR-90**, revised: changes the text of **FR-27** (hold position) and **FR-29** (override route) |
| Refuelling ship | Planned, only after rows 18 to 21 | `feature/refuel-ship` | Not written yet; to be proposed and approved before the branch starts |
| Measure tool on the map (straight-line distance, UI only; Dispatcher and Administrator screens, not the Vessel Operator) | Implemented on PR #23 (row 19a, "Changes after testing", item 5) | `feature/ui-dispatcher-voyages` | None: a UI aid, not a system function; no database, no audit |
| Voyage list filters (status entries with counts, vessel, search, sort, Clear filters; UI only) | Implemented on PR #25 (section "Voyage list filters") | `feature/map-declutter-selection` | None: no SRS row asks for voyage filters; nothing in the SRS is changed |
| Origin rule: a voyage starts where the vessel is (its current position, or the port it is at) | Implemented on PR #25 (section "Origin rule for voyages") | `feature/map-declutter-selection` | **FR-23**, narrowed: "an origin (the vessel's current position, or the port the vessel is at)" |
| No overlapping active zones: merge or adjust (union, highest risk, one transaction) | Implemented (section "Zone editing with the mouse and the overlap rule") | `feature/zone-edit-merge` | **FR-72**, changed: overlaps no longer allowed; proposed wording in that section |
| Recalculate all (every unfinished voyage on request, Voyages tab) | Implemented (section "Recalculate all, Set password, Edit ports") | `feature/admin-ports-passwords-recalc` | None needed: reuses FR-30/FR-73 on request |
| Edit ports (name, country, location; voyages recalculated after a confirmed move) | Implemented (same section); migration M004 | `feature/admin-ports-passwords-recalc` | New row after FR-16: "The Administrator shall be able to edit a port's name, country and location; moving a port that unfinished voyages use shall require confirmation and recalculate their routes." |

**Proposed FR-90** (System), in the "unusual situations" group; the traceability line "FR-66 to FR-89" would become "FR-66 to FR-90":

> When a voyage has no route, the system shall give the Dispatcher a list of options, each marked as recommended (at most one), available, needs override or hold, and each showing its route, total distance, distance inside active restricted areas, and fuel needed against fuel on board and reserve. The system shall not change the voyage until the Dispatcher confirms an option. For a vessel outside every active restricted area, the options are the ports reachable without entering an active restricted area, the nearest one recommended, and holding position. For a vessel inside an active restricted area whose destination cannot be reached after an exit route, the options are the original destination, the other ports and exiting to the nearest safe point to hold there, ranked by the distance inside restricted areas and then the total distance; staying inside the area is listed as a dangerous hold. If no safe water exists, the ports are ranked the same way and the reason says so. The recommended option is the first ranked option within the fuel range. A port inside an active restricted area, a route that enters one, or a port beyond the fuel range shall be selectable only through the override option. If the vessel has fuel on board but no option is within its fuel range, holding position is recommended, the fuel range in nautical miles is shown, and the Operator is asked to request assistance. If nothing can be reached or there is no fuel on board, only holding position is offered, with the cause. The "No route available" alert shall name the recommended option and the fuel range.

---

## Diversion recommendation (`feature/diversion-recommendation`, not a plan row)

A voyage without a route must never leave the Dispatcher with nothing to do. The service works out **categorised options with a fuel estimate on each**, and the Dispatcher confirms one; nothing moves by itself (FR-27 to FR-30). The rules were approved by the user before coding. The SRS has no row for this yet; the proposed **FR-90** is at the end of this section and is **not applied** to `docs/SRS.md`.

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged. Audit entries use the existing `audit_log` columns (new action text `EXIT_AND_HOLD`).

### Changed signatures (catalog updated on this branch)

| Class | Before | Now |
|---|---|---|
| `ConflictDetectionService` | constructor `(alerts, areas, voyages, vessels, routing)` | adds `advisor: DiversionAdvisor`; the no-route alert ends with the recommended option and the fuel range |
| `VoyageService` | constructors up to `(..., auth, clock)` | adds `(..., auth, clock, advisor: DiversionAdvisor)`; the shorter ones build the advisor from `routing`, `ports` and `fuel` |
| `VoyageService.divert` | always routes with the normal strategy; the current destination is rejected | from inside an active zone it uses the least-exposure route, accepts the current destination, and needs a written reason when the route enters a zone after its exit leg (audited override, FR-29, FR-69). Outside starts are unchanged. |
| `SimulationService` | the end of a route is an arrival; a voyage with route status No route never moves | an exit-leg-only route with route status No route moves, and its end holds the voyage instead of completing it |

### New classes and methods

| Class / method | Package | In the catalog | Purpose |
|---|---|---|---|
| `DiversionAdvisor` | `service.voyage` | yes | Rules 1 to 7 below; checks no role, writes nothing. |
| `DiversionCategory` | `service.voyage` | yes | `RECOMMENDED` (at most one), `AVAILABLE`, `NEEDS_OVERRIDE`, `HOLD`. |
| `DiversionOption` (record, nested `Kind`) | `service.voyage` | yes | Category, kind (`PORT`, `EXIT_AND_HOLD`, `HOLD_HERE`), port, route, total NM, NM inside zones, `FuelCheck`, override flag, reason text. |
| `DiversionRecommendation` (record, nested `Situation`) | `service.voyage` | yes | Situation, ranked options (recommended first), fuel range in NM, message. |
| `LeastExposureRouter` | `strategy.route` | yes | Route with the fewest NM inside zones, then the shortest. Not a `RouteStrategy`, because it may cross a zone. |
| `ZoneExposure` | `strategy.route` | yes | NM inside active zones, in total and after the exit leg. |
| `RouteGeometry.exitPoints` | `strategy.route` | yes | The nearest safe point on each piece of the zone edge (both ends of a zone across a strait). |
| `RoutingService.calculateExitFrom`, `calculateLeastExposure`, `insideZonesNm`, `entersActiveZone`, `isInsideActiveZone` | `service.voyage` | yes | Routing calls for the options. `calculateExitFrom` is a new name, not an overload of `calculateExit`, because `calculateExit(null, ...)` would be ambiguous. |
| `FuelService.rangeNm` | `service.voyage` | yes | NM the fuel above the reserve lasts. |
| `VoyageService.recommendDiversion`, `exitAndHold`, `holdAtSafePoint` | `service.voyage` | yes | Dispatcher entry point (no save, no event); confirming exit and hold; the clock's hold at the safe point. |

### Relationship arrows (catalog updated on this branch)
Added: `VoyageService -> DiversionAdvisor`; `DiversionAdvisor -> RoutingService`, `-> PortRepository`, `-> FuelService`, `-> DiversionRecommendation` «create»; `DiversionRecommendation -> DiversionOption`; `DiversionOption -> DiversionCategory`, `-> FuelCheck`, `-> RouteResult`; `ConflictDetectionService -> DiversionAdvisor`; `RoutingService -> LeastExposureRouter` «create», `-> ZoneExposure` «use»; `LeastExposureRouter -> RouteStrategy`, `-> RouteGraphBuilder`, `-> ZoneExposure` «use»; `SimulationService -> VoyageService` «holdAtSafePoint»; `AppContext -> DiversionAdvisor` «create».

### The rules (approved)
The start is the planned origin port before the voyage starts, otherwise the vessel's position. Candidates are the active ports other than the planned origin.

| # | Situation | Options |
|---|---|---|
| 1 | Start outside every active zone, a route exists | none (`ROUTE_EXISTS`): recalculate (FR-30) |
| 2 | Start outside, no route | Ports reachable without entering a zone (never the current destination), nearest by route `RECOMMENDED`, others `AVAILABLE`; the port nearest the original destination says so in its reason; ports beyond the fuel range `NEEDS_OVERRIDE`; **always** a Hold: "Hold position: no fuel is used, the voyage resumes when a zone changes (FR-73)." |
| 3 | Start inside a zone, the exit route reaches the destination | `EXIT_ROUTE_EXISTS`: request an exit route (FR-68). Since PR #23, when the start is the vessel's position, exit and hold and hold here (dangerous) are listed too, none recommended |
| 4 | Start inside, destination inside a zone or unreachable | The **original destination**, all other ports and, when the start is the vessel's position (started, or planned from the current position; changed on PR #23), exit and hold at the nearest safe point; ranked by NM inside zones, then total NM; a port whose route enters a zone after the exit leg (for example a port inside a zone) or that is beyond the fuel range is `NEEDS_OVERRIDE`; hold here is last, `HOLD`, and its reason says it is dangerous. |
| 5 | Start inside, no safe water | All ports through the water, ranked the same way, first recommended with an override; reason "no safe water". |
| 6 | Nothing reachable, or no fuel on board | only Hold, with the cause |
| 7 | Fuel on board but no option within the fuel range | Hold recommended; all other options stay listed as `NEEDS_OVERRIDE`; the message gives the fuel range and asks the Operator to request assistance (refuelling). |

### Behaviour decisions
- **D1, ties.** Distances inside zones are ranked in steps of 0.1 NM; on the same step a port ranks before exit and hold. So in the "10 NM to leave, 17 NM to the destination in the same zone" case, the port outside wins over both the destination and exit and hold.
- **D2 and rule 7, refined while coding.** The recommended option is the **first ranked option within the fuel range**; it may still need an override for a zone (rule 4: "the first is recommended even if it needs an override"). If no option is within range, Hold is recommended. Without this, rule 4 could recommend a port the fuel cannot reach while exit and hold is possible. For rule 2 this is the same as D2, because fuel grows with distance. **Flagged to the user in the PR.**
- **D3, confirming.** A port: `divert(voyageId, portId, reason)`. Hold: `hold`. Exit and hold: the new `exitAndHold(voyageId, reason)`, at first only for a started voyage; since PR #23 also for a voyage planned from the current position, which it starts for the exit leg only (see row 19a, "Changes after testing"). The route becomes the exit leg alone, route status stays No route, the voyage event is `EXIT_ROUTE` and the audit action `EXIT_AND_HOLD`; a held voyage continues for the leg. If the fuel cannot cover the leg a reason is needed and kept as an `OVERRIDDEN` event with the reason.
- **One rule for "enters a zone".** Both the advisor and `divert` use `RoutingService.entersActiveZone`: the route sails more than 0.01 NM inside an active zone after its marked exit leg. This also covers a port outside every zone that can only be reached through one.
- **Leaving on any side.** A zone across a strait has a safe edge at each end. The least-exposure route tries the nearest safe point on each side (`RouteGeometry.exitPoints`), so a vessel nearer the far end can still leave towards its destination. `ExitRouteStrategy` (FR-68, `requestExitRoute`) is unchanged and still uses the single nearest safe point; when that way leads nowhere, rule 4 offers the destination through the other side instead.
- **Alert text (D4).** The no-route alert ends with, for example, "Recommended: Doha (57.3 NM, 57.3 t). Fuel range 7100.0 NM.", "Recommended: hold position.", or "Recommended: hold position; no option is within the fuel range of 30.0 NM. Request assistance (refuelling)." The cause is shortened with "..." so the whole text fits 255 characters and the recommendation is never cut off. Duplicate detection (type, vessel, voyage, area) is unchanged, so a changed recommendation does not raise a second alert; the open alert keeps its first text.
- **Performance.** The options for MV-3 on the TA data (10 ports, red zone over Hormuz) are worked out well within the 3 seconds of NFR-01 (tested). The alert path runs the advisor only for voyages without a route, on voyage-changed and zone-changed events, never on clock ticks.

### Not on this branch
- `divertOptions` (FR-28) is unchanged; for a vessel inside a zone it is still empty. The planner of row 19 should show `recommendDiversion` instead.
- The planner UI for the options (row 19).
- `docs/SRS.md` is not changed. The proposed **FR-90** wording is in "Extensions beyond the SRS" above.

---

## Port cluster display (`feature/map-port-cluster`, approved extension, UI only)

Several vessels at one port used to overlap, so only the top one could be seen or clicked. This is a **display-only change** in the shared `LiveMapPanel`: no table, no service rule, no SRS requirement. It is listed in `CLAUDE.md` under "Approved extensions beyond the SRS" as "Port cluster display".

### Tables and columns
None. **No `ALTER TABLE` is needed.** `MapSnapshot.VesselMark` gains `positionUpdatedAt` (from the existing `vessels.position_updated_at`); `MapService` fills it from the vessel it already loads, so there is no extra database load per clock step.

### What the map shows
- **One vessel at a port** keeps today's look. **From two vessels** they stand on a ring of **38 px** around the port (a constant, `PortClusterLayout.RADIUS_PX`, the same at every zoom), a thin line to the port, starting at the top, clockwise, newest arrival first. The port square and the port name stay visible.
- **At most 6** on the ring (`MAX_ON_RING`). From the 7th vessel on, one chip "+N" takes the next place, just outside the ring. Names are drawn for the first 3 only; the others show their name on hover (the existing tooltip) or when selected.
- **Clicking the chip** opens `PortVesselList`: header "Port · N vessels" with a collapse arrow, fixed above a `JScrollPane` list, newest first, at most 8 rows or 60 percent of the map height; wheel, Up/Down and Enter work; the selected row stays visible; the scroll position survives clock updates because the rows are replaced in place. A row click selects the vessel as a click on the map does (ring, info card, voyage row). The chip toggles the list; Esc closes it first.
- **Zoomed out:** when a ring would run into another port (a pixel threshold, `reach + 12 px`), the port is drawn as one chip with an anchor and the count. Its **border colour is the most urgent state** among its vessels, with the same priority as the marker colour (`MarkerRules.mostUrgent`: help requested, red, low fuel, waiting at port, normal). Clicking it opens the same list.
- The ring moves inward at the map edge and turns in steps of 15 degrees away from the legend, scale bar, north arrow and other overlays. Port labels are never dropped (they move to another side of the port).

### Selected vessel is always visible (the user's condition)
A vessel selected from the voyage list, the fleet table or the port list that is in the overflow **takes a ring place, replacing the oldest vessel drawn** (which then shows only in the list). I chose this over opening the list scrolled to it because the map is then never centred on an empty spot: selecting centres the map on the port and the vessel is on the ring. At a collapsed (zoomed-out) port the selected vessel is drawn on the port, beside the chip. The list also highlights its row.

### "Newest arrival" and how reliable it is
There is no arrival column, so the order is `vessels.position_updated_at`, latest first (vessels without a time last, then by vessel id so the order is stable). It is stamped by the clock (`SimulationService`), by progress updates (`VoyageService`) and by `VesselService.updatePosition`, so for a vessel that sailed in it is its arrival time. **Not stamped:** the import, and the Administrator's edit-vessel dialog (`FleetTab` calls `setPosition`), so those vessels have no time (the TA data starts with none). `VesselService.updatePosition` stamps with the wall clock (`LocalDateTime.now()`), while the clock uses the injected `Clock`; if the two differ in a demo the order can look odd. Nothing was changed in the services; the demo script in `docs/demo/` sets the times itself.

### Also fixed
- The map title chip was cut to "Voyag..." beside a table: the counts are dropped when the toolbar leaves too little room, so the whole title stays.
- Port names are never dropped: they move to another side of the port when their first place is taken (see the fourth round of row 19a).

### Tests and demo
Pure layout tests (0, 1, 6, 7 and 40 vessels: positions, chip, no touching markers, inside the map edges), order newest first, chip border priority, list scrolling, selection and keyboard, panel tests (ring, chip opens the list, Esc, selected vessel from outside, collapsed chip) and a 40-vessel paint-time test. `docs/demo/port_cluster_demo.sql` adds ten demo vessels at Bandar Abbas; `docs/demo/port_cluster_demo_undo.sql` removes them. Screenshots: `docs/screenshots/map-port-*.png` (retaken on PR #24: tiles at 50 NM, single-vessel tile, ring at 1 NM, list open and closed).

### Changes after testing (on PR #24)

1. **The map did not move while the clock ran (fixed; not on main).** Since this branch the vessels were drawn at the positions of the cluster placement, and `apply()` kept the old placement when a clock step only moved vessels at sea (the cheap repaint path). The placement was rebuilt only on a view change, so the vessels jumped when the map was dragged or resized. On `main` (PR #23) `paintOverlay` drew each vessel from its live position, so the bug came with this branch. Now every new snapshot replaces the placement (`apply()` and a guard before painting and hit testing). Tests: a new snapshot moves the vessel without a view change; a moved vessel at sea gets its new position while the clusters stay equal. Checked in the app with the clock at 600x: MV-6 moved from 54.39 E to 53.85 E without touching the map.
2. **Tile or ring by the scale bar.** Ring mode only when the scale bar (the same `MapViewport.scaleBarNm` that draws it) shows `LiveMapPanel.RING_MAX_BAR_NM` = 1 NM or less; at any other zoom each port with docked vessels shows only its tile "anchor N" with the `MarkerRules.mostUrgent` border, also for one vessel, and no vessel marker on top of the port. In ring mode one vessel stands next to the port, a ring from two, "+N" from the 7th. Clicking a tile opens the list (one vessel: selects it); double-clicking a tile and "Zoom to port" in the list header zoom to the 1 NM scale centred on the port (`LiveMapPanel.zoomToPort`). A selected docked vessel in tile mode outlines its tile and opens the info card; no marker is drawn. This replaces the earlier "collapse next to another port" rule.
3. **Nothing away from the port.** A port whose square is off the screen (beyond a 4 px margin) draws nothing: no ring, no tile, no lines. A visible port's ring moves inward by at most one ring radius. Tested.
4. **Port squares** are 8 px again at every zoom for every port; tiles and rings are drawn beside them, the ring lines under them.
5. **Why a vessel is docked.** `MapFormat.docked` (pure, tested per case) builds the sentence: port inside a zone ("... which lies inside the restricted area Z."), shelter ("... for shelter, waiting for a route to D."), low fuel ("... with low fuel."), no voyage ("...; no active voyage."), else "docked at P.". Nothing for a vessel at sea or at its own destination (that has the "Vessel already at port" box). The voyage details show it in a blue info box (not the red no-route box); the map's info card adds it as a line. FR-67 colours unchanged.
6. **The port list closes.** A click on the map outside it, Esc and its close button close it completely; the tile or "+N" chip toggles it; selecting a row keeps it open. The collapse arrow is gone. Clicks on the list never reach the map (no pan, no close). It is placed beside the ring where it covers least of the ring and its chip.

---

## Map declutter and selection sync (`feature/map-declutter-selection`, UI only)

The shared `LiveMapPanel` was cluttered when zoomed out, and the Administrator's tables did not show their row on the map. This is a **display and selection change only**: no table, no service rule, no new SRS function. It is listed in `CLAUDE.md` under "Approved extensions beyond the SRS" as "Map declutter and selection sync".

### Tables and columns
None. **No `ALTER TABLE` is needed.**

### Restricted-area names inside the areas (extends FR-22)
- The red "name · risk" chips are gone. Each area's **name is written inside it**, like the sea names (plain italic, the zone colour; grey for an inactive area the Administrator sees), with a thin white halo so it can be read over the hatching. It is drawn in the cached background, after the routes and before the sea names.
- `ZoneLabelLayout` (pure, tested) puts it at a point inside the polygon: horizontal lines through the part on the screen, and for each font size, largest first, the widest free stretch whose top, middle and bottom lines all have room for the text. The font is **8 to 14 pt** (`MIN_FONT`, `MAX_FONT`) and the text takes at most 85 percent of the free width (`FILL`). An area too small on the screen for 8 pt gets **no name**. A concave area gets its name in a part wide enough, and an area partly off the screen gets it on the screen.
- The **full text "<Zone> · <risk> risk"** and the description are the area's **tooltip**, in bold HTML, at every zoom (`MapFormat.zoneTooltip`; a description longer than 60 characters is wrapped). An inactive area says "<Zone> · inactive" and gives its risk on the second line. FR-22 ("let users see their name and risk level") is met by the name on the map and the risk in the tooltip.
- The **"Zones" chip** and the click on a label that collapsed all labels are gone. **Layers** got a check item "Restricted area names" (`LiveMapPanel.setZoneLabelsShown`, `OverlayState.setOpen`); switched off, the names leave no chip. "Hide all overlays" hides them too, as before. `ChipLayout.place` is no longer used (only `ChipLayout.overlap`, for the port list).
- First tried in bold italic, 9 to 15 pt: in the real app a 1.4 degree area (about 90 px wide at the normal zoom) stayed unnamed, so the font became the sea-name style and 8 to 14 pt.

### Fixed pixel sizes
Port squares (8 px), vessel markers (20 px), badges (9 px), the selection ring (13 px radius), port tiles (20 px high) and the cluster ring (38 px) were already pixel constants: nothing grew when zooming out or resizing. A new test measures the drawn marker and port square and the tile box at three map sizes and four zooms (within 1 px for anti-aliasing) and checks that the marker never passes 20 px. The only size that follows the zoom is the zone name's font, capped between 8 and 14 pt.

### Port names when zoomed out
- Up to a **100 NM scale bar** (`LabelLayout.PORT_DECLUTTER_BAR_NM`) every port name is drawn, as before (`placeAlways`). With a longer bar (200 NM and more) a name that would collide with another name, a port square, a vessel marker, a tile, a zone name or an overlay is **hidden** (`LabelLayout.placeIfFree`); the port's tooltip (and its tile's) gives the name. The tiles stay. The highlighted port's name is always drawn.
- I first used "100 NM or more". In the real app the Dispatcher's map already shows a 100 NM bar at "Fit to water", so it is now "longer than 100 NM", which matches "beyond about 100 NM". With the TA's ten ports all names still fit at 200 NM, so none is hidden there; the rule is tested with eight ports close together.

### Selection API (`LiveMapPanel`, thin)
- `selectPort(id)`: a ring around the port's square, its name always drawn, the map centred on it at the current zoom.
- `selectZone(id)`: the outline drawn thicker (4.5 px over a white edge) and the map zoomed to fit the area, never closer than `ZONE_FIT_MAX_SCALE` = 1500 px per degree (about a 5 NM bar). Like "Fit to water", fitting takes the area's middle latitude as the projection's reference latitude. The mode and a drawing in progress are kept.
- One port or one area is highlighted at a time; `clearPlaceSelection()` removes it, and `MapHost.showIn` removes it when another tab takes the map. Neither method tells the listeners, so a table and the map do not select each other in a loop (as `selectVessel` since PR #23).
- `setPlaceSelectionEnabled(true)` (the Administrator screen only): a click in view mode on a port square or inside an area highlights it and calls `MapListener.portSelected` or `zoneSelected`; the map does not move. On the Dispatcher and Operator maps such a click still only clears the vessel selection.

### Administrator tables and the map
- **Fleet:** a row selects the vessel on the map (ring and info card) and centres on it at the current zoom; a docked vessel in tile mode outlines its port's tile. A vessel clicked on the map selects its row without moving the map.
- **Ports:** a row rings the port and centres on it; a port clicked on the map selects its row.
- **Restricted Areas:** a row highlights the area and zooms to fit it; an area clicked on the map selects its row. Starting to draw or edit clears the highlight (the draft replaces it).
- **Never during the draw/edit modes:** nothing moves while the map picks a position (Fleet, Ports) or while an area is drawn or edited; a click on an area while drawing adds a corner and selects no row.

### Dispatcher: double-click on an alert
`DispatcherDashboard.openAlert` selected the vessel on the map only through the voyage list: an alert without a voyage (or a vessel without an active voyage) opened the planner with no voyage selected, so the map was never told; with a voyage the selection came only after the list had loaded in the background. Now it opens the Voyages tab, selects the voyage if there is one, and **always** calls `selectVessel(vesselId, true)` for the alert's vessel. Checked in the real app (H2, TA data, a Hormuz zone): the "No route" alert of MV-7 selects MV-7 and centres the map on it (26.50 N, 53.49 E); the low-fuel alert of MV-5, which has no voyage, selects MV-5 and centres on it.

### Tests and screenshots
Pure tests: `ZoneLabelLayoutTest` (placement, font limits, too small, concave, off screen), `LabelLayoutTest` (declutter rule), `OverlayStateTest` (`setOpen`), `MapFormatTest` (tooltip). Panel tests: zone names inside and never chips, limits when zooming, Layers switch, tooltip at every zoom, fixed pixel sizes, declutter and hover, `selectPort`, `selectZone` (fit, limit, drawing kept), place clicks on and off. `MapHostTest` (highlight per tab), `MapSelectionSyncTest` (Fleet, Ports, Areas), `DispatcherDashboardTest` (alert without route, alert without voyage). Screenshots (first round): `docs/screenshots/map-declutter-200nm.png`, `map-zone-inside-label.png`, `map-zone-tooltip.png`, `map-select-zone-row.png`, `map-select-port-row.png`, `map-select-docked-vessel-row.png`, `dispatcher-alert-no-route-selects-vessel.png`, `dispatcher-alert-no-voyage-selects-vessel.png`.

### Changes after testing (on PR #25)

1. **Sizes measured at every scale.** The port square, vessel marker, low-fuel badge and selection ring were measured by the panel test at a 1, 5, 20, 50, 100, 200 and 500 NM scale bar in a 1280x800 and a 700x450 map, and on the real screen (125 percent display scaling) at the same bars: the same pixels everywhere (the display scaling enlarges the whole window alike). Nothing took the zoom or the map size. What looked larger: the port tile was laid out for a three-digit count (50 px wide for "anchor 2"), and at 200 NM tiles and squares of nearby ports ran into each other. The sizes now live in `MapSizes` (pure); `MapSizes.tileSize` takes only the count's text.
2. **Compact tile.** Width = 5 px + anchor icon (9 px) + 3 px + count + 5 px; height = the count's height + 3 px above and below. One digit: about 29 x 21 px; two digits one digit wider. The border keeps the `MarkerRules.mostUrgent` colour.
3. **Tiles never stack.** In tile mode a tile that would cover another tile or another port's square moves to the nearest free spot with `ChipLayout` (above, below or beside, in the order of the ports), keeps its count and gets a thin line to its port (`PortClusters.spreadTiles`, `MapPainter.tileIsAway`). A tile whose place is free stays beside its square. Dammam/Manama and Kuwait City/Bushehr no longer overlap at 200 NM.
4. **Zone names up to 100 NM.** Shown while the scale bar shows 100 NM or less (`ZoneLabelLayout.MAX_BAR_NM`, `showNames`), hidden beyond. An area too small on the screen for its name gets it centred on the area (its centroid) in a fixed 8 pt font with the light halo, reaching past its edge (`ZoneLabelLayout.placeOrCentre`, `Label.inside` = false), instead of no name. The tooltip with the full text stays at every zoom. This replaces "an area too small gets no name" above.
5. **Origin rule** (approved extension, narrows **FR-23**; see the next section).
6. **Screenshots (second round):** `docs/screenshots/map-scale-20nm.png`, `map-scale-100nm.png`, `map-scale-200nm.png` (H2, TA data, three demo areas including a small "Qatar Buoy Field", six docked vessels), `dispatcher-origin-at-sea.png`, `dispatcher-origin-at-port.png`. On the real screen the Bandar Abbas square measured 8 x 8 device pixels at 1 to 50 NM; from 100 NM on MV-1, 6 NM away, is drawn over it (an overlap, not a size change).

---

## Origin rule for voyages (`feature/map-declutter-selection`, approved extension)

**FR-23** says the Dispatcher chooses "an origin (the vessel's current position or a port)", so any port was allowed: MV-12 at sea could be planned from a port far away, and the route was drawn from that port while the vessel's position was ignored. The team narrowed it: **a voyage starts where the vessel is.** `docs/SRS.md` is not changed; proposed wording for FR-23: "... an origin (the vessel's current position, or the port the vessel is at), ...".

### Tables and columns
None. **No `ALTER TABLE` is needed.** No data is changed: voyages that already have another origin keep it.

### The rule
- **Vessel at a port** (its position within the position tolerance of the port, FR-14, `PortProximity`): the origin is its current position or that port. Both give the same start, because the vessel is at the port.
- **Vessel at sea:** the only origin is its current position.
- The destination stays any port (FR-23).
- **Service (NFR-11 unchanged):** `VoyageService.planVoyage` and `editVoyage` refuse another origin with a `ValidationException` on `originPortId`: "MV-1 Aurora is at sea; a voyage can only start from its current position." or "MV-4 Dragon is at Bandar Abbas; a voyage can only start from its current position or from Bandar Abbas." The check comes before FR-74 (same place).
- `VoyageService.originPortOf(vesselId): Optional<Port>` (Dispatcher only) gives the port the vessel is at, for the form.
- Only new and edited voyages are checked. Recalculation, divert, hold, override, start and the clock never check the origin, so an existing voyage with an old origin is still recalculated (tested).

### The planner form
- The origin "Pick on map" button is gone (the destination keeps its own).
- Vessel at sea: a read-only line "Current position, at sea".
- Vessel at a port: a choice of "Current position, at port <name>" and that port, nothing else.
- The choices load in the background whenever the selected vessel changes, in Plan Voyage and in Edit; while editing, the voyage's origin port stays selected if the vessel is still at it, otherwise the current position.

### Tests
Service: at sea with a port origin refused (message, nothing saved); at a port with the same port accepted, starting where the vessel is and as long as from the current position; at a port with another port refused; an edit is checked too; `originPortOf` at sea is empty and only for Dispatchers; an existing voyage whose origin is no longer where the vessel is still recalculates. The test fixtures now put the vessel at the origin port while planning (`VoyageServiceFixture.planFrom`; MV-1 at Doha or Kuwait City in the integration tests). Form: a vessel at sea shows the read-only line; a vessel at a port lists exactly the current position and that port; the list follows the selected vessel; editing keeps the allowed origin port.

---

## Voyage list filters (`feature/map-declutter-selection`, PR #25, approved extension, UI only)

**SRS check:** no SRS row asks for filters on the voyage list. FR-10 (vessels), FR-41 (alerts) and FR-49 (incidents) are the filter rows; for voyages, FR-31 lists the statuses and FR-73 asks to offer the held and no-route voyages for a recalculation, which the list already did. So **no required filter was missing**; these filters are an addition (listed in `CLAUDE.md`).

### Tables and columns
None. **No `ALTER TABLE` is needed.** Every voyage is loaded once (`VoyageService.listVoyages`, as for "All" before) when a voyage or a restricted area changes; filtering, counting and sorting work on that list, with no extra database load. `VoyageService.voyagesToRecheck` is still used by the FR-73 banner.

### What the list offers
- **Status entries** with their count, for example "Planned (3)": All, Active (planned, in transit, diverted, held), Planned, In transit, Diverted, Held, No route (unfinished voyages without a route), Completed, Cancelled, Overridden (route status Overridden, finished or not), Needs attention (unfinished and held, without a route, or with an active alert on the vessel, from the map snapshot). The counts follow the vessel and text filters, so a count is what choosing that entry lists. All eleven entries show without scrolling.
- **Vessel filter** ("All vessels" and the vessels that have voyages) and a **search** on vessel code or name, origin port and destination port, case-insensitive, applied while typing.
- The three filters **combine**. A **header click** sorts by that column by the value behind the text (voyage number, distance, arrival); a second click reverses; values that are not available stay last. The default order stays newest first.
- The **selected voyage stays selected** while it is listed; when a filter drops it, the selection is cleared and the detail panel shows "No voyage selected". The map selection follows the list as before.
- The filters **stay while the screen is open** (also across reloads); **"Clear filters"** goes back to Active, every vessel, no text, newest first. An empty table says **"No voyages match these filters"** (or "No voyages yet").
- Opening a voyage from elsewhere (an alert, a planned voyage, a vessel on the map) clears the filters if they would hide it; a finished voyage switches to All.
- **Changed:** "Show in Voyages" of the FR-73 banner opens "Needs attention" (held or no route, plus voyages whose vessel has an active alert) instead of the old "Held or without a route" entry.

### Classes
`VoyageFilter` (record with the nested enum `Status`) and `VoyageSort`, both pure and tested; `VoyageListPanel` uses them. Tests: each status entry, the counts (also with a vessel filter), the vessel and text filters, their combinations, case and trimming, the sort of every kind of column; panel tests for the counts, typing, combining, keeping and clearing the selection, remembering and clearing the filters, sorting and reversing, the empty message, and overlapping loads.

### Screenshots
`docs/screenshots/dispatcher-voyage-filter-counts.png` (the dropdown with the counts), `dispatcher-voyage-filter-attention.png`, `dispatcher-voyage-filter-no-match.png` (H2, TA data, a Hormuz zone, nine voyages in every status).

---

## Recalculate all, Set password, Edit ports (`feature/admin-ports-passwords-recalc`)

### SRS check (before building)
- **User management (FR-01 to FR-06):** FR-03 creates accounts with one role, FR-04 "edit user accounts and deactivate or reactivate them", FR-05 links operators, FR-01 requires a password. No row names a password reset, but the password belongs to the account FR-04 lets the Administrator edit, and row 18 gave no way to change it after creation (a user who forgot it was locked out for good). So **Set password closes a gap of row 18 (FR-04)**; it is not an extension. No security questions or reset-request flow.
- **Port management (FR-12 to FR-16):** import (FR-12 to FR-15) and viewing (FR-16) only; the SRS is silent on editing a port. **Edit ports is an approved extension** (`CLAUDE.md`).
- **Recalculate all:** FR-30 recalculates after a zone change and FR-73 offers held and no-route voyages; no row asks for a recalculation of every voyage on request. **An approved extension** that reuses FR-30/FR-73.

### Recalculate all
**What a restart does (investigated with a probe on H2):** the routes of stored voyages are **loaded, not recalculated**. Waypoints (`route_waypoints`), distance and ETA (`voyages.distance_nm`, `eta`) are stored and loaded eagerly; MV-3's route, 95.5 NM and its ETA came back unchanged in a new `AppContext` on the same database. Nothing recalculates at start-up. A voyage shows no distance, ETA or route after a restart when it **had no route when it was last saved** (blocked by an active zone): it stays so until something recalculates it. In a running app a zone change recalculates Planned, In Transit and Diverted voyages (FR-30), but **Held** voyages wait for the Dispatcher (FR-73), and the **reason** of a missing route is not stored (`Voyage.routeMessage` is transient), so after a restart the "No route available" box has no cause until the next recalculation.

- `VoyageService.recalculateUnfinished(progress)` runs `recalculate(int)`, the method of the FR-73 banner, for each voyage in its own transaction (a failure is listed and the others go on), tells the progress after each voyage and returns a `RecalculationSummary`. Dispatchers only (NFR-11).
- **Included:** Planned, In Transit and Diverted voyages (a fresh route from where the vessel is, as FR-30 does), and **Held voyages without a route** (held because they were blocked; a route resumes them, as FR-73 does).
- **Left as they are:** **overridden** voyages (they keep the route the Dispatcher accepted, FR-29, as in the automatic recalculation) and **Held voyages that have a route** (held on purpose, FR-27, or out of fuel, FR-78: a recalculation would resume them). Completed and cancelled voyages are never touched. The summary lists the voyages left as they are with the reason.
- **Voyages tab:** a "Recalculate all" button under the voyage list asks once, then runs in a `SwingWorker` with a progress bar ("3 of 5"), shows "N recalculated, M still no route" beside the button and a summary dialog (still no route, left as they are, failed), and loads the list and the map again. Never automatic at login.

### Set password
- `UserService.setPassword(userId, password, confirmation)`: Administrators only (NFR-11; Dispatchers, operators and nobody logged in are refused, nothing changes), the same rule as `createUser` (not empty or blank, `AccountRules.requirePassword`), both entries must match, the same salted hashing (`PasswordHasher`, NFR-10). A blocked account is unblocked (failed attempts 0, NFR-27), so the owner can log in with the new password. The audit entry `USER`/`PASSWORD_SET` records who, for which account and when; its old and new values are empty, **never the password** (NFR-13).
- **Users tab:** "Set password" (enabled for a selected user) opens a dialog with "New password" and "Confirm password"; the fields are cleared and the characters wiped after use; the password is never shown or logged. The form hint now names it.

### Edit ports (approved extension)
- `PortService.updatePort(portId, name, country, location, confirmed)`: Administrators only. The **port ID cannot be changed**, so it stays unique; the **name stays unique**; the location is required. A **moved** port must lie in the navigable water within the FR-14 tolerance, as an imported port; without navigable water any position is accepted (as in row 6). **Note:** adding a port in the Ports tab (`addPort`, row 18) does not check the water; only the import does. Unchanged here; it can be made the same on request.
- **Voyages that use the port (the FR-66 pattern):** when the port **moves** and unfinished voyages start or end there, nothing is saved and `PortInUseException` lists them; the tab shows them and sends the edit again as confirmed. A rename or a new country needs no confirmation (no route changes).
- **Audit (NFR-13):** `PORT`/`UPDATE` with the old and new "name, country, lat,lng", in the same transaction as the edit (NFR-07). This needs the new audit entity type **`PORT`: migration M004** (`docs/DB_MIGRATIONS.md`); the `ALTER TABLE` is for the user to run.
- **Routing refresh:** routes are built for each calculation from the stored ports and zones (no cached graph), so nothing has to be rebuilt. A saved **move** publishes the new event `PORT_CHANGED`; `VoyageService` recalculates the Planned, In Transit and Diverted voyages that end at the port, or start at it and have not left, as after a zone change (held and overridden voyages are left for the Dispatcher). The live map reloads on `PORT_CHANGED`.
- **Ports tab:** selecting a row fills the form ("Edit DXB-1 Jebel Ali", port ID read-only); Pick on map changes the position; "Save changes"; "New port" goes back to adding.

### Tables and columns
**M004:** `audit_log.entity_type` gets the value `PORT`. Run on the local database:

```sql
ALTER TABLE audit_log MODIFY COLUMN entity_type
    ENUM('USER', 'ALERT', 'INCIDENT', 'ASSISTANCE_REQUEST', 'VOYAGE', 'RESTRICTED_AREA', 'SETTINGS_SNAPSHOT', 'PORT') NOT NULL;
```

### Tests
Service: `VoyageServiceRecalculateAllTest` (blocked voyages get a route and held blocked ones resume, still blocked listed, overridden and held-with-route left, finished untouched, one failure does not stop the others, events and history, Dispatchers only); `UserServiceTest` (hash only, new login works and the old does not, audit without the password, rule and match, unknown user, unblocking, every other role refused); `PortServiceTest` (rename audited without event, unique name and fields, water check, no water, move with voyages needs confirmation then publishes `PORT_CHANGED`, finished voyages ignored, rename needs no confirmation, roles); `VoyageServicePortMovedTest` (route to the new position, held/overridden/other port untouched, no login). UI: `VoyagePlannerPanelTest` (worker off the Swing thread, progress, summary text), `DispatcherTextTest` (summary), `UsersTabTest` (button only with a selection, service called), `PortsTabTest` (edit, confirmation then resend, no resend without it). Real app on H2: the summary for five voyages (four recalculated, the one held on purpose left), Omar logs in with the password set by the Administrator, an unconfirmed move changes nothing, a confirmed move gives the voyage to Jebel Ali a route to the new position and the `PORT` audit entry is stored.

### Screenshots
`docs/screenshots/voyages-recalculate-all-button.png`, `voyages-recalculate-all-summary.png`, `users-set-password-dialog.png`, `ports-edit-form.png`, `ports-move-confirmation.png`.

---

## Zone editing with the mouse and the overlap rule (`feature/zone-edit-merge`)

### SRS check
- **FR-17, FR-18:** create a restricted area by drawing a polygon; edit its shape and details. Mouse editing is a way to do FR-18; nothing in the SRS changes.
- **FR-72** says the system "shall allow overlapping restricted areas, treating them together as one blocked region". The new rule (merge or not allowed) **contradicts FR-72**, so it is an **approved extension that changes FR-72** (`CLAUDE.md`). Proposed wording: "When an Administrator draws or edits a restricted area, the system shall require at least three points and no self-crossing edges and shall ignore any part outside the navigable water. An active restricted area shall not overlap another active restricted area: the system shall offer to merge them into one area with the highest risk level, or the Administrator adjusts the shape."
- **FR-19 to FR-21, FR-66** are unchanged: only active areas count, deleted areas keep their alerts, every change re-checks the voyages, vessels inside a new shape are confirmed.
- **Data Import:** imports cannot create restricted areas (the fleet file has none, `ImportService` and `FleetFileReader` never touch areas, settings snapshots do not contain them). Nothing changed there.

### Tables and columns
None. **No `ALTER TABLE` is needed.** The merge audit entry uses the existing type `RESTRICTED_AREA` with the action `MERGE`.

### Editing with the mouse (FR-18)
- On a **closed** polygon in draw mode (a new area after the double-click, or an area being edited): **drag a corner** to move it; **drag the small square on an edge's middle** to insert a corner there and move it; **drag inside** to move the whole area; **right-click a corner** to delete it (never below 3 corners). A drag elsewhere still pans the map; Backspace and Escape work as before.
- Live preview while dragging. An **invalid** shape (crossing edges, fewer than 3 corners) is drawn in a warning colour, the tab shows the reason, and **Save is disabled**. Parts outside the navigable water are ignored, as at creation. Save keeps FR-66 and FR-21; Cancel restores the original.
- The geometry is the pure `ZoneEditModel` (move, insert, delete, hit tests, validity with the service's `PolygonValidator`); `LiveMapPanel` only turns mouse events into its operations.

### The overlap rule (approved extension, changes FR-72)
- Two areas **overlap** when their insides meet (`ZoneGeometry`, JTS); areas that only touch along an edge or at a corner do not. **Deactivated areas are ignored.**
- **Refused in the service:** creating an area, editing an **active** area, or activating an area that overlaps another active area throws `OverlappingZoneException` listing the overlapped areas (an inactive area may be edited freely; the rule applies when it is activated).
- **Merge:** `proposeMerge` joins the shape with every active area it overlaps, again with the areas the joined shape then overlaps, until nothing more is overlapped. The **risk level** is the highest of the areas involved and cannot be lowered; the **name** is that of the highest-risk area (ties: the area being edited or drawn) and can be changed in the dialog (not to the name of an area that stays); the **description** is the distinct descriptions joined with "; " and cut to 255 characters. A union that is **not one polygon without holes** (areas around a gap) is refused with a clear message, because an area has only one outline.
- `mergeArea` works the merge out again in the service (the screen only chooses the name), checks FR-66 on the joined shape, then in **one transaction**: deletes the overlapped areas (their alerts stay in the history, FR-20), changes the edited area (it keeps its id) or saves the new one with the joined shape, and writes **one audit entry** `RESTRICTED_AREA`/`MERGE` with the old ids ("merged 3, 1, 2"). **One `ZONE_CHANGED`** is published after the commit, so the voyages are re-checked **once** (FR-21). A failure rolls everything back and publishes nothing.
- **FR-21 stays after the commit** (decided with the user): the re-check runs on the zone-change event, as for every zone change, so a voyage that cannot be recalculated never blocks the Administrator's change.
- **Areas that already overlap** in the stored data are kept (grandfathered): the list's Status shows "Active · Overlaps <area>", "Merge overlapping" merges the selected one, and the rule applies when such an area is next saved.
- **Merge dialog:** the overlapped areas, the risk level (read-only), the name (editable), the merged description; "Merge" or "Cancel (adjust the shape)" (the drawing stays for adjusting).

### Found while testing
- **Hibernate writes inserts before deletes** at the end of a transaction, so a merged area could not take the name of an area deleted in the same transaction (unique name). `HibernateRepository.delete` now writes the delete at once (as `save` already flushes after an update); the merge also deletes before it renames. Found by the H2 integration test.
- **"Merge overlapping"** wrapped onto a cut-off second button row; it now has its own row under the list.
- **After a save the map was fitted to the old shape** (the tab fitted before the map had reloaded; after a merge it showed empty water). The area is now fitted again once the new snapshot is loaded.

### Tests
`ZoneEditModelTest` (move, move all, insert, delete never below 3, invalid with the reason, hit tests); `MapZoneEditTest` (mouse events: corner drag with live preview, move all without panning, edge handle inserts, right-click deletes, crossing shape invalid, a drag outside pans, an open polygon is not dragged); `AreasTabTest` (reason and Save, hint, merge dialog then merge with the chosen name, cancel keeps the drawing, existing overlaps marked and merged from the list); `ZoneGeometryTest` (overlap, union area, touching, containment, pieces and holes refused); `RestrictedAreaServiceTest` (refusal, touching allowed, deactivated ignored then refused on activation, active/inactive edits, two rectangles merge with the union area and the higher risk, ties, a chain of overlaps, holes refused, merged name, FR-66 on the union, grandfathered areas, no-overlap merge, roles); `RestrictedAreaMergeIntegrationTest` on H2 (one area, audit entry, one event; alerts kept; **rollback** of the deletes when the save fails, no event); `MapSelectionSyncTest` (fitted again after a change). Existing tests that created two identical squares now use separate shapes.

### Screenshots
`docs/screenshots/zone-drag-corner.png`, `zone-move-whole.png`, `zone-invalid-shape.png`, `zone-merge-dialog.png`, `zone-merged.png`, `zones-overlaps-in-list.png`.

---

## Row 19b: Dispatcher alerts, incidents and chat (`feature/ui-dispatcher-alerts`)

The second half of row 19 (see "Row 19a"): the Alerts tab, the Incidents tab with the chat, and the help-request notice at Dispatcher login. Row 19 is ticked in the plan with this branch.

### SRS check (before building)
- **FR-50 and FR-52 name no assignment.** FR-50: "respond to an incident or help request by entering a response text and updating its status: Open, Acknowledged, In Progress or Resolved". FR-52: "a history of every status change ... (old status, new status, user and time) in the audit log". Only `assistance_requests` has an `assigned_to` column, so "Assign to me" is offered for help requests only; incidents show "-" as assignee. No table change (no M005).
- **Incident types are not in the SRS.** FR-45 says "a type and severity"; the values come from `DATABASE_SCHEMA.md`: incident types MECHANICAL, MEDICAL, COLLISION_RISK, SECURITY, OTHER; incident severity LOW, MEDIUM, HIGH, CRITICAL (not the alert scale INFORMATION, WARNING, CRITICAL); kinds of help TOWING, MEDICAL, FUEL_SUPPLY, ESCORT, OTHER; statuses (FR-50) Open, Acknowledged, In Progress, Resolved; alert statuses (FR-39) Open, Acknowledged, Resolved.
- **FR-83 gives no wording** ("ask the user to reload the record"), so the tabs say "This alert / incident / help request was changed by someone else. Please reload." and reload the list after OK. `ConcurrentUpdateException` keeps its own text for the other screens.
- **Chat history is FR-48**; FR-81 is the alerts kept in the history after an auto-resolve.

### Tables and columns
None. **No `ALTER TABLE` is needed**, and `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row)

| Class | Before | Now |
|---|---|---|
| `DispatcherServices` | voyages, vessels, ports, alerts, simulation, map, reports, events | adds `incidents: IncidentService` and `chat: ChatService` after `alerts` |
| `DispatcherDashboard` | tabs Dashboard, Voyages, Reports; `respondToIncident` planned | adds the Alerts and Incidents tabs and the `HelpRequestBanner`; `respondToIncident()` opens the Incidents tab with the cursor in the response field of the selected record (the Phase 1 method had no record to work on) |
| `AlertPanel` | `-alertTable`, `onAcknowledge`, `onEvent` | adds the constructor, `shown`, `reload`, `onResolve`; `onEvent` is realised by `EventReload` (`ALERT_RAISED`) |
| `ChatPanel` | `-messageList`, `-inputField`, `onSend`, `onEvent` | adds the constructor, `showRecord(CaseRow)`, `reload`; `onEvent` is kept (it implements `FleetEventListener` and subscribes only while on screen) |

### New members (catalog updated in this row)
- `IncidentService.assignToMe(requestId, expectedVersion)`: assigns a help request to the logged-in Dispatcher (wraps `assign`, so the screen never handles user ids).
- `IncidentService.countWaitingHelpRequests()`: Dispatcher only; the help requests still Open (FR-82 notice).
- `AlertService.acknowledgeFor` and `resolveFor` (package-private, used by `IncidentService`): see "Alert follow-up" below.

### New classes

| Class | Package | In the catalog | Purpose |
|---|---|---|---|
| `AlertPanel` | `ui.dispatcher` | yes | The Alerts tab (FR-41 to FR-43, FR-81, FR-83). |
| `IncidentsTab`, `IncidentDetailPanel` | `ui.dispatcher` | yes | The Incidents tab: list, filters, highlight; detail with Respond, statuses, Assign to me (FR-49, FR-50, FR-52, FR-82). |
| `ChatPanel` | `ui.dispatcher` | yes (Phase 1) | The chat with the record's vessel (FR-48). |
| `HelpRequestBanner` | `ui.dispatcher` | yes | The FR-82 notice at login. |
| `CaseRow`, `CaseFilter`, `CaseActions`, `ChatThread`, `IncidentText` | `ui.dispatcher` | yes | Rows, Type filter, button rules, chat selection and texts without Swing (unit-tested). |
| `Choice` | `ui.dispatcher` | no | One entry of a filter combo box ("All ..." is `null`). |
| `RecordAction` | `ui.dispatcher` | no | Runs an action in the background; a stale copy (FR-83) gets the plain message and a reload, other errors go to `ErrorDialogs`. |
| Test support only | `src/test` | no | `CaseFixtures` (incidents, help requests, chat messages for the UI tests). |

### Relationship arrows (catalog updated in this row)
- Added: `DispatcherDashboard -> AlertPanel, IncidentsTab, HelpRequestBanner` «create»; `AlertPanel, IncidentsTab -> DispatcherTab` «implements», `-> MapListener` «implements», `-> MapHost`, `-> VesselService` «vessel filter»; `IncidentsTab -> IncidentDetailPanel, ChatPanel` «create»; `IncidentsTab, IncidentDetailPanel, HelpRequestBanner -> IncidentService`; the screen classes `-> CaseFilter, CaseRow, CaseActions, ChatThread, IncidentText` «use».
- Changed: `DispatcherDashboard -> AlertPanel` is no longer «row 19b»; `DispatcherDashboard -> ChatPanel` goes «through IncidentsTab»; `DispatcherDashboard -> IncidentService` «through DispatcherServices»; `AlertPanel -> FleetEventListener` «through EventReload».

### Alert follow-up (service change, approved by the user)
Before this row, resolving an incident or help request auto-resolved its alert, but answering it left the alert Open, and the reminder for an unanswered help request (FR-82) was resolved only by the 30-second heartbeat, so the blue "help requested" marker could stay up to 30 seconds after the last request was resolved. Now the alert of a record follows the record's status, after the record is saved:
- **Acknowledged or In Progress** (also through Respond on an Open record): the record's open alert is acknowledged as that Dispatcher, audited `ACKNOWLEDGE OPEN -> ACKNOWLEDGED` (FR-42, NFR-13).
- **Resolved:** the record's alert is resolved as that Dispatcher with the note "auto-resolved" (its condition no longer holds, FR-81), audited `RESOLVE`.
- **Help requests:** when the vessel has no help request left in status Open, its reminder (`HELP_REQUEST_REMINDER`) is resolved the same way. So the marker clears as soon as the last request of the vessel is resolved (the map shows help requested while a request is not resolved or a help alert is open, FR-54), and a reminder ends as soon as the requests are answered.
- **Back to Open:** the alert is left as it is.
- Each alert is changed in its own transaction after the record's commit, as `autoResolve` already did; an alert that someone else changed at the same time is skipped and the status change stands. Tests: `IncidentServiceAlertFollowUpTest`.

### Behaviour decisions
- **Alerts tab (FR-41, FR-42, FR-81).** Filters: type, severity, vessel and status, where the status "Active (open and acknowledged)" is the default and "Resolved (history)" lists the history, so the auto-resolved alerts show "System" as handler and "auto-resolved" as note. Acknowledge is offered for open alerts, Resolve for open and acknowledged ones, each with the optional comment. The read-only alert list on the Dashboard and its double-click stay as in row 19a.
- **Incidents tab (FR-49).** One list of incidents and help requests, newest first. Filters: Type (All, All incidents, each incident type, All help requests, each kind of help), Status, Severity and Vessel. Severity applies to incidents only: choosing one hides the help requests, which show "-" in that column. Status, severity and vessel are filtered by `IncidentService`; the type in memory (`CaseFilter`).
- **Detail (FR-50, FR-52).** Respond sends the response text; an Open record becomes Acknowledged (service, row 12). **One response per record:** when a response exists, the Dispatcher is asked "This replaces your earlier response. Continue?" and pointed to the chat for follow-up messages. The four status buttons offer every status except the current one; a Resolved record offers nothing (the service refuses it too). The service writes each status change to the audit log.
- **Assign to me.** Help requests only (see "SRS check"); the assignee is shown in the list and the detail ("Not assigned" if none, "-" for incidents).
- **Chat (FR-48).** By default the messages of the selected record; "Show all messages of this vessel" shows the whole history with the record of each message ("Incident #3", "Help request #2", "General"). A new message is linked to the selected record. Messages of the Dispatcher have a light blue background. The chat reloads on `CHAT_MESSAGE` events about its vessel.
- **Map selection.** Selecting a row in the Alerts or Incidents list selects its vessel on the shared map and centres on it (`LiveMapPanel.selectVessel(id, true)`), also when its voyage has no route. After an action the tab reloads its list and calls `map.refresh()`; the services publish `ALERT_RAISED` or `INCIDENT_REPORTED` as well, which the map already follows.
- **FR-83.** Every action sends the version the Dispatcher saw. A stale copy gets the message above and the list reloads after OK, so the Dispatcher sees the other change before trying again.
- **FR-82, known simplification (closed on `fix/help-request-login-highlight`, see the last section).** At Dispatcher login, `HelpRequestBanner` says "N help requests are waiting for an answer." with "Show them" (Incidents tab, All help requests, status Open) and a close button; rows of help requests still Open are highlighted while they stay Open. **The strict reading of FR-82** ("help requests created while no Dispatcher is logged in") would need the time the last Dispatcher logged out, which no table records; every request still Open at login is shown instead. The critical reminder after the configured time (default 15 minutes) is unchanged (row 13).
- **Thin Swing classes and permissions (NFR-11).** The tabs call only the services in `DispatcherServices`, in the background (`UiKit`, `RecordAction`, NFR-03); the services check every rule and role. `CaseActions` only keeps buttons that would be refused from being offered.

### Demo data
The Vessel Operator screen (row 20) does not exist yet, so `docs/demo/dispatcher_alerts_demo.sql` adds three inactive demo operators and, for MV-9 Iris, MV-4 Dragon and MV-12 Lotus, incidents, help requests, chat messages and their alerts in the service's message format; `docs/demo/dispatcher_alerts_demo_undo.sql` removes them again (also the alerts and audit entries created while testing). The user runs them; the build does not.

### Tests and screenshots
- Service: `IncidentServiceAlertFollowUpTest` (alert follow-up, reminder, stale alert skipped, Assign to me, waiting count).
- UI: `CaseFilterTest`, `IncidentTextTest`, `CaseActionsTest`, `AlertPanelTest`, `IncidentsTabTest`, `DispatcherDashboardTest`.
- Screenshots in `docs/screenshots/`: `dispatcher-alerts.png`, `dispatcher-alerts-history.png`, `dispatcher-incidents.png`, `dispatcher-chat.png`, `dispatcher-help-notice.png`, `dispatcher-stale-copy.png`.

### Not in this row
- The Vessel Operator side of incidents, help requests and chat (row 20).

---

## Row 20a: shared change poller for separate windows (`feature/change-poller`)

The first half of row 20 (the Operator screen follows as row 20b). The Operator screen and the Dispatcher screen run in **separate windows, that is, separate programs on one MySQL database**. The `FleetEventPublisher` works inside one program, so a Dispatcher window did not see what an Operator window saved (help requests, incidents, chat messages, vessel updates) until it reloaded. 20a closes that gap and adds no screen.

### SRS check (before building)
- **NFR-02:** "Map changes caused by a simulation step, a progress update or a new alert shall be visible within 1 second." Inside one program this already holds (events are immediate). Across windows it needs a poll interval of at most 1 second, so `ChangePoller.INTERVAL_MS` is **1000**, one constant (the first idea of 3 to 5 seconds would break NFR-02 across windows).
- **FR-43:** "New alerts shall appear on the dashboard and on the map without the user having to reload the screen." No number; met by the same events.
- **NFR-03:** the poller runs on its own daemon thread, never on the Swing thread. **NFR-08:** a lost database connection is logged once and the poller recovers silently.
- **NFR-12:** the probe is a `PreparedStatement` (it has no parameters). **NFR-23:** JDBC next to Hibernate, as for reports.

### Tables and columns
None. **No `ALTER TABLE` is needed**; `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged. Every watched table already has a primary key; the sum of the `version` column (raised by every save) finds changes. The `ports` table has no `version`, so the sum of its latitude, longitude, active flag and name and country lengths is used.

### How it works
- `JdbcChangeStampRepository.read()`: **one statement per second**, a row of 24 numbers: for alerts, incidents, help requests, chat messages, vessels, voyages, restricted areas and ports the row count, the highest id and the change sum. Each table is read once.
- `ChangeDetector` compares two stamps and names the changed groups (`ChangeSource`); each group maps to the event type the screens already listen to (`ALERTS` to `ALERT_RAISED`, `INCIDENTS` and `REQUESTS` to `INCIDENT_REPORTED`, `CHAT` to `CHAT_MESSAGE`, `VESSELS` to `VESSEL_MOVED`, `VOYAGES` to `VOYAGE_CHANGED`, `ZONES` to `ZONE_CHANGED`, `PORTS` to `PORT_CHANGED`).
- `ChangePoller` publishes those events through the same publisher, so `EventReload`, `LiveMapPanel` and the chat panels reload as they always did. The first reading of a session is only the baseline.
- **External events.** A polled event is `FleetEvent.external(...)` (`isExternal()`), with a `ChangeNotice` as payload; **`CHAT_MESSAGE` carries the new `ChatMessage`**, loaded by `ChatService.messagesAfter`, which applies the user's permissions (a Dispatcher sees every vessel, an operator only the assigned one, an Administrator is refused and simply gets no chat events). `FleetEventType` documents the payload rule.
- **The window that made a change hears about it once more** through the poller. The screens merge bursts into one reload (`EventReload`, 200 ms), so this is harmless.
- **Life cycle.** `AppContext.startChangePolling()` is called by `Main` after login; `AppContext.logout()` and `close()` stop it first. One poller per logged-in session, for every role.
- **Robustness (NFR-08).** A cycle is skipped if the previous probe is still running (the schedule is a fixed delay and there is a guard); the probe has a 5 s query timeout. A failing probe is logged **once per outage** (WARNING), the poller keeps trying, and when the database is back it goes on without a message to the user (one INFO line in the log). The baseline is kept during an outage, so changes made meanwhile are announced after it.

### Every listener of `FleetEvent` (audit for 20a)

| Listener | Events | What it does with an internal event | With an external (polled) event |
|---|---|---|---|
| `VoyageService` (subscribed in `AppContext`) | `ZONE_CHANGED`, `PORT_CHANGED` | Recalculates the affected voyages in a transaction; writes voyage history and audit entries; publishes `VOYAGE_CHANGED` | **Ignored** (`isExternal()`), so no second recalculation, no duplicate history or audit entries |
| `ConflictDetectionService` (subscribed in `AppContext`) | `VOYAGE_CHANGED`, `VESSEL_MOVED`, `ZONE_CHANGED` | Checks conflicts and raises or auto-resolves alerts through `AlertService` | **Ignored**, so no competing checks and no duplicate alerts |
| `EventReload` (six uses: Alerts tab, Dashboard, Incidents tab, recheck banner twice, voyage list) | per screen | Reloads the list through a background call | Reloads, as wanted; read-only |
| `ChatPanel` (Dispatcher) | `CHAT_MESSAGE` | Reloads when the message is about its vessel | Same; the payload is a real `ChatMessage` |
| `LiveMapPanel` | the map events | Refreshes the snapshot in the background | Same; read-only |

These are all the classes that implement `FleetEventListener` or subscribe to the publisher. Nothing else, including the audit hooks, the alert reminders and the simulation, listens to events: audit entries are written inside the service call that a user starts, never from an event. `ExternalEventsTest` shows that an external event makes neither service touch anything, and `TwoWindowsTest` shows it end to end on two contexts: no duplicate alert, no audit entry.

### Background jobs of a session, with two windows open (audit for 20a)

| Job | Where it runs | Finding | Action |
|---|---|---|---|
| Reminder heartbeat (`SimulationService.checkReminders`, every 30 s, FR-82) | In **every** window as soon as somebody is logged in | Before 20a it needed only a login, so an Operator or Administrator window raised and auto-resolved reminders too: Dispatcher work in a window that has no Dispatcher | **Fixed in 20a:** it runs only while a **Dispatcher** is logged in (`checkReminders` returns for other roles). Test: `SimulationControlTest.onlyADispatchersWindowRunsTheReminderCheck` |
| Simulated clock (FR-57) | Starts only through `SimulationService.start()`, which requires the Dispatcher role (NFR-11) | Only a Dispatcher window can run the clock, as wanted; it starts paused (FR-87); logout and close pause a Dispatcher's clock | None |
| Escalation | There is no separate job: the "escalation" of an unanswered help request is the reminder above | | None |
| Conflict checks | Run by `ConflictDetectionService` for events of **its own program** only (own clock steps, own progress updates, own zone changes) | An Operator's progress update is checked once, in the Operator window, as the operator's consequence; the Dispatcher window no longer repeats it (external events are ignored) | None |
| Change poller (new) | Every window, from login to logout | Read-only, one query a second | n/a |

**Known limits, not fixed in 20a** (they need a database-wide lock or a unique constraint, that is a table change, which was not asked for):
- **Two Dispatcher windows that both run the clock** would move every vessel twice per beat. Optimistic locking (FR-83) prevents corrupt data but not the doubled speed. Run the clock in one Dispatcher window only.
- **FR-44 across programs** is a check followed by an insert inside one transaction in each program. Two programs raising the very same alert within the same few milliseconds could still both insert it. With the 20a fixes the only remaining writers of the same alert are two Dispatcher windows (reminders every 30 s, offset by chance) or a Dispatcher's clock step and an Operator's update of the same vessel at the same instant. A unique key on the open condition would close it.

### Changed signatures and new members (catalog updated in this row)

| Class | Before | Now |
|---|---|---|
| `FleetEvent` | `new FleetEvent(type, payload)` | unchanged, plus `FleetEvent.external(type, payload)` and `isExternal()` |
| `VoyageService.onEvent`, `ConflictDetectionService.onEvent` | acted on every event | ignore external events |
| `SimulationService.checkReminders` | any logged-in user | Dispatcher only |
| `ChatRepository` | `findByVessel` | adds `findAfter(messageId)` |
| `ChatService` | `send`, `history` | adds `messagesAfter(messageId)` |
| `AppContext` | `start`, `logout`, `close` | adds `startChangePolling()` and `isPollingChanges()`; `logout` and `close` stop the poller |

New classes: `ChangeSource` (`domain.enums`), `ChangeStamp`, `ChangeStampRepository`, `JdbcChangeStampRepository` (`repository`, `repository.jdbc`), `ChangeNotice` (`observer`), `ChangeDetector`, `ChangePoller` (`service.sync`, new package).

### Tests
`FleetEventTest`, `ExternalEventsTest`, `SimulationControlTest` (reminders), `ChangeStampTest`, `JdbcChangeStampRepositoryTest` (H2), `ChatServiceTest` and `HibernateChatAndAuditRepositoryTest` (messages after), `ChangeDetectorTest`, `ChangePollerTest` (baseline, events, skipped cycle, one log line per outage, silent recovery, start and stop), `TwoWindowsTest` (two contexts on one database, the poller running for real). The probe SQL is tested on H2 in MySQL mode only; it uses plain aggregates, `COALESCE`, `CASE` and `CHAR_LENGTH`, which MySQL 8 also has.

### Not in this row
- The Vessel Operator screen (row 20b).

---

## Row 20b: Vessel Operator console (`feature/ui-operator-console`)

The second half of row 20 (see "Row 20a"): the Vessel Operator screen, on top of the change poller. Row 20 is ticked in the plan with this branch; the plan's branch cell says `feature/ui-operator-console` (it said `feature/ui-operator`).

### SRS check (before building)
- **FR-45:** "The Vessel Operator shall be able to report an incident for the assigned vessel by choosing a type and severity and entering a description. The system shall add the vessel's position and the time automatically."
- **FR-46:** "The Vessel Operator shall be able to send a help request for the assigned vessel, optionally linked to an incident." **The SRS names no description for a help request, and the table `assistance_requests` has none** (only `assistance_type`, `status`, `response_text`, `assigned_to`, ...). Decision (approved by the user): the form has the kind of help, the optional incident and an **optional note, sent as the first chat message linked to the request** (FR-48 allows messages "in the context of an incident or help request"). No table change.
- **FR-48:** messages are stored with sender and time; "an operator shall only see messages for the assigned vessel": `ChatService` already refuses another vessel's chat. **The Dispatcher's chat shows the note when the request is selected:** `ChatThread.select` picks the messages whose `assistanceRequest` is the selected row; tested in `ReportDraftsAndAssistanceFlowTest.theDispatchersChatShowsTheNoteWhenTheRequestIsSelected` and end to end in `OperatorFlowIntegrationTest`.
- **FR-51:** "view their own reports, current status and the Dispatcher's responses". "Own reports" are the incidents and help requests of FR-45 and FR-46 (row 14 decided that generated reports are not for operators), served by `IncidentService.myIncidents` and `myRequests`.
- **FR-58, FR-71, FR-80:** the form sends position, speed, remaining fuel and voyage status through `VoyageService.updateProgress`; ranges, the water check, "no active voyage" and the confirmation of an implausible jump stay in the service.
- **FR-60:** "only the assigned vessel and its voyage on the map": `MapService.snapshot` filters by role; the console adds nothing.
- **FR-85:** an account without a vessel, or with a retired one, logs in, sees an explanation and is offered no action.
- **NFR-02 and FR-43:** the screen reloads on events, so what a Dispatcher window does (answers, a clock step moving the vessel) appears within about a second through the 20a poller; what the operator does appears in the Dispatcher window the same way.

### Tables and columns
None. **No `ALTER TABLE` is needed**; `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Use case rename (diagram not edited here)
The use case "View own reports and dispatcher responses" of `docs/diagrams/FleetOps_UseCase.drawio` is renamed **"View own incidents, help requests and responses"**, so it is not mistaken for the generated reports of FR-61 (which Operators do not get). The user updates the `.drawio` label in the final document pass; the diagram file is not touched in this row.

### Changed signatures and new members (catalog updated in this row)

| Class | Before | Now |
|---|---|---|
| `VoyageService` | `updateProgress` for the operator's own vessel; no way to read the own voyage | adds `myActiveVoyage(): Optional<Voyage>` (Vessel Operator only, own vessel only; FR-85 message for an unlinked or retired vessel) |
| `OperatorConsole` | Phase 1: `-assignedVessel`, `reportIncident()`, `requestAssistance()`, `updateProgress()` | `OperatorConsole(OperatorServices, User)`, `-vessel`, `-voyage`, `reload()`; the three actions are realised by `IncidentForm`, `AssistanceForm`, `ProgressPanel`, which the console contains |
| `Main.roleViews` | the welcome page for Vessel Operators | `new OperatorConsole(operatorServices(app), user)`; `Main.operatorServices(app)` is new |
| `MainFrame -> OperatorConsole`, `RoleViews -> OperatorConsole` | drawn | realised through `Main.roleViews` |
| `OperatorConsole -> ChatPanel` | drawn | `OperatorConsole -> OperatorChatPanel`: the Dispatcher's `ChatPanel` is built for a selected `CaseRow` and has no general chat, which the operator needs |
| `LiveMapPanel` | no way for a screen to zoom to some points | `+fitTo(points): boolean` (display only), for the Operator's "Show my voyage" and the first view of the map |

### New classes
All in `ui.operator`, listed in the catalog: `OperatorServices`, `OperatorState`, `OperatorStatus`, `OperatorText`, `ProgressRequest`, `ReportDrafts`, `AssistanceFlow`, `StatusPanel`, `ProgressPanel`, `IncidentForm`, `AssistanceForm`, `ActionsPanel`, `MyReportsPanel`, `ReportDetailPanel`, `OperatorChatPanel`, `HintTextField`, `FieldRows`, `SplitLayout`, `OperatorDetails`, `VoyageProgress`, `OperatorConsole`. Reused from the Dispatcher screen (public): `CaseRow`, `ChatThread`, `Choice`, `IncidentText`, `DispatcherText`, `MapFormat`, so the wording of statuses, the docked sentences and the marker colours is the same on both sides.

### Behaviour decisions
- **Layout (reworked after the user's review: "panels are not adjustable, map space is small, chat and my reports are small, add more details").** Four areas behind dividers the operator can drag, each with one-click arrows that collapse a side completely (`JSplitPane`, one-touch expandable): on the left the "Vessel and voyage" card above a large map (the map gets about 60 % of the column); on the right the actions card above "My reports" and the chat (half each); left and right split about 45 : 55. The three forms are **tabs of one actions card** (`ActionsPanel`: Update progress, Report incident, Request assistance in red, mnemonics Alt+U, Alt+R, Alt+A), so they take the room of one form and leave the rest to the map, the reports and the chat; Request assistance is now a tab, not a dialog, and the incident form's button opens it. The mockup's tab strip names the same three tasks. The map's vessel card starts as its small chip because the details card already says the same (the operator can open it).
- **Map.** Shows only the operator's vessel (FR-60). On first load it selects the vessel and zooms to the vessel and the rest of its route (`LiveMapPanel.fitTo`, display only); "Show my voyage" above the map does it again; without a route it zooms to about 60 NM around the vessel. "Fit to water" still shows the whole region.
- **Vessel and voyage card (FR-34, FR-37, FR-51, FR-55).** Four sections, scrollable when the area is small. *Vessel:* position, when it was last reported, speed and heading, location ("At sea", "At port ...", inside a restricted area in amber), vessel status, and a chip in the marker colour of the map (FR-54). *Voyage:* route ("Doha → Manama"), departure, status as the Dispatcher sees it ("At destination - Muscat", "At port · waiting for a route", "Held · no route" in red), estimated arrival, distance, the distance still to go with a progress bar (`VoyageProgress`, from the drawn route and the position; display only), and a route check ("Clear: the route avoids every active restricted area", "No route available. The Dispatcher decides ...", "Overridden by the Dispatcher: reason"). *Fuel:* on board (with a bar when the tank size is known) and the voyage's fuel check (FR-37, red when short). *Active alerts:* the vessel's open and acknowledged alerts, critical ones in red. The blue docked sentence stays. Everything comes from the vessel, its voyage and the map snapshot (`OperatorDetails`); nothing new is loaded. It re-reads the vessel and voyage on `VESSEL_MOVED`, `VOYAGE_CHANGED`, `ALERT_RAISED`, `INCIDENT_REPORTED`, `ZONE_CHANGED` and `PORT_CHANGED`, and follows the map's snapshot for the marker, the route and the alerts.
- **Progress form (FR-58).** The position is never typed (CLAUDE.md): "Use current position", or "Pick on map" and a click on the map (the map goes into pick mode, the title says so, a click ends it). Speed and fuel start with the vessel's values and are not overwritten by a reload while the operator is typing. The voyage status offers Keep as it is, In transit and Held (what the service accepts). A jump the vessel could hardly have made (FR-80) is put to the operator with the service's own sentence and sent again confirmed. A vessel without an active voyage gets the service's message.
- **Incident form (FR-45).** The first entry of each choice only asks to choose, so nothing is chosen silently; the service says what is missing. Types MECHANICAL, MEDICAL, COLLISION_RISK, SECURITY, OTHER; severities LOW, MEDIUM, HIGH, CRITICAL (the schema's, not the alert scale). The vessel, position, time and voyage come from the account.
- **Help request (FR-46, FR-48).** Kinds TOWING, MEDICAL, FUEL_SUPPLY, ESCORT, OTHER. Only incidents that are not resolved can be linked. The request is saved with its alert in one transaction (row 12, NFR-07); the note is a second step. If the note is longer than a chat message, nothing is sent; if only the note fails, the operator is told the request was sent and to write the note in the chat. The incidents offered for linking are re-read each time the tab opens; after sending, the form clears itself and says "Your help request HELP-n was sent"; "Clear" empties it.
- **My reports (FR-51).** Incidents and help requests of the own vessel in one list, newest first: number (INC-14, HELP-6), type, severity, submitted, status (coloured), and the Dispatcher's response ("Waiting for the Dispatcher" while Open and unanswered). The heading sums them up ("3 reports · 2 not resolved · 1 waiting for an answer"). Next to the table, behind its own divider, the selected report's details: type, severity, status, submitted, closed, the incident a help request belongs to, what was reported, and the whole response, which the table can only show cut. It loads only when the operator has a usable vessel, so an unlinked account never gets an error dialog (FR-85), and reloads on `INCIDENT_REPORTED` events.
- **Chat (FR-48).** With a report selected it shows that report's messages (a help request's note first) and a new message is linked to it; with "Show all messages", or nothing selected, the vessel's whole history and a general message. A line under the input says where the next message goes ("... about HELP-6" or "... as a general message"). The operator's own messages ("You") are bubbles on the right in light green, the Dispatchers' on the left in light blue; the empty input shows a hint. It reloads on `CHAT_MESSAGE` events, also those the poller announces for other windows.
- **FR-85.** Not linked: "No vessel assigned" and the explanation; retired: "Your vessel is retired" and the explanation. Every form is disabled, the chat is closed and nothing is loaded. The screen checks again on every event; linking a vessel changes the vessel table, which the poller reports, so the screen shows the dashboard without a new login.
- **Thin Swing classes and permissions (NFR-11).** The panels call only the services in `OperatorServices`, in the background (`Background`, `UiKit.run`, NFR-03); errors go through `ErrorDialogs` (NFR-06, NFR-28). An operator can read and change only the vessel linked to the account because the services decide that, not the screen: `vesselOfOperator`, `myActiveVoyage`, `myIncidents`, `myRequests`, `reportIncident`, `requestAssistance`, `ChatService.send` and `history`, `updateProgress`, and the role filter of `MapService`.

### Tests
- Service: `VoyageServiceMyVoyageTest`.
- UI, pure: `OperatorStateTest`, `OperatorStatusTest`, `OperatorTextTest`, `ProgressRequestTest`, `ReportDraftsAndAssistanceFlowTest`.
- UI, pure: `OperatorDetailsTest`, `VoyageProgressTest`, `OperatorTextDetailsTest`. UI, panels: `StatusPanelTest`, `ProgressPanelTest`, `IncidentFormTest`, `AssistanceFormTest`, `MyReportsPanelTest`, `ReportDetailPanelTest`, `OperatorChatPanelTest`, `OperatorConsoleTest`, `OperatorLayoutTest` (four adjustable areas, the actions tabs and their mnemonics, the incident form opening the help tab with the unresolved incidents, Show my voyage, the details card); `LiveMapPanelFitTest`; `AppContextTest` (the services and the operator view).
- End to end on the real services and H2: `OperatorFlowIntegrationTest` (see below).

### Two pages (`feature/ui-operator-tabs`, follow-up after #31)
UI only: no service, rule or table change. The screen was too full for one page, so it became two tabs, keeping everything already there and the adjustable dividers.
- **"My vessel" (overview, mostly read-only).** Left: the vessel and voyage card (status, destination, ETA, distance, still to go, route check, the At port / docked text), the active alerts and the fuel panel. Top right: the map, opening on the vessel and its voyage, with Show my voyage (and the map's own Fit to water). Bottom right: "My reports" with the selected report's details and the Dispatcher's response. A slim bar on top: "Report incident" and "Request assistance" open the other page with that form selected.
- **"Report & update" (actions).** Left: the forms card (Update progress, Report incident, Request assistance) above the chat. The card is as tall as the open form, so the short progress form leaves no empty area and the chat gets the rest; the divider follows the form until the operator moves it (`SplitLayout.reapply`). Right: the map for "Pick on map".
- **One map, two places (decision of the user, recommended option).** The same `LiveMapPanel` moves into the page that is open (`MapHost`, as on the Dispatcher and Administrator screens). So selection, zoom and the vessel highlight never differ between the pages, only one map loads data, and the picked position has one home, the progress form. Leaving "Report & update" ends picking without changing the chosen position; the first time it opens, the map zooms to the voyage there too.
- **Badges.** `UnreadTracker` (pure, unit-tested) counts, from the reloads the services' and the poller's events cause: on "My vessel", reports whose status or Dispatcher response changed since the operator last opened that page (the operator's own new reports never count); on "Report & update", Dispatcher messages after the last one the operator saw. The title becomes "My vessel (n)" or "Report & update (n)"; opening the page clears it (the chat is on that page, so its messages are shown). The first load is only the baseline, so nothing counts at login.
- **Fuel panel (FR-33, FR-34).** On board, the reserve and the range in NM. The reserve is `FuelService.minimumReserveT()` and the range `FuelService.rangeNm(vessel)`: the same numbers and rules the Dispatcher's fuel check and diversion options use (0 when the fuel does not exceed the reserve, shown in red; "Unlimited" when the vessel burns no fuel). `FuelFacts` only words them, rounded as the Dispatcher's "Fuel range" line. Both methods need only a login, so `FuelService` was added to `OperatorServices` and nothing in the service changed. A setting that cannot be read leaves the two lines "not available" and is logged.
- **Dividers.** Both pages stay alive while the screen is open, so each keeps its own divider positions; a divider follows the window until the operator moves it. Mnemonics: Alt+M "My vessel", Alt+P "Report & update" (the forms keep Alt+U, Alt+R, Alt+A).
- **New classes:** `UnreadTracker`, `FuelFacts`. **Changed:** `OperatorConsole` (two pages, `MapHost`, badges, quick buttons), `OperatorServices` (+`fuel`), `StatusPanel` (`showFuel`), `ActionsPanel` (as tall as the open form), `SplitLayout` (`reapply`), `ProgressPanel` (`cancelPicking`), `MyReportsPanel` and `OperatorChatPanel` (`setOnLoaded`). **Tests:** `UnreadTrackerTest`, `FuelFactsTest`, `OperatorPagesTest` (pages and mnemonics, the map moving and picking ending, quick buttons, both badges, divider memory, the forms card height), additions to `StatusPanelTest`, `OperatorConsoleTest` and `AppContextTest`.

### Screenshots
`docs/screenshots/operator-my-vessel.png` (page 1), `operator-report-update.png` (page 2), `operator-tab-badge.png` (a Dispatcher message arrived: "Report & update (1)"), `operator-fuel-panel.png`, `operator-incident-form.png`, `operator-request-form.png`, `operator-reports-response.png`, `operator-chat.png`, `operator-no-vessel.png`. The one-page `operator-dashboard.png` was replaced by the two page shots.

### Not in this row
- Reminders and escalation, the clock and simulation controls stay with the Dispatcher; the operator has none of them.
- Test coverage gaps and the edge-case suite are row 21.

## Row 21: edge-case tests and coverage (`test/edge-cases-coverage`)

Tests, coverage and the test documents. The plan's branch cell said `test/edge-cases`; the branch is
`test/edge-cases-coverage` (user's choice). Row 21 is ticked with this branch.

### SRS check (before building)
- **NFR-29:** every behaviour of SRS 2.11-2.13 (FR-66..FR-89) that involves business logic needs a JUnit test. The
  mapping in `docs/TEST_TRACEABILITY.md` found at least one automated test for each; missing were real two-user
  tests of FR-83 for voyages and help requests, the FR-73 path "zone deleted while a voyage is Held", and the exact
  5-minute boundary of NFR-27. All are added.
- **NFR-19, NFR-20:** core logic covered, JaCoCo report with at least 70 percent lines of `service` and `domain`.
- **NFR-11:** "enforced in the service layer": now checked for every role-limited service method and every role.

### Tables and columns
None. **No `ALTER TABLE` is needed**; `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md` are unchanged.

### Changed signatures (catalog updated in this row; decision A of the user)
| Class | Before | Now |
|---|---|---|
| `AuthService` | `AuthService(users, hasher)`; the block of NFR-27 read `LocalDateTime.now()` | adds `AuthService(users, hasher, clock: Clock)`; the two-argument constructor keeps the system clock. `AppContext` passes its clock |
| `User` | `+isLocked(): boolean` (read the wall clock) | `+isLocked(now: LocalDateTime): boolean`; the block ends exactly at `lockedUntil` |

Behaviour is unchanged; the tests now check one nanosecond before and exactly at 5 minutes, also after a restart.

### Build (decision B of the user)
`pom.xml` gets a second JaCoCo `check` execution, `check-whole-project`: at least 70 percent lines of the whole
project (`coverage.project.minimum`), next to the existing service + domain rule. Both pass with a display and with
`-Djava.awt.headless=true` (numbers below).

### New tests
- `integration.FleetWorld` (test fixture): the whole application on H2 with the TA's adjusted fleet imported through
  `ImportService`; accounts for every role; every window a real `AppContext` with its own publisher on one shared
  `MutableClock` (moved to `testsupport` so all packages can use it).
- `ConcurrentUpdateIntegrationTest` (FR-83): alert, incident, help request, restricted area and voyage changed by two
  users at once; the second save is rejected, the first stands, a reload lets the second user act. For voyages the
  second user's change is committed between the first user's read and write (another thread, another connection).
- `PermissionMatrixIntegrationTest` (NFR-11): all 88 role-limited public service methods, each called by every role
  that must not use it: `AccessDeniedException` and every table unchanged (row counts and versions); nobody logged
  in is asked to log in for those and for the login-only methods. 264 generated tests.
- `FlowIntegrationTest`: a routed voyage sailed by the clock to completion (FR-23..25, FR-57, FR-59); the blocked
  strait with its critical alert, diversion options that avoid the zone (FR-90) and a diversion that auto-resolves
  the alert (FR-26..28, FR-75, FR-81); a zone deleted while a voyage is Held (FR-73, FR-20, FR-30); a help request
  alerted, reminded after 15 minutes (not at 15), answered and resolved with its alerts and audit history following
  (FR-46..52, FR-54, FR-82).
- `TimingIntegrationTest`: NFR-01 through `planVoyage` for every vessel with the strait blocked (limit 3 s); NFR-02
  through the change poller between two windows (limit one 1000 ms poll + 500 ms). The only integration tests that
  need real time; every wait is bounded.
- `SimulationIntegrationTest#aConflictInTheBeatWhereAVesselRunsOutOfFuelRollsBackAllOfThatVesselsChangesButNotTheOthers`:
  one transaction per vessel per beat, including the voyage hold, history entry and alert (FR-78, FR-83, NFR-07).
- `LayeringTest` (NFR-14): the imports of every main source file follow ui -> service -> repository -> domain.
  `ui.common.ErrorMessages` may import `java.sql.SQLException` only to recognise a lost connection (NFR-08).
- Reliability: `RestrictedAreaTest`, `VoyageListPanelTest#anEmptyListSaysSo` and `LoginFrameTest` no longer wait a
  fixed time or read the wall clock.

### Coverage (JaCoCo, `mvn clean verify`, 2026-11-22)
| Package | Lines (display) | Branches (display) | Lines (headless) | Below 70 %? |
|---|---|---|---|---|
| `domain` | 99.8 % (1052/1054) | 98.7 % | 99.8 % | no |
| `service` | 98.1 % (3406/3472) | 91.4 % | 98.1 % | no |
| `strategy` | 98.6 % (427/433) | 87.6 % | 98.6 % | no |
| `repository` | 94.3 % (597/633) | 87.7 % | 94.3 % | no |
| `security` | 96.1 % (49/51) | 96.8 % | 96.1 % | no |
| `observer` | 100 % (43/43) | 100 % | 100 % | no |
| `exception` | 96.8 % (61/63) | 65.0 % | 96.8 % | no |
| `ui` | 88.5 % (8038/9080) | 76.8 % | 84.9 % | no |
| root `com.fleetops` (`Main`, `AppContext`, `AppLogging`) | 60.6 % (151/249) | 46.2 % | 60.6 % | **yes** |
| **Whole project** | **91.7 % (13824/15078)** | **82.7 %** | **89.5 %** | no |
| `service` + `domain` (NFR-20) | 98.5 % | | 98.5 % | no |

The root package is below 70 % because of `Main` (81 of its 98 missed lines): `main`, `start`, `showLogin`,
`showMain`, `logout` and `exit` open the real Swing windows and connect to MySQL through `config.properties`, so a
test needs a display, a database and a way to stop `System.exit`. `AppContext`'s missed lines are mostly `fromConfig()`
(MySQL). The parts of `Main` that can run without a window (`roleViews`, `adminServices`, `dispatcherServices`,
`operatorServices`) are covered through `AppContextTest`. `repository` was 95.3 % on `main` only because that checkout
has `config.properties`, so `MySqlConnectionTest` also covered `DatabaseManager.fromConfig`. The largest uncovered UI
code is painting detail in `MapPainter` and `LiveMapPanel` and dialog branches of the Administrator tabs (checked by
`docs/TEST_PLAN.md`). Before row 21: 1950 tests, 91.7 % lines; after: 2236 tests, 91.7 % lines (the new tests mostly
check behaviour the unit tests already ran, end to end).

### Findings (reported to the user; production code not changed in this row)
1. **FR-83, voyages edited from a stale screen (fixed on `fix/voyage-stale-edit`, see the last section).** `VoyageService` actions take only the voyage id and read the voyage
   again in their own transaction, so two overlapping saves are rejected, but a Dispatcher acting on a screen copy
   older than another Dispatcher's change overwrites it without "please reload" (shown with a throwaway test: Dina's
   edit from version 0 replaced Dave's new destination). Status changes stay guarded by their rules. Proposed fix: an
   `expectedVersion` parameter on the Dispatcher's voyage actions (as `AlertService` and `IncidentService` have), the
   planner sending the version it shows and answering "This voyage was changed by someone else. Please reload."
2. **NFR-11, clock actions (fixed on `fix/clock-actions-role`, see the last section).** `VoyageService.completeArrival`, `holdOutOfFuel`, `holdAtSafePoint`,
   `arriveIfAtDestination` and `SimulationService.tick` need only a login (row 13: "the clock acts as the system").
   Only the clock calls them and only a Dispatcher can start it, but an Operator or Administrator calling them could
   complete or hold another vessel's voyage or move the fleet. Proposed fix: the four methods require the Dispatcher
   role and `tick()` does nothing for other roles, like `checkReminders`.

### Known limits of the tests
- Domain timestamps (`createdAt`, `reportedAt`, `updatedAt`, ...) use the system clock; tests compare them only with
  before/after brackets or relative offsets of at least 20 seconds, never with exact times.
- `TwoWindowsTest`, `OperatorFlowIntegrationTest` and `TimingIntegrationTest` run the real 1-second poller and wait a
  whole cycle for its baseline; their waits are bounded (at most 5 s).
- Skipped without a display (`GraphicsEnvironment.isHeadless()`): `LoginFrameTest` (9), `FirstAdministratorDialogTest`
  (7), `MainFrameTest` (7), `WrappedLabelTest` (2), `EventReloadTest` (1: `itListensOnlyWhileTheComponentIsShown`).
  Skipped without `src/main/resources/config.properties`: `MySqlConnectionTest` (2).

## Rows 22 and 23: README, JavaDoc and final review (`chore/final-polish`, PR #34)

Both rows on one branch (user's choice); the plan's branch cells say so. **No table change, no `ALTER TABLE`.**

### Behaviour change (small, row 23)
- **`DatabaseManager.fromConfig`** reads `config.properties` as **UTF-8** through a `Reader` and ignores a leading
  **byte-order mark**. Before, `Properties.load(InputStream)` decoded ISO-8859-1: a file saved by a Windows editor as
  "UTF-8 with BOM" hid `db.url` behind the mark (start-up failed with "setting missing"), and a non-ASCII password was
  read wrongly. It also follows the CLAUDE.md rule that every file read names UTF-8. Test:
  `DatabaseManagerTest#fromConfigReadsAUtf8FileWithAByteOrderMark` (resource saved with a BOM). The public signature
  is unchanged.

### Code clean-up (no behaviour change, row 23)
- Two unused imports in `ChatService`; a JavaDoc line attached to nothing in `DispatcherDashboard`; four unchecked
  casts in `IncidentForm` and `AssistanceForm` replaced by `JComboBox.getItemAt(getSelectedIndex())` (null without a
  selection, as before).
- Explicit, documented no-argument constructors for `MeasureModel`, `OverlayState`, `UnreadTracker` and `UiKit.Form`
  (they had the implicit default constructor).

### Build (row 22)
- `maven-javadoc-plugin` gets `-Xmaxwarns 10000`: the tool stopped at 100 warnings, which hid the real count.
  `mvn javadoc:javadoc` failed on an unknown tag (`<port>` in `DispatcherText`); it now passes with 0 errors and 456
  warnings, all on members of `ui` classes (every `ui` class has a class comment). The other packages have none.

### Documents (rows 22 and 23)
- `README.md` rewritten (requirements, database and user, configuration without secrets, build and run, tests and
  JaCoCo, first start, roles, demo scripts, packages, extensions, known limits, Windows notes, Java note).
- `docs/ARCHITECTURE.md` brought in line with the code: packages added since Phase 1 (`service.sync`, `AccessControl`,
  `UnitOfWork`, the newer exceptions and UI classes), the real event listeners, Unit of Work, the eight tables with a
  `version` column, Jackson also reading the bundled map labels, JPA annotations on the domain entities, the start-up
  sequence, the refused original fleet file, the scheduled executors.
- `docs/CLASS_CATALOG.md`: entries for the 14 public classes it never mentioned (`AccessControl`,
  `AccessDeniedException`, `AppLogging`, `FleetFile`, `FleetFileReader`, `GeoPolygon`, `PolygonWktConverter`,
  `ErrorDialogs`, `FixedWidthPanel`, `Html`, `LogoBadge`, `RoleLabels`, `StartupWindow`, `WrappedLabel`).
- `docs/TEST_TRACEABILITY.md`: NFR-17 checked by the JavaDoc build; NFR-18 marked a real gap.
- `docs/FINAL_CHANGE_LIST.md` (new): what to update in the Phase 1 SRS, ERD, class and package diagrams and Design
  Document.

### Review results (row 23)
- **Secrets:** none in the files or the history; `config.properties` is ignored; the example's placeholders are used
  nowhere as defaults (a missing `db.password` is the empty string).
- **Left as they are (reported):** 59 javac `-Xlint:all` warnings (45 `this-escape` in Swing constructors, 13 `serial`,
  1 Hibernate `DATASOURCE` deprecation); the row 21 findings FR-83 (voyage edits from an older screen) and NFR-11
  (clock-only voyage methods), documented as known limits by the user's decision; **NFR-18** (all commits under one
  author name), a team matter.
- **Fresh clone:** `mvn clean verify` on a clone of the branch without `target/` or `config.properties`: 2237 tests,
  0 failures, 2 skipped (`MySqlConnectionTest`), both coverage checks met.
- **Java 17:** re-checked on 2026-11-27, all 276 main and 229 test files compile at `--release 17` with zero errors.
- **Migrations:** M004 confirmed applied on the local database by the user (2026-11-27); every migration M001-M004 is
  now applied there.

## Mockup gaps closed (`feature/admin-ui-mockup-gaps`, approved extensions)

On the user's request of 2026-11-28 the four items "Not built" in the tables above were built. None changes a table.
They are approved extensions under the rule "new requests that contradict the SRS" (listed in `CLAUDE.md`).

- **Audit Log tab (extends NFR-13).** `AuditLogRepository.findRecent(type, limit)` (Hibernate and JDBC, newest first,
  `type` optional) and `AuditService.recent(type, limit)` (Administrator only, at most `MAX_LISTED` = 1000 entries). The
  log stays append-only. The tab (`AuditLogTab`, texts in `AuditText`) shows time, user, record, action, old and new
  value, with a record-kind filter, a "Show last" limit and Refresh.
- **Status bar.** `StatusService.current()` (any logged-in user) gives `Status(clockRunning, clockSpeed, activeAreas,
  databaseReachable)`. The clock is the one of this program window, because `SimulationService` lives in each program;
  a window that does not run the clock shows "Paused". The database state is `ChangePoller.isDatabaseReachable()` (the
  poller reads the database every second while somebody is logged in); if counting the active areas fails, the bar
  shows "unknown" and "not reachable". `StatusBar` reads it in the background every 2 s while it is on screen.
  `MainFrame` has a second constructor that takes the service; without it there is no bar (tests, placeholders).
- **Save as Inactive (extends FR-17, FR-19).** `RestrictedAreaService.createArea(name, description, risk, vertices,
  active, confirmed)`; the old signature creates an active area. An inactive area skips the overlap rule, which is
  checked when it is activated (as for an edit of an inactive area); FR-66 still lists the vessels inside, because
  FR-66 says "creates", so the button does not skip the confirmation (the reason it was left out in row 7). Offered for
  a new area only; an existing area is activated and deactivated with its own button.
- **Vessels inside (extends FR-66).** `RestrictedAreaService.vesselsInsideByArea()` counts, for every area, the
  non-retired vessels with a position inside its polygon (the same test as FR-66). The column sits before Description;
  a count above zero is written in the error colour.
- **Tests:** `AuditServiceTest`, `JdbcAuditLogRepositoryTest`, `HibernateChatAndAuditRepositoryTest`, `AuditTextTest`,
  `AuditLogTabTest`, `AdminPanelTest`, `StatusServiceTest`, `StatusBarTest`, `MainFrameTest`, `ChangePollerTest`,
  `RestrictedAreaServiceTest`, `AreasTabTest`.
## FR-83 for voyage actions (`fix/voyage-stale-edit`)

Closes finding 1 of row 21, on the user's request of 2026-11-28 (a bug fix of an SRS requirement, not an extension).

- **Service:** every Dispatcher action on a voyage (`editVoyage`, `start`, `hold`, `cancel`, `overrideRoute`, `divert`,
  `recalculate`, `requestExitRoute`, `exitAndHold`) has an overload with `expectedVersion` after `voyageId`, as
  `AlertService` has. If the stored voyage has another version, `ConcurrentUpdateException("voyage")` is thrown inside
  the transaction before anything is changed. The old signatures stay and delegate with a "no check" value, for callers
  without a screen copy (the clock, `recalculateUnfinished`, tests).
- **Screens:** the Voyages tab (detail panel, the no-route box, the planner's "Save changes") and the FR-73 banner send
  the version of the voyage they show. A stale copy gives "This voyage was changed by someone else. Please reload." and
  the list reloads after OK (the wording and `RecordAction` of the Alerts tab).
- **Tests:** `VoyageServiceStaleCopyTest` (every action rejected and nothing written), the integration test of two
  Dispatchers on one voyage in `ConcurrentUpdateIntegrationTest`, and `VoyageDetailPanelTest` (version sent).

## Audit entries for restricted-area changes (`feature/area-audit-entries`, approved extension)

The Audit Log tab showed nothing for restricted areas, because only a merge was audited. On the user's report of
2026-11-28, every change of an area is now audited (extends NFR-13; no table change, the type `RESTRICTED_AREA` exists).

- `RestrictedAreaService.createArea` (`CREATE`, new value "name (active)" or "name (inactive)"), `update` (`UPDATE`, old and
  new value "name, RISK, n corners"), `setActive` (`ACTIVATE` / `DEACTIVATE`, "INACTIVE" to "ACTIVE" and back) and `delete`
  (`DELETE`, old value the name) save the area and write the entry in **one transaction** (NFR-07); the zone-change event is
  published after the commit. Refused changes and changes that change nothing (an area already in the wanted state) write
  no entry, as everywhere else.
- Older changes are not in the log: they were made before this branch, and nothing records them.
- The merge still writes its single `MERGE` entry.

## JavaDoc: no warnings left (`docs/javadoc-ui-members`)

Closes the last JavaDoc item of rows 22 and 23 (456 warnings on `ui` members), on the user's request of 2026-11-28.
`mvn javadoc:javadoc` now reports **0 warnings** (it was 467 after the Audit Log tab and the status bar were added).

- **What the warnings were:** 423 were "no comment" on the non-transient private fields of Swing classes. Swing
  components are `Serializable`, so the tool lists those fields in the serialized form and wants a comment on each. The
  rest were 35 comments that had only tags and no sentence ("no main description") and 9 missing `@param` tags.
- **What was done (comments only, no code change):** a one-line comment on each field, worded from its type and name
  (`The "Start" button.`, `The vessel combo box.`, `The ports shown in the table.`, `Whether running.`), a first sentence
  for the 35 tag-only comments (record constructors, `CaseActions`, `MapFormat`, `MapStyle`, `VoyageFilter`, ...), and
  the `@param` tags of `UiKit` and of the `audit` component of `AdminServices`.
- **Limit:** the field comments say what a field is, not why it exists; the class comments still carry the reasoning.
## FR-82: highlight only the requests created while no Dispatcher was logged in (`fix/help-request-login-highlight`)

Closes the FR-82 simplification of row 19b, on the user's request of 2026-11-28 (a fix of an SRS requirement, not an extension).
**This branch changes a table: migration M005**, see `docs/DB_MIGRATIONS.md`; the `ALTER TABLE` is for the user to run.

- **Column:** `users.last_seen_at DATETIME NULL`: the last moment a Dispatcher's window was open. It is not mapped by
  Hibernate and written only by `JdbcPresenceRepository`, so it takes no part in optimistic locking (FR-83) and the
  heartbeat never conflicts with an edit of the account. The change poller does not watch `users`, so it causes no events.
- **Who writes it:** `PresenceService` listens to `AuthService` (new `SessionListener`): at a Dispatcher's login, every 30 s
  through the reminder heartbeat (`SimulationService.setDispatcherBeat`, only while a Dispatcher is logged in) and at logout.
- **What the notice counts:** at login `PresenceService` remembers the latest `last_seen_at` of any Dispatcher
  (`previousPresence`). `IncidentService.countWaitingHelpRequests` counts Open help requests created after it. If no
  presence is known (first Dispatcher ever, or the column is missing) every open request counts, the old reading.
- **A Dispatcher who is there right now:** if the latest presence is at most 45 s old (one and a half heartbeats), another
  Dispatcher is logged in, nothing was missed and the time is taken as now. A window closed without logging out is noticed
  to be gone only after those 45 s (a request made in that gap is not highlighted); a request made in the last seconds
  before such a window closed is highlighted although a Dispatcher was there. Both gaps are shorter than a minute.
- **Without the migration:** the presence calls fail, a warning is logged and the notice counts every open request. Login,
  logout and the heartbeat are not affected.
- **Tests:** `PresenceServiceTest`, `JdbcPresenceRepositoryTest`, `AuthServiceTest`, `SimulationControlTest`,
  `IncidentServiceAlertFollowUpTest`, and `PresenceIntegrationTest` (real application and database).
## NFR-11 for the clock's methods (`fix/clock-actions-role`)

Closes finding 2 of row 21, on the user's request of 2026-11-28 (a fix of an SRS requirement, not an extension).

- `VoyageService.completeArrival`, `arriveIfAtDestination`, `holdOutOfFuel` and `holdAtSafePoint` now require the
  Dispatcher role (`AccessDeniedException` for others, `AuthenticationException` for nobody). They are called only by
  the clock, which a Dispatcher alone can start (FR-57) and which is paused when that Dispatcher logs out, so the clock
  keeps working as before.
- `SimulationService.tick()` does nothing unless a Dispatcher is logged in, as `checkReminders` already did: a beat in an
  Administrator or Operator window cannot move a vessel or complete a voyage. It returns quietly instead of throwing,
  because the clock thread calls it on a timer and a logout can race with a beat.
- The row 13 decision "the clock acts as the system" is replaced by "the clock acts for the Dispatcher who runs it".
- **Tests:** `PermissionMatrixIntegrationTest` lists the four methods as Dispatcher-only (92 role-limited methods now),
  `VoyageServiceClockActionsTest`, `SimulationTickTest`.

## Test tags, profiles and coverage runs (`chore/test-tags-and-coverage`)

On the user's request of 2026-11-28 ("I am not able to run JUnit tests, I want to see the coverage and to add tags for
different purposes"). No production code and no table changed.

- **Tags:** one category tag on each of the 215 test classes: `unit` (131), `integration` (37), `ui` (46), `architecture`
  (2). A class is `integration` if it uses the test database or the whole application, `ui` if it uses Swing components or
  the event thread, `architecture` if it reads the sources, otherwise `unit`. Logic-only tests in the `ui` packages (texts,
  layout, filters) are `unit`. `TestTagsTest` fails the build when a class has no category tag or has two.
- **Profiles in `pom.xml`:** `unit`, `integration`, `ui`, `architecture` and `fast` (`unit | architecture`) set the surefire
  property `groups`. They also set `coverage.check.skip`, which the two JaCoCo `check` executions read: a part of the suite
  cannot reach the 70% minimums of NFR-20, so only the full run enforces them. The report is written on `verify` either way.
- **Running:** `scripts/test.ps1` (category, `-Coverage`, `-Open`, `-Test`), the Maven wrapper (`mvnw`, `mvnw.cmd`, Maven 3.9.14,
  no `mvn` on the PATH needed) and shared IntelliJ run configurations in `.run` (Maven goals, so the pom's JVM options
  apply). `.idea` stays untracked; `.run` is tracked.
- **Why a plain IDE run can fail:** the pom hands surefire `-XX:+EnableDynamicAgentLoading` (Mockito attaches an agent on
  newer JDKs) and the JaCoCo agent. IntelliJ's own JUnit runner ignores both; the Maven run configurations, or the setting
  "Delegate IDE build/run actions to Maven", use them.
- **Not verified:** the `.run` files were written by hand from the IntelliJ format; I could not open IntelliJ here. If one
  does not appear, create the same configuration once through *Run > Edit Configurations > Maven* with the command line
  from its name (for example `test -Punit`).

## Comments cut down to one line (`chore/simplify-comments`)

On the user's request of 2026-12-04 ("remove all the comments, just simple one line comments where necessary").
Comments and unused imports only: the code of every Java file is otherwise unchanged. No table change.

- **JavaDoc:** public and protected classes, methods and packages keep one summary line (NFR-17). All tags
  (`@param`, `@return`, `@throws`) and longer explanations are gone, as is JavaDoc on fields, on non-public and test
  classes and on overriding methods.
- **Inline comments:** only the ones that explain something the code does not say are left, each on one line.
- **Other files:** `schema.sql`, the demo scripts, `pom.xml`, `hibernate.cfg.xml`, `config.properties.example`,
  `scripts/test.ps1` (its `Get-Help` text is gone), `.gitignore` and `.gitattributes`. The Maven wrapper scripts keep
  their Apache licence header.
- **Replaces** the "0 JavaDoc warnings" result of `docs/javadoc-ui-members`: the JDK `javadoc` tool now reports about
  3,370 doclint warnings and no errors.
- **Older notes** in this file that say "the class comments carry the reasoning" refer to the history before this branch.

## Phase 1 documents updated to version 2 (`docs/final-design-update`)

The changes listed in `docs/FINAL_CHANGE_LIST.md` were applied to the Phase 1 documents on 2026-12-08.

- **SRS** (`docs/SRS.md` and `docs/FleetOps_SRS.docx`): new rows FR-90 (diversion options), FR-91 (edit ports) and FR-92 (Measure tool); new wording for FR-04, FR-19, FR-22, FR-23, FR-27, FR-29, FR-30, FR-43, FR-53, FR-56, FR-66, FR-72, NFR-05 and NFR-13; traceability lines for FR-90 to FR-92; a new section 1.5 lists the changes. The Word file asks to refresh its table of contents when opened.
- **ERD**: the columns of M001 to M005 (`vessels.code`, `vessels.position_updated_at`, `ports.code`, `users.last_seen_at`, the nullable fuel columns and `ports.country`) and the new `audit_log.entity_type` values.
- **Use case diagram**: user accounts with passwords, port editing, restricted areas with editing, merging and re-checking voyages, the audit log, the Operator's own reports, "Offer diversion options" included by the no-route use case, and "Measure distance on the map" (FR-92) for the Administrator and the Dispatcher.
- **Class diagram**: page 1 keeps the Phase 1 layout with every class brought up to date from `docs/CLASS_CATALOG.md` (grey: Phase 1 relationships, blue: added ones); pages 2 to 7 show the classes added since Phase 1, one page per package group, with a list of their relationships to classes on other pages.
- **Package diagram**: drawn again from the source tree, with the sub-packages and their dependencies.
- **Design Document** (`docs/FleetOps_Design_Doc.docx`): the pictures of the four diagrams, with all seven class diagram pages, and a new section 5 "Design Decisions and Patterns" with the text of `docs/FINAL_CHANGE_LIST.md` (d).

No code or table changes.

## Release 1.0.0 (`chore/release-1.0.0`)

- **Version** 1.0.0 (was `1.0-SNAPSHOT`); tag `v1.0.0` on `main` after the merge.
- **Runnable jar.** The maven-shade-plugin builds `target/fleetops-1.0.0-app.jar` in the `package` phase: every library inside, `Main-Class: com.fleetops.Main`, and `Class-Path: ./` so the jar reads a `config.properties` placed next to it (the settings are read from the class path, as before). `config.properties` itself is left out of the jar, so credentials never reach a published file. The plain `fleetops-1.0.0.jar` is unchanged.
- **Start-up message.** A missing `config.properties` now says to put it next to the jar, or in `src/main/resources` when running from the source code (`DatabaseManagerTest#fromConfigExplainsAMissingFile`).
- Checked by hand: the jar opens the sign-in window on the local MySQL database with `config.properties` next to it, and shows the start-up error dialog (no stack trace, NFR-28) without it.

No table or SRS changes.
