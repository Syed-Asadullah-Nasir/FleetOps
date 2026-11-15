# Class Catalog

Generated from `docs/diagrams/FleetOps_ClassDiagram.drawio`. Class names, attributes and method signatures are the contract: implement them as drawn (Java 26, package `com.fleetops.*` as in `docs/ARCHITECTURE.md`).

> **Change in row 6 (fleet import), not yet drawn in the class diagram:** `Vessel.code` and `Port.code` (the IDs from the fleet file, FR-07 and FR-86) and `findByCode` on both repositories were added; `Vessel.fuelCapacityT` and `Vessel.fuelBurnPerNm` became `Double` because they may be unknown (a null burn rate means the system default is used, FR-33).

## AdminPanel

- `-userTable: JTable`
- `-vesselTable: JTable`
- `-draftVertices: List<GeoPoint>`
- `+saveUser(): void`
- `+drawRestrictedArea(): void`
- `+saveSnapshot(): void`
- `+importFleetData(): void`

## Alert

- `-alertId: int`
- `-type: AlertType`
- `-severity: AlertSeverity`
- `-message: String`
- `-status: AlertStatus`
- `-createdAt: LocalDateTime`
- `-handledBy: User`
- `-handledAt: LocalDateTime`
- `-resolutionNote: String`
- `-version: int`
- `+acknowledge(user: User): void`
- `+resolve(user: User, note: String): void`

## AlertPanel

- `-alertTable: JTable`
- `+onAcknowledge(): void`
- `+onEvent(fleetEvent: FleetEvent): void`

## «interface» AlertRepository

- `+findOpen(): List<Alert>`
- `+findByVessel(vesselId: int): List<Alert>`

## AlertRule

- `-ruleId: int`
- `-alertType: AlertType`
- `-threshold: double`
- `-enabled: boolean`
- `-severity: AlertSeverity`
- `-updatedBy: User`

## AlertService

Defaults when no rule is stored: critical for NO_ROUTE, VESSEL_IN_RESTRICTED_AREA and HELP_REQUEST_REMINDER, warning for the others; approach distance 5 NM and reminder time 15 minutes (the thresholds of those two rules). Acknowledge and resolve comments go into `resolution_note` ("Acknowledged: …; Resolved: …").

- `+AUTO_RESOLVED: String = "auto-resolved"`
- `+raise(alert: Alert): Optional<Alert>` (empty if the rule is disabled or the same condition is still open)
- `+raiseCritical(alert: Alert): Optional<Alert>` (always critical, FR-78; the rule still decides whether the type is raised)
- `+acknowledge(alertId: int, expectedVersion: int, comment: String): void`
- `+resolve(alertId: int, expectedVersion: int, comment: String): void`
- `+autoResolve(vessel: Vessel, noLongerHolds: Predicate<Alert>): List<Alert>`
- `+listAlerts(type: AlertType, severity: AlertSeverity, vesselId: Integer, status: AlertStatus): List<Alert>`
- `+listRules(): List<AlertRule>`
- `+updateRule(type: AlertType, enabled: boolean, severity: AlertSeverity, threshold: Double): void`
- `+approachDistanceNm(): double`
- `+reminderMinutes(): double`
- `+remindUnansweredHelpRequests(now: LocalDateTime): List<Alert>`

## «enumeration» AlertSeverity

- `INFORMATION`
- `WARNING`
- `CRITICAL`

## «enumeration» AlertStatus

- `OPEN`
- `ACKNOWLEDGED`
- `RESOLVED`

## «enumeration» AlertType

- `RESTRICTED_AREA_CONFLICT`
- `LOW_FUEL`
- `VESSEL_IN_RESTRICTED_AREA`
- `NO_ROUTE`
- `INCIDENT`
- `HELP_REQUEST`
- `APPROACHING_RESTRICTED_AREA`
- `HELP_REQUEST_REMINDER`

## AssistanceRequest

- `-requestId: int`
- `-requestedBy: User`
- `-assignedTo: User`
- `-assistanceType: AssistanceType`
- `-status: IncidentStatus`
- `-createdAt: LocalDateTime`
- `-response: String`
- `-closedAt: LocalDateTime`
- `-version: int`

## «interface» AssistanceRequestRepository

- `+findOpen(): List<AssistanceRequest>`
- `+findByVessel(vesselId: int): List<AssistanceRequest>`

## «enumeration» AssistanceType

- `TOWING`
- `MEDICAL`
- `FUEL_SUPPLY`
- `ESCORT`
- `OTHER`

## «enumeration» AuditEntityType

- `USER`
- `ALERT`
- `INCIDENT`
- `ASSISTANCE_REQUEST`
- `VOYAGE`
- `RESTRICTED_AREA`

## AuditLog

- `-auditId: int`
- `-user: User`
- `-entityType: AuditEntityType`
- `-entityId: int`
- `-action: String`
- `-oldValue: String`
- `-newValue: String`
- `-loggedAt: LocalDateTime`

## «interface» AuditLogRepository

- `+findByEntity(type: AuditEntityType, id: int): List<AuditLog>`

## AuditService

- `+record(user: User, type: AuditEntityType, id: int, action: String): void`
- `+record(user: User, type: AuditEntityType, id: int, action: String, oldValue: String, newValue: String): void`
- `+history(type: AuditEntityType, id: int): List<AuditLog>`

## AuthenticationException


## AuthService

- `+login(username: String, password: String): User`
- `+logout(): void`
- `+currentUser(): User`
- `-registerFailure(user: User): void`

## ChatMessage

- `-messageId: int`
- `-body: String`
- `-sentAt: LocalDateTime`

## ChatPanel

- `-messageList: JList`
- `-inputField: JTextField`
- `+onSend(): void`
- `+onEvent(fleetEvent: FleetEvent): void`

## «interface» ChatRepository

- `+findByVessel(vesselId: int): List<ChatMessage>`

## ChatService

The sender is the logged-in user. A Dispatcher may use the chat of any vessel, a Vessel Operator only the chat of the assigned vessel. A message belongs to at most one incident or one help request of the vessel. `CHAT_MESSAGE` is published for each new message.

- `+MAX_MESSAGE_LENGTH: int = 2000`
- `+send(vesselId: int, body: String, incidentId: Integer, requestId: Integer): ChatMessage`
- `+history(vesselId: int): List<ChatMessage>` (oldest first)

## ConfirmationRequiredException

A progress update moves the vessel farther than its speed allows in the elapsed time (FR-80); nothing was saved.

- `-distanceNm: double`
- `-limitNm: double`
- `+ConfirmationRequiredException(distanceNm: double, limitNm: double)`
- `+getDistanceNm(): double`
- `+getLimitNm(): double`

## ConcurrentUpdateException

- `-entityName: String`

## ConflictDetectionService

Implements `FleetEventListener`: checks a voyage and its vessel on `VOYAGE_CHANGED`, a vessel on `VESSEL_MOVED`, everything on `ZONE_CHANGED`. Each check raises the alerts that hold and auto-resolves the rest. An out-of-fuel alert (message starting with `OUT_OF_FUEL_PREFIX`) is only resolved once the vessel has fuel again.

- `+OUT_OF_FUEL_PREFIX: String = "Out of fuel: "`

- `+checkVoyage(voyage: Voyage): List<Alert>`
- `+checkVessel(vessel: Vessel): List<Alert>`
- `+isInsideZone(point: GeoPoint): boolean`
- `+checkAreaChange(area: RestrictedArea): List<Alert>`
- `+onEvent(fleetEvent: FleetEvent): void`

## DatabaseManager

- `-dataSource: DataSource`
- `+getConnection(): Connection`
- `+begin(): void`
- `+commit(): void`
- `+rollback(): void`

## DivertOption

A port a voyage can be diverted to (FR-28); a record in `service.voyage`.

- `-port: Port`
- `-route: RouteResult`
- `-fuel: FuelCheck`
- `+selectableWithoutOverride(): boolean` (false if the fuel cannot reach the port, FR-79)

## DispatcherDashboard

- `-fleetTable: JTable`
- `+refreshFleet(): void`
- `+openPlanner(): void`
- `+controlClock(): void`
- `+respondToIncident(): void`

## DistanceBasedFuelStrategy

- `-defaultBurnPerNm: DoubleSupplier`
- `+DistanceBasedFuelStrategy(defaultBurnPerNm: DoubleSupplier)`
- `+estimateFuel(route: RouteResult, vessel: Vessel): double`

## ExitRouteStrategy

- `-builder: RouteGraphBuilder`
- `-next: RouteStrategy`
- `+ExitRouteStrategy(builder: RouteGraphBuilder, next: RouteStrategy)`
- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult`
- `-nearestSafePoint(geometry: RouteGeometry, point: GeoPoint): GeoPoint`

## FleetEvent

- `-type: FleetEventType`
- `-payload: Object`
- `-timestamp: LocalDateTime`
- `+getType(): FleetEventType`
- `+getPayload(): Object`

## «interface» FleetEventListener

- `+onEvent(fleetEvent: FleetEvent): void`

## FleetEventPublisher

- `-listeners: List<FleetEventListener>`
- `+subscribe(fleetEventListener: FleetEventListener): void`
- `+unsubscribe(fleetEventListener: FleetEventListener): void`
- `+publish(fleetEvent: FleetEvent): void`

## «enumeration» FleetEventType

- `ALERT_RAISED`
- `VESSEL_MOVED`
- `VOYAGE_CHANGED`
- `INCIDENT_REPORTED`
- `CHAT_MESSAGE`
- `ZONE_CHANGED`

## FleetOpsException

- `-message: String`
- `+getMessage(): String`

## FuelCheck

Result of a fuel check (FR-34, FR-35, FR-37); a record in `service.voyage`. Sufficient when the fuel on board covers the estimate plus the reserve.

- `-estimateT: double`
- `-reserveT: double`
- `-onBoardT: double`
- `+requiredT(): double`
- `+isSufficient(): boolean`
- `+shortfallT(): double`

## FuelService

The fuel settings are stored in `system_settings` under `fuel.burn.default.t_per_nm` and `fuel.reserve.min.t`; without a stored value 1.0 t/NM and 100 t apply. Only the Administrator changes them.

- `-strategy: FuelStrategy`
- `-settings: SettingsRepository`
- `+estimate(route: RouteResult, vessel: Vessel): double`
- `+check(route: RouteResult, vessel: Vessel): FuelCheck`
- `+isSufficient(route: RouteResult, vessel: Vessel): boolean`
- `+requireFuelOnBoard(vessel: Vessel): void`
- `+defaultBurnPerNm(): double`
- `+minimumReserveT(): double`
- `+setDefaultBurnPerNm(tonsPerNm: double): void`
- `+setMinimumReserveT(tons: double): void`
- `+setStrategy(fuelStrategy: FuelStrategy): void`

## «interface» FuelStrategy

- `+estimateFuel(route: RouteResult, vessel: Vessel): double`

## GeoPoint

- `-lat: double`
- `-lng: double`
- `+distanceNmTo(other: GeoPoint): double`

## HibernateAlertRepository


## HibernateAssistanceRequestRepository


## HibernateAuditLogRepository


## HibernateChatRepository


## HibernateIncidentRepository


## HibernatePortRepository


## HibernateRepository

- `#sessionFactory: SessionFactory`
- `+findById(id: ID): Optional<T>`
- `+findAll(): List<T>`
- `+save(entity: T): T`
- `+delete(id: ID): void`

## HibernateRestrictedAreaRepository


## HibernateUserRepository


## HibernateUtil

- `-sessionFactory: SessionFactory`
- `+getSessionFactory(): SessionFactory`

## HibernateVesselRepository


## HibernateVoyageRepository


## ImportService

- `+importFleet(file: File, onDuplicate: String): String`
- `+validatePolygon(area: NavigableArea): void`
- `+checkPositions(): List<String>`

## Incident

- `-incidentId: int`
- `-voyage: Voyage`
- `-reportedBy: User`
- `-incidentType: IncidentType`
- `-description: String`
- `-location: GeoPoint`
- `-status: IncidentStatus`
- `-reportedAt: LocalDateTime`
- `-severity: IncidentSeverity`
- `-response: String`
- `-resolvedAt: LocalDateTime`
- `-version: int`

## «interface» IncidentRepository

- `+findOpen(): List<Incident>`
- `+findByVessel(vesselId: int): List<Incident>`

## IncidentService

The vessel, position, time and active voyage of a report come from the Vessel Operator's account, not from the draft. Each new record is saved with its alert in one transaction; each status change goes to the audit log (old status, new status, user, time). Responding to an Open record makes it Acknowledged; a Resolved record cannot be changed; resolving resolves the record's alert. After each change `INCIDENT_REPORTED` is published, with an `Incident` or an `AssistanceRequest` as payload.

- `+MAX_TEXT_LENGTH: int = 2000`
- `+reportIncident(incident: Incident): Incident` (only type, severity and description of the draft are used)
- `+requestAssistance(request: AssistanceRequest): AssistanceRequest` (only assistance type and optional incident are used)
- `+assign(requestId: int, expectedVersion: int, dispatcherId: int): AssistanceRequest`
- `+respondToIncident(incidentId: int, expectedVersion: int, text: String): Incident`
- `+respondToRequest(requestId: int, expectedVersion: int, text: String): AssistanceRequest`
- `+updateIncidentStatus(incidentId: int, expectedVersion: int, status: IncidentStatus): Incident`
- `+updateRequestStatus(requestId: int, expectedVersion: int, status: IncidentStatus): AssistanceRequest`
- `+listIncidents(status: IncidentStatus, severity: IncidentSeverity, vesselId: Integer): List<Incident>`
- `+listRequests(status: IncidentStatus, vesselId: Integer): List<AssistanceRequest>`
- `+myIncidents(): List<Incident>`
- `+myRequests(): List<AssistanceRequest>`

## «enumeration» IncidentSeverity

- `LOW`
- `MEDIUM`
- `HIGH`
- `CRITICAL`

## «enumeration» IncidentStatus

- `OPEN`
- `ACKNOWLEDGED`
- `IN_PROGRESS`
- `RESOLVED`

## «enumeration» IncidentType

- `MECHANICAL`
- `MEDICAL`
- `COLLISION_RISK`
- `SECURITY`
- `OTHER`

## JdbcReportRepository

- `-db: DatabaseManager`
- `+saveReport(report: Report): void`
- `+saveSnapshot(snapshot: SettingsSnapshot): void`

## JdbcSettingsRepository

- `-db: DatabaseManager`
- `+get(key: String): SystemSetting`
- `+getRules(): List<AlertRule>`

## LiveMapPanel

- `-vessels: List<Vessel>`
- `-zones: List<RestrictedArea>`
- `-routes: List<Voyage>`
- `+paintComponent(g: Graphics): void`
- `+toGeoPoint(point: Point): GeoPoint`
- `+onEvent(fleetEvent: FleetEvent): void`

## LoginFrame

- `-usernameField: JTextField`
- `-passwordField: JPasswordField`
- `+onLogin(): void`

## MainFrame

- `-currentUser: User`
- `+showRoleView(role: Role): void`
- `+onLogout(): void`

## NavigableArea

- `-areaId: int`
- `-name: String`
- `-updatedAt: LocalDateTime`
- `-version: int`
- `+contains(point: GeoPoint): boolean`

## NoRouteAvailableException

- `-origin: String`
- `-destination: String`
- `+NoRouteAvailableException(origin: String, destination: String, reason: String)`
- `-reason: String`
- `+getOrigin(): String`
- `+getDestination(): String`
- `+getReason(): String`

## OperatorConsole

- `-assignedVessel: Vessel`
- `+reportIncident(): void`
- `+requestAssistance(): void`
- `+updateProgress(): void`

## PasswordHasher

- `+hash(password: String): String`
- `+verify(password: String, hash: String): boolean`

## Port

- `-portId: int`
- `-code: String`
- `-name: String`
- `-country: String`
- `-active: boolean`

## «interface» PortRepository

- `+findByCode(code: String): Port`
- `+findByName(name: String): Port`
- `+getNavigableArea(): NavigableArea`

## PortService

- `+addPort(port: Port): Port`
- `+getNavigableArea(): NavigableArea`
- `+updateNavigableArea(navigableArea: NavigableArea): void`

## Report

- `-reportId: int`
- `-reportType: String`
- `-generatedBy: User`
- `-generatedAt: LocalDateTime`
- `-payload: byte[]`
- `-parameters: String`

## «interface» ReportRepository

- `+saveReport(report: Report): void`
- `+saveSnapshot(name: SettingsSnapshot): void`

## ReportService

- `+generate(type: String, parameters: Map): Report`
- `+saveReport(report: Report): void`
- `+loadReport(reportId: int): Report`

## «interface» Repository

- `+findById(id: ID): Optional<T>`
- `+findAll(): List<T>`
- `+save(entity: T): T`
- `+delete(id: ID): void`

## RestrictedArea

- `-areaId: int`
- `-name: String`
- `-description: String`
- `-active: boolean`
- `-createdBy: User`
- `-version: int`
- `-riskLevel: RiskLevel`
- `-updatedAt: LocalDateTime`
- `+contains(point: GeoPoint): boolean`
- `+intersects(from: GeoPoint, to: GeoPoint): boolean`
- `+distanceNmTo(point: GeoPoint): double`
- `+activate(): void`
- `+deactivate(): void`

## «interface» RestrictedAreaRepository

- `+findActive(): List<RestrictedArea>`

## RestrictedAreaService

- `+createArea(name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>): RestrictedArea`
- `+setActive(areaId: int, active: boolean): void`
- `+getActiveAreas(): List<RestrictedArea>`
- `+listAreas(): List<RestrictedArea>`
- `+getArea(areaId: int): RestrictedArea`
- `+update(area: RestrictedArea): void`
- `+delete(areaId: int): void`

## «enumeration» RiskLevel

- `LOW`
- `MEDIUM`
- `HIGH`

## «enumeration» Role

- `ADMINISTRATOR`
- `DISPATCHER`
- `VESSEL_OPERATOR`

## RouteGeometry

Package-private helper in `strategy.route` that holds the JTS geometry.

- `-zones: List<RestrictedArea>`
- `-water: Polygon`
- `-margin: Geometry`
- `~inWater(point: GeoPoint): boolean`
- `~isBlocked(point: GeoPoint): boolean`
- `~zoneNamesAt(point: GeoPoint): List<String>`
- `~isClear(from: GeoPoint, to: GeoPoint): boolean`
- `~staysInWater(from: GeoPoint, to: GeoPoint): boolean`
- `~nodes(): List<GeoPoint>`
- `~exitCandidates(point: GeoPoint): List<GeoPoint>`

## RouteGraph

- `-nodes: List<GeoPoint>`
- `-adjacency: Map<GeoPoint, List<GeoPoint>>`
- `-geometry: RouteGeometry`
- `+getNodes(): List<GeoPoint>`
- `+neighbors(node: GeoPoint): List<GeoPoint>`
- `+distance(a: GeoPoint, b: GeoPoint): double`
- `~withPoints(points: GeoPoint...): RouteGraph`

## RouteGraphBuilder

- `+DEFAULT_ZONE_MARGIN_DEG: double = 0.005`
- `-zoneMarginDeg: double`
- `+RouteGraphBuilder(zoneMarginDeg: double)`
- `+build(area: NavigableArea, zones: List<RestrictedArea>): RouteGraph`
- `~geometry(area: NavigableArea, zones: List<RestrictedArea>): RouteGeometry`

## RouteResult

- `-found: boolean`
- `-waypoints: List<Waypoint>`
- `-distanceNm: double`
- `-message: String`
- `+of(points: List<GeoPoint>, exitLegPoints: int): RouteResult` «static»
- `+notFound(message: String): RouteResult` «static»
- `+isFound(): boolean`
- `+getWaypoints(): List<Waypoint>`
- `+getPoints(): List<GeoPoint>`
- `+getDistanceNm(): double`
- `+getMessage(): String`

## «enumeration» RouteStatus

- `ROUTED`
- `NO_ROUTE`
- `OVERRIDDEN`

## «interface» RouteStrategy

- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult`

## RoutingService

A position just outside the navigable water but within the FR-14 tolerance is moved onto the water before routing. "No route available" reasons start with the cause (FR-75): `CAUSE_BLOCKED` or `CAUSE_NO_CONNECTION`.

- `-strategy: RouteStrategy`
- `-exitStrategy: RouteStrategy`
- `+calculate(vessel: Vessel, destination: Port): RouteResult`
- `+calculate(origin: Port, destination: Port): RouteResult`
- `+calculate(from: GeoPoint, destination: Port): RouteResult`
- `+calculateIgnoringZones(from: GeoPoint, destination: Port): RouteResult`
- `+setStrategy(routeStrategy: RouteStrategy): void`
- `+calculateExit(vessel: Vessel, destination: Port): RouteResult`

## «interface» Serializable


## «interface» SettingsRepository

- `+get(text: String): SystemSetting`
- `+getRules(): List<AlertRule>`

## SettingsService

- `+getSetting(key: String): String`
- `+saveSnapshot(name: String): SettingsSnapshot`
- `+restoreSnapshot(snapshotId: int): void`

## SettingsSnapshot

- `-snapshotId: int`
- `-name: String`
- `-createdBy: User`
- `-createdAt: LocalDateTime`
- `-payload: byte[]`

## SimulationService

Starts paused (FR-87). Each tick moves the vessels under way, one transaction per vessel (a conflict skips only that vessel); events are published after that vessel's commit. Does nothing while nobody is logged in. Runs on its own executor, never on the Swing thread. A separate heartbeat checks for unanswered help requests every 30 seconds (FR-82).

- `+TICK_SECONDS: int = 1`
- `+DEFAULT_SPEED: double = 600`
- `+MIN_SPEED: double = 1`
- `+MAX_SPEED: double = 3600`
- `+HEARTBEAT_SECONDS: int = 30`
- `-speed: double`
- `-running: boolean`
- `+SimulationService(voyages, vessels, voyageService, fuel, alerts, work, events, auth, clock: Clock)`
- `+SimulationService(voyages, vessels, voyageService, fuel, alerts, work, events, auth, clock: Clock, executors: Supplier<ScheduledExecutorService>)`
- `+start(): void`
- `+stop(): void` (shuts the clock's executor down cleanly)
- `+resume(): void`
- `+tick(): void`
- `+setSpeed(factor: double): void`
- `+getSpeed(): double`
- `+isRunning(): boolean`
- `+startHeartbeat(): void`
- `+shutdownHeartbeat(): void`
- `+checkReminders(): void`

## RouteProgress

Package-private helper in `service.voyage`: moves a position along a route for the clock.

- `~advance(route: List<GeoPoint>, from: GeoPoint, heading: double, distanceNm: double): Step`
- `~bearing(from: GeoPoint, to: GeoPoint): double`

## SpeedAdjustedFuelStrategy

Burn rate multiplied by (vessel speed / reference speed) squared; the reference speed is 14 knots unless given.

- `+DEFAULT_REFERENCE_SPEED_KNOTS: double = 14.0`
- `-defaultBurnPerNm: DoubleSupplier`
- `-referenceSpeedKnots: double`
- `+SpeedAdjustedFuelStrategy(defaultBurnPerNm: DoubleSupplier, referenceSpeedKnots: double)`
- `+speedFactor(vessel: Vessel): double`
- `+estimateFuel(route: RouteResult, vessel: Vessel): double`

## SystemSetting

- `-key: String`
- `-value: String`
- `-updatedBy: User`
- `-updatedAt: LocalDateTime`

## User

- `-userId: int`
- `-username: String`
- `-passwordHash: String`
- `-fullName: String`
- `-role: Role`
- `-active: boolean`
- `-version: int`
- `-createdAt: LocalDateTime`
- `-failedAttempts: int`
- `-lockedUntil: LocalDateTime`
- `+hasRole(role: Role): boolean`
- `+isLocked(): boolean`

## «interface» UnitOfWork

Runs several repository calls in one transaction (NFR-07). Implemented by `HibernateUnitOfWork`.

- `+inTransaction(work: Supplier<T>): T`
- `+afterCommit(action: Runnable): void` (runs after the outermost transaction commits; dropped on rollback)

## «interface» UserRepository

- `+findByUsername(username: String): User`

## UserService

- `+createUser(user: User): User`
- `+changeRole(userId: int, role: Role): void`
- `+deactivate(userId: int): void`
- `+activate(userId: int): void`

## ValidationException

- `-field: String`

## Vessel

- `-vesselId: int`
- `-code: String`
- `-name: String`
- `-cargoType: String`
- `-fuelCapacityT: Double`
- `-fuelCurrentT: double`
- `-fuelBurnPerNm: Double`
- `-speedKnots: double`
- `-status: VesselStatus`
- `-version: int`
- `-heading: double`
- `+consumeFuel(tonnes: double): void`
- `+isLowFuel(thresholdT: double): boolean`
- `-positionUpdatedAt: LocalDateTime` (when the position last changed, FR-80)
- `+moveTo(target: GeoPoint): void`
- `+moveTo(target: GeoPoint, at: LocalDateTime): void`

## «interface» VesselRepository

- `+findByCode(code: String): Vessel`
- `+findByOperator(userId: int): Vessel`

## VesselService

- `+addVessel(vessel: Vessel): Vessel`
- `+assignOperator(vesselId: int, userId: int): void`
- `+updatePosition(vesselId: int, position: GeoPoint): void`
- `+retire(vesselId: int): void`

## «enumeration» VesselStatus

- `IDLE`
- `ON_VOYAGE`
- `HELD`
- `UNDER_ASSISTANCE`
- `RETIRED`
- `POSITION_INVALID`

## VisibilityGraphRouteStrategy

- `-builder: RouteGraphBuilder`
- `+VisibilityGraphRouteStrategy(builder: RouteGraphBuilder)`
- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult`
- `-shortestPath(graph: RouteGraph, from: GeoPoint, to: GeoPoint): List<GeoPoint>`

## Voyage

- `-voyageId: int`
- `-version: int`
- `-status: VoyageStatus`
- `-routeStatus: RouteStatus`
- `-departureTime: LocalDateTime`
- `-eta: LocalDateTime`
- `-distanceNm: double`
- `-estFuelT: double`
- `-overrideReason: String`
- `-originPoint: GeoPoint`
- `-fuelSufficient: boolean`
- `-fuelShortfallT: double`
- `-routeMessage: String` (transient, not stored: the last route message, for example why no route is available)
- `+hold(): void`
- `+divert(newRoute: List<Waypoint>): void`
- `+override(reason: String): void`
- `+complete(): void`

## VoyageEvent

- `-eventId: int`
- `-voyage: Voyage`
- `-performedBy: User`
- `-eventType: VoyageEventType`
- `-note: String`
- `-eventTime: LocalDateTime`

## «enumeration» VoyageEventType

- `CREATED`
- `STARTED`
- `HELD`
- `DIVERTED`
- `OVERRIDDEN`
- `RECALCULATED`
- `EXIT_ROUTE`
- `COMPLETED`
- `CANCELLED`

## VoyagePlannerPanel

- `-vesselCombo: JComboBox`
- `-originCombo: JComboBox`
- `-destCombo: JComboBox`
- `+onCalculate(): void`
- `+onHold(): void`
- `+onOverride(): void`

## «interface» VoyageRepository

- `+findByVessel(vesselId: int): List<Voyage>`
- `+findActive(): List<Voyage>`

## VoyageService

Implements `FleetEventListener`: on `ZONE_CHANGED` it recalculates planned, in-transit and diverted voyages (FR-30). `updateProgress` and FR-80 come with row 13 (simulated clock).

- `+planVoyage(vesselId: int, originPortId: int, destinationId: int, departureTime: LocalDateTime): Voyage` (originPortId 0 = the vessel's current position)
- `+editVoyage(voyageId: int, originPortId: int, destinationId: int, departureTime: LocalDateTime): Voyage`
- `+start(voyageId: int): void`
- `+hold(voyageId: int): void`
- `+divertOptions(voyageId: int): List<DivertOption>`
- `+divert(voyageId: int, portId: int, overrideReason: String): Voyage`
- `+overrideRoute(voyageId: int, reason: String): void`
- `+updateProgress(position: GeoPoint, speedKnots: double, fuelT: double, status: VoyageStatus, confirmed: boolean): Vessel` (the operator's own vessel; status In Transit, Held or null)
- `+completeArrival(voyageId: int): Voyage` (for the clock; needs only a login)
- `+holdOutOfFuel(voyageId: int): Voyage` (for the clock; needs only a login)
- `+cancel(voyageId: int): void`
- `+recalculate(voyageId: int): Voyage`
- `+requestExitRoute(voyageId: int): Voyage`
- `+onEvent(fleetEvent: FleetEvent): void`

## «enumeration» VoyageStatus

- `PLANNED`
- `IN_TRANSIT`
- `HELD`
- `DIVERTED`
- `COMPLETED`
- `CANCELLED`

## Waypoint

- `-seq: int`
- `-exitLeg: boolean`

## Relationships (source -> target, label)

- MainFrame -> AdminPanel
- MainFrame -> DispatcherDashboard
- MainFrame -> OperatorConsole
- DispatcherDashboard -> VoyagePlannerPanel
- DispatcherDashboard -> LiveMapPanel
- DispatcherDashboard -> AlertPanel
- OperatorConsole -> ChatPanel
- LoginFrame -> AuthService
- AdminPanel -> UserService
- AdminPanel -> VesselService
- AdminPanel -> PortService
- AdminPanel -> RestrictedAreaService
- AdminPanel -> SettingsService
- AdminPanel -> ReportService
- VoyagePlannerPanel -> VoyageService
- OperatorConsole -> IncidentService
- AlertPanel -> AlertService
- ChatPanel -> ChatService
- DispatcherDashboard -> ReportService
- LiveMapPanel -> FleetEventListener
- AlertPanel -> FleetEventListener
- ChatPanel -> FleetEventListener
- FleetEventPublisher -> FleetEventListener
- FleetEventPublisher -> FleetEvent «use»
- AlertService -> FleetEventPublisher
- SimulationService -> FleetEventPublisher
- ChatService -> FleetEventPublisher
- IncidentService -> FleetEventPublisher
- VoyageService -> RoutingService
- VoyageService -> FuelService
- VoyageService -> ConflictDetectionService «via VOYAGE_CHANGED events»
- ConflictDetectionService -> AlertService
- SimulationService -> ConflictDetectionService «via VESSEL_MOVED events»
- SimulationService -> VesselRepository
- SimulationService -> VoyageRepository
- SimulationService -> FuelService
- SimulationService -> AlertService
- SimulationService -> UnitOfWork
- RoutingService -> RouteStrategy
- FuelService -> FuelStrategy
- VisibilityGraphRouteStrategy -> RouteStrategy
- ExitRouteStrategy -> RouteStrategy
- DistanceBasedFuelStrategy -> FuelStrategy
- SpeedAdjustedFuelStrategy -> FuelStrategy
- RouteStrategy -> RouteResult «use»
- VisibilityGraphRouteStrategy -> RouteGraphBuilder
- ExitRouteStrategy -> RouteGraphBuilder
- ExitRouteStrategy -> RouteStrategy «delegates to next»
- RouteGraph -> RouteGeometry
- AuthService -> UserRepository
- UserService -> UserRepository
- VesselService -> VesselRepository
- PortService -> PortRepository
- RestrictedAreaService -> RestrictedAreaRepository
- RestrictedAreaService -> FleetEventPublisher
- VoyageService -> VoyageRepository
- VoyageService -> VesselRepository
- VoyageService -> PortRepository
- VoyageService -> UnitOfWork
- VoyageService -> FleetEventPublisher
- VoyageService -> FleetEventListener «implements»
- VoyageService -> DivertOption «create»
- IncidentService -> IncidentRepository
- ChatService -> ChatRepository
- ReportService -> ReportRepository
- SettingsService -> SettingsRepository
- AlertService -> AlertRepository
- AlertService -> SettingsRepository
- AlertService -> AssistanceRequestRepository
- AlertService -> UnitOfWork
- ConflictDetectionService -> RestrictedAreaRepository
- ConflictDetectionService -> VoyageRepository
- ConflictDetectionService -> VesselRepository
- ConflictDetectionService -> RoutingService
- ConflictDetectionService -> FleetEventListener «implements»
- UserRepository -> Repository
- VesselRepository -> Repository
- PortRepository -> Repository
- VoyageRepository -> Repository
- RestrictedAreaRepository -> Repository
- AlertRepository -> Repository
- IncidentRepository -> Repository
- ChatRepository -> Repository
- ReportRepository -> Repository
- SettingsRepository -> Repository
- HibernateRepository -> Repository
- HibernateRepository -> HibernateUtil
- JdbcReportRepository -> DatabaseManager
- JdbcSettingsRepository -> DatabaseManager
- HibernateUserRepository -> UserRepository
- HibernateUserRepository -> HibernateRepository «bind»&lt;User, Integer&gt;
- HibernateVesselRepository -> VesselRepository
- HibernateVesselRepository -> HibernateRepository «bind»&lt;Vessel, Integer&gt;
- HibernatePortRepository -> PortRepository
- HibernatePortRepository -> HibernateRepository «bind»&lt;Port, Integer&gt;
- HibernateVoyageRepository -> VoyageRepository
- HibernateVoyageRepository -> HibernateRepository «bind»&lt;Voyage, Integer&gt;
- HibernateRestrictedAreaRepository -> RestrictedAreaRepository
- HibernateRestrictedAreaRepository -> HibernateRepository «bind»&lt;RestrictedArea, Integer&gt;
- HibernateAlertRepository -> AlertRepository
- HibernateAlertRepository -> HibernateRepository «bind»&lt;Alert, Integer&gt;
- HibernateIncidentRepository -> IncidentRepository
- HibernateIncidentRepository -> HibernateRepository «bind»&lt;Incident, Integer&gt;
- HibernateChatRepository -> ChatRepository
- HibernateChatRepository -> HibernateRepository «bind»&lt;ChatMessage, Integer&gt;
- JdbcReportRepository -> ReportRepository
- JdbcSettingsRepository -> SettingsRepository
- Report -> Serializable
- SettingsSnapshot -> Serializable
- Voyage -> Vessel assigned to ▶
- Voyage -> Port
- Voyage -> Port
- Voyage -> User planned by ▶
- Voyage -> Waypoint
- Voyage -> VoyageEvent
- Vessel -> User
- Vessel -> GeoPoint
- Port -> GeoPoint
- Waypoint -> GeoPoint
- RestrictedArea -> GeoPoint
- NavigableArea -> GeoPoint
- Alert -> Vessel about ▶
- Alert -> Voyage
- Alert -> RestrictedArea
- Incident -> Vessel involves ▶
- AssistanceRequest -> Incident for ▶
- AssistanceRequest -> Vessel
- ChatMessage -> Vessel
- ChatMessage -> User
- VisibilityGraphRouteStrategy -> RouteGraph «use»
- RouteGraphBuilder -> RouteGraph «create»
- RouteGraphBuilder -> RouteGeometry «create»
- VisibilityGraphRouteStrategy -> NoRouteAvailableException «throws»
- ExitRouteStrategy -> NoRouteAvailableException «throws»
- NoRouteAvailableException -> FleetOpsException
- ValidationException -> FleetOpsException
- AuthenticationException -> FleetOpsException
- ConcurrentUpdateException -> FleetOpsException
- RoutingService -> NoRouteAvailableException «throws»
- AuthService -> AuthenticationException «throws»
- UserService -> ValidationException «throws»
- VoyageService -> ConcurrentUpdateException «throws»
- AuthService -> PasswordHasher «use»
- UserService -> PasswordHasher «use»
- MainFrame -> LoginFrame
- FleetEvent -> FleetEventType
- HibernateAssistanceRequestRepository -> AssistanceRequestRepository
- HibernateAuditLogRepository -> AuditLogRepository
- HibernateAssistanceRequestRepository -> HibernateRepository «bind»&lt;AssistanceRequest, Integer&gt;
- HibernateAuditLogRepository -> HibernateRepository «bind»&lt;AuditLog, Integer&gt;
- UserService -> AuditService
- AuditService -> AuditLogRepository
- AdminPanel -> ImportService
- OperatorConsole -> LiveMapPanel
- DispatcherDashboard -> ChatPanel
- DispatcherDashboard -> IncidentService
- IncidentService -> AlertService
- IncidentService -> AssistanceRequestRepository
- IncidentService -> AuditService
- IncidentService -> VesselRepository
- IncidentService -> VoyageRepository
- IncidentService -> UserRepository
- IncidentService -> UnitOfWork
- ChatService -> VesselRepository
- ChatService -> IncidentRepository
- ChatService -> AssistanceRequestRepository
- AlertService -> AuditService
- VoyageService -> AuditService
- SimulationService -> VoyageService
- FuelService -> SettingsRepository
- FuelService -> FuelCheck «create»
- RoutingService -> RestrictedAreaRepository
- RoutingService -> PortRepository
- RoutingService -> PositionCheck
- ImportService -> VesselRepository
- ImportService -> PortRepository
- AssistanceRequestRepository -> Repository
- AuditLogRepository -> Repository
- ChatMessage -> AssistanceRequest
- ChatMessage -> Incident
- AuditLog -> User
- SettingsRepository -> SystemSetting
- SettingsRepository -> AlertRule
