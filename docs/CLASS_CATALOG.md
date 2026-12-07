# Class Catalog

Generated from `docs/diagrams/FleetOps_ClassDiagram.drawio` and kept up to date with the code; version 2 of the diagram (2026-12-08) is drawn from this catalog: page 1 has the Phase 1 classes, pages 2 to 7 the classes added since. Class names, attributes and method signatures are the contract: implement them as drawn (Java 26, package `com.fleetops.*` as in `docs/ARCHITECTURE.md`).

> **Change in row 6 (fleet import):** `Vessel.code` and `Port.code` (the IDs from the fleet file, FR-07 and FR-86) and `findByCode` on both repositories were added; `Vessel.fuelCapacityT` and `Vessel.fuelBurnPerNm` became `Double` because they may be unknown (a null burn rate means the system default is used, FR-33).

> **Change in row 17 (live map):** `LiveMapPanel` draws an immutable `MapSnapshot` from the new read-only `MapService` instead of holding entity lists, and has modes, a listener and a data source so rows 18 to 20 can embed it. `MapViewport`, `MapHitTester`, `LabelLayout`, `MapSnapshotDiff`, `MapLabel`, `MapLabels`, `MapMode`, `MapListener` and `MapDataSource` were added. The painter, colours and text helpers (`MapPainter`, `MapStyle`, `MapFormat`) are listed in `docs/DESIGN_CHANGES.md`, not here.

> **Change on `feature/diversion-recommendation` (not a plan row):** categorised options for a voyage without a route. Added `DiversionAdvisor`, `DiversionCategory`, `DiversionOption`, `DiversionRecommendation` (service.voyage) and `LeastExposureRouter`, `ZoneExposure` (strategy.route); new methods on `VoyageService`, `RoutingService`, `FuelService` and `RouteGeometry`; `ConflictDetectionService` takes a `DiversionAdvisor`. Details and the rules are in `docs/DESIGN_CHANGES.md`.

> **Change in row 18 (Administrator screen):** `AdminPanel` is a set of tabs (`UsersTab`, `FleetTab`, `PortsTab`, `AreasTab`, `ImportTab`, `SettingsTab` with `AlertRulesPanel`, `SystemLimitsPanel` and `SnapshotsPanel`, `ReportsTab`) built from `AdminServices`; `MapHost` shares one `LiveMapPanel` between the map tabs and `ReportText` formats reports. FR-66 moved into the service: `RestrictedAreaService.createArea`, `update` and `setActive` take a `confirmed` flag and throw the new `VesselsInsideAreaException`. Also new: `VoyageService.listVoyages`, `SettingsService.setPositionToleranceNm`, `MapSnapshot.inactiveZones` (Administrator only). Helpers (`AdminKit`, `RowTableModel`) are listed in `docs/DESIGN_CHANGES.md`, not here.

> **Change in row 19a (Dispatcher screen: dashboard, clock, voyage planner):** `DispatcherDashboard` is a set of tabs (`DashboardTab` with `ClockPanel`, `VoyagePlannerPanel` with `VoyageListPanel`, `VoyageDetailPanel` and `NoRoutePanel`, and the Administrator's `ReportsTab`) built from `DispatcherServices`, with a `RecheckBanner` above them (FR-73). `DispatcherText` and `VoyageActions` format texts and enable buttons without Swing. `MapHost` moved to `ui.map` and is public, `MapListener` got `snapshotLoaded`, the map got collapsible overlays (`OverlayState`), a selection from the screen and the Measure tool (`MeasureModel`, approved extension) on PR #23, and `VoyageService.voyagesToRecheck` was added. Helpers (`UiKit`, `RowTableModel`, `EventReload`, `ReasonDialog`) are listed in `docs/DESIGN_CHANGES.md`, not here. Alerts, incidents and chat follow in row 19b.

> **Change in row 19b (Dispatcher alerts, incidents and chat):** the Dispatcher screen got the Alerts tab (`AlertPanel`), the Incidents tab (`IncidentsTab` with `IncidentDetailPanel` and `ChatPanel`) and the login notice `HelpRequestBanner` (FR-82). `CaseRow`, `CaseFilter`, `IncidentText`, `CaseActions` and `ChatThread` hold the rows, texts and button rules without Swing. `DispatcherServices` carries `IncidentService` and `ChatService`; `IncidentService` got `assignToMe` and `countWaitingHelpRequests`, and the alert of an incident or help request now follows its status (package-private `AlertService.acknowledgeFor` and `resolveFor`). Helpers (`Choice`, `RecordAction`) are listed in `docs/DESIGN_CHANGES.md`, not here.

> **Change on `feature/map-declutter-selection` (display and selection only, no table change):** the restricted-area names are written inside the areas (`ZoneLabelLayout`, new) instead of chips, with the full "name · risk" text as the tooltip; port names are decluttered beyond a 100 NM scale bar (`LabelLayout.placeIfFree`); `LiveMapPanel` got `selectPort`, `selectZone`, `clearPlaceSelection`, `setPlaceSelectionEnabled` and `setZoneLabelsShown`; `MapListener` got `portSelected` and `zoneSelected`; `OverlayState` got `setOpen`. The Administrator's Fleet, Ports and Restricted Areas tables and the map select each other, and the Dispatcher's alert double-click always selects the alert's vessel on the map. Details in `docs/DESIGN_CHANGES.md`.

> **Change on `feature/admin-ports-passwords-recalc`:** `VoyageService.recalculateUnfinished` with the new record `RecalculationSummary` ("Recalculate all" on the Voyages tab, approved extension); `UserService.setPassword` (FR-04, a gap of row 18); `PortService.updatePort` with the new `PortInUseException`, the event type `PORT_CHANGED` and the audit entity type `PORT` (migration M004, approved extension "Edit ports"); `PortService` takes more dependencies. Details in `docs/DESIGN_CHANGES.md`.

> **Change on `feature/zone-edit-merge`:** restricted areas are edited with the mouse (`ZoneEditModel`, new; `LiveMapPanel` handles the drags) and active areas may no longer overlap (approved extension, changes FR-72): `ZoneGeometry` and `OverlappingZoneException` are new, `RestrictedAreaService` got `proposeMerge`, `mergeArea`, `overlapsBetweenActiveAreas`, `ACTION_MERGE` and takes an `AuditService` and a `UnitOfWork`. `HibernateRepository.delete` writes the delete at once. Details in `docs/DESIGN_CHANGES.md`.

> **Change in row 16 (UI shell and login):** `LoginFrame` and `MainFrame` have constructors that take their dependencies; `RoleViews`, `AppContext`, `AdminBootstrap` and `FirstAdministratorDialog` were added. Small helper classes of the UI shell (`Theme`, `Background`, `ErrorMessages`, ...) are listed in `docs/DESIGN_CHANGES.md`, not here.

## AccessDeniedException

`exception`, extends `FleetOpsException`. The logged-in user's role does not allow the action (NFR-11).

- `+AccessDeniedException(message: String)`

## AccessControl

`security`. Role checks for the service layer (NFR-11): every role-limited service method starts with one of them.

- `+requireLoggedIn(user: User): User` (static; `AuthenticationException` if nobody is logged in)
- `+requireRole(user: User, allowed: Role...): User` (static; `AccessDeniedException` naming the permitted roles)

## AdminBootstrap

Creates the first Administrator when the system has no account at all (FR-03): nobody could log in otherwise, because only an Administrator creates accounts. The person starting FleetOps chooses the user name and password in `FirstAdministratorDialog`; there is no default password. It uses the same input rules as `UserService` (`AccountRules`), stores only the salted hash (NFR-10), and saves the account with its audit entry in one transaction. It is not a login and checks no role, but does nothing once an account exists.

- `+FULL_NAME: String = "Administrator"`
- `-users: UserRepository`
- `-hasher: PasswordHasher`
- `-audit: AuditService`
- `-work: UnitOfWork`
- `+AdminBootstrap(users: UserRepository, hasher: PasswordHasher, audit: AuditService, work: UnitOfWork)`
- `+isNeeded(): boolean`
- `+createFirstAdministrator(username: String, password: String, confirmation: String): Optional<User>` (empty if an account already exists)

## AdminPanel

The Administrator screen (FR-02, NFR-05): tabs Users, Fleet, Ports, Restricted Areas, Data Import, Settings, Reports and Audit Log (the Audit Log tab, `AuditLogTab`, is an approved extension that only shows the entries recorded under NFR-13). It creates one `LiveMapPanel` (`services.map()::snapshot`, `services.events()`) and a `MapHost`; each tab is an `AdminTab` and is told when it is selected. The Phase 1 fields moved into the tabs (`userTable` to `UsersTab`, `vesselTable` to `FleetTab`, the drawn corners are the map's draft polygon); the four Phase 1 methods are kept and select the tab first.

- `-tabs: JTabbedPane`
- `+AdminPanel(services: AdminServices)`
- `+showTab(title: String): void`
- `+saveUser(): void`
- `+drawRestrictedArea(): void`
- `+saveSnapshot(): void`
- `+importFleetData(): void`

## AdminServices

Record in `ui.admin`: the services the Administrator screen calls, so the screen never sees `AppContext`, a repository or Hibernate. `Main.adminServices(context)` fills it.

- `+AdminServices(users: UserService, vessels: VesselService, ports: PortService, imports: ImportService, areas: RestrictedAreaService, alerts: AlertService, fuel: FuelService, settings: SettingsService, reports: ReportService, voyages: VoyageService, map: MapService, events: FleetEventPublisher, audit: AuditService)`

## «interface» AdminTab

Package-private. A tab of `AdminPanel`; it reloads its lists (and, for a map tab, takes the shared map) each time it is selected.

- `+shown(): void`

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

The Alerts tab of the Dispatcher screen (row 19b). The alerts most severe and newest first (FR-41) with filters for type, severity, vessel and status (Active by default; Resolved shows the history with the "auto-resolved" alerts, FR-81); Acknowledge and Resolve with an optional comment (FR-42). A stale copy shows "This alert was changed by someone else. Please reload." and the list reloads (FR-83). Selecting an alert selects and centres its vessel on the shared map. `onEvent` is realised by `EventReload` (`ALERT_RAISED`).

- `-alertTable: JTable`
- `+AlertPanel(alerts: AlertService, vessels: VesselService, host: MapHost, events: FleetEventPublisher)`
- `+shown(): void`
- `+reload(): void`
- `+onAcknowledge(): void`
- `+onResolve(): void`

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

## AlertRulesPanel

Package-private panel of `SettingsTab` (FR-40, FR-82): per alert type on/off and severity, and the thresholds of the approach and reminder rules. Only changed rules are sent to `AlertService.updateRule`, which checks the ranges.

- `-alerts: AlertService`
- `+AlertRulesPanel(alerts: AlertService)`
- `~reload(): void`
- `~unit(type: AlertType): String` (static; null for a type without threshold)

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
- `+checkThreshold(type: AlertType, threshold: Double): Double` (static; the allowed range of a rule's threshold, also used when a settings snapshot is restored, FR-89)
- `+approachDistanceNm(): double`
- `+reminderMinutes(): double`
- `+remindUnansweredHelpRequests(now: LocalDateTime): List<Alert>`
- `~acknowledgeFor(dispatcher: User, vessel: Vessel, belongs: Predicate<Alert>): List<Alert>` (package-private, for `IncidentService`; acknowledges the open alerts of a record as the Dispatcher, audited)
- `~resolveFor(dispatcher: User, vessel: Vessel, belongs: Predicate<Alert>): List<Alert>` (package-private; resolves them as the Dispatcher with the note "auto-resolved", audited)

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

## AppContext

The composition root, in package `com.fleetops` next to `Main`. It builds every repository and service once and wires them as described in `docs/DESIGN_CHANGES.md` (row 16). Screens never see it: `Main` passes them the services they need through their constructors. `VoyageService` and `ConflictDetectionService` are subscribed to the `FleetEventPublisher`. The simulated clock stays paused (FR-87); only the reminder heartbeat is started.

- `-sessionFactory: SessionFactory`
- `-events: FleetEventPublisher`
- `+create(): AppContext` (static; reads `config.properties`)
- `+AppContext(db: DatabaseManager, sessionFactory: SessionFactory, clock: Clock)`
- `+AppContext(db: DatabaseManager, sessionFactory: SessionFactory, clock: Clock, events: FleetEventPublisher)`
- `+start(): void` (starts the heartbeat)
- `+startChangePolling(): void` and `+isPollingChanges(): boolean` (row 20a: the `ChangePoller` runs from login to logout)
- `+logout(): void` (stops the change poller, pauses a Dispatcher's running clock, then logs out)
- `+close(): void` (idempotent: stops the change poller, pauses the clock if allowed, stops the heartbeat, closes the session factory it created)
- `+events()`, `+auth()`, `+bootstrap()`, `+users()`, `+vessels()`, `+ports()`, `+areas()`, `+imports()`, `+map()`, `+routing()`, `+fuel()`, `+voyages()`, `+conflicts()`, `+simulation()`, `+alerts()`, `+incidents()`, `+chat()`, `+reports()`, `+settings()`, `+audit()`: one getter for each service

## AppLogging

`com.fleetops`. Application logging to `logs/fleetops.log` with time, level, user and message (NFR-28).

- `+configure(logDirectory: Path): void` (static)
- `+shutdown(): void` (static)
- `+setCurrentUser(username: String): void` / `+getCurrentUser(): String` (static)
- `+installUncaughtExceptionHandler(userMessageSink: Consumer<String>): void` (static; logs the error, shows only a plain message)

## AreasTab

The Restricted Areas tab (FR-17 to FR-20, FR-66, FR-72), as in the mockup: list, details form and map. Drawing and editing use `MapMode.DRAW_POLYGON`; editing loads the corners into the draft. Create, edit and activate are sent with `confirmed = false`; a `VesselsInsideAreaException` is shown in a warning box whose confirm button sends the same change with `confirmed = true`. Deactivate never asks; delete asks the usual confirmation (FR-20). Selecting a row highlights the area on the map and zooms to fit it (`LiveMapPanel.selectZone`); a click on an area on the map selects its row without moving the map; neither happens while an area is drawn or edited (`feature/map-declutter-selection`). On `feature/zone-edit-merge`: while drawing or editing, the reason of an invalid shape is shown and Save is disabled; an `OverlappingZoneException` opens the merge dialog (overlapped areas, the risk level read-only, an editable name, the merged description; Merge or Cancel (adjust the shape)); the Status column shows "Active · Overlaps <area>" for areas that already overlap and "Merge overlapping" merges the selected one; after a change the area is fitted again once the map has the saved shape.

- `-areas: RestrictedAreaService`
- `-host: MapHost`
- `+AreasTab(areas: RestrictedAreaService, host: MapHost)`
- `+shown(): void`, `+reload(): void`
- `+drawRestrictedArea(): void`
- `+saveArea(): void`
- `+polygonChanged(corners: List<GeoPoint>): void`, `+polygonClosed(corners: List<GeoPoint>): void`
- `+zoneSelected(zone: ZoneShape): void` (`feature/map-declutter-selection`: selects the row; ignored while drawing)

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
- `SETTINGS_SNAPSHOT` (row 15: a snapshot restore; the entity id is the snapshot id, or 0 for a restore from a file)
- `PORT` (approved extension "Edit ports", migration M004: a port edit; the entity id is the port id)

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
- `+findRecent(type: AuditEntityType, limit: int): List<AuditLog>` (newest first; `type` may be `null` for every kind; implemented by `HibernateAuditLogRepository` and `JdbcAuditLogRepository`; approved extension, Audit Log tab)

## AuditLogTab

The Audit Log tab of the Administrator screen (approved extension, NFR-13): a read-only table of the newest audit entries with a record filter, a "Show last" limit and Refresh. Loads in the background through `AuditService.recent`. An `AdminTab`.

- `+AuditLogTab(audit: AuditService)`
- `+shown(): void`, `+reload(): void`

## AuditService

Writes the audit entries of NFR-13. The other services call `record` inside their own transaction after they checked the role, so `record` checks no role; reading the history is for the Administrator (NFR-11). Written by `UserService` (account changes), `AlertService` (acknowledge, resolve), `IncidentService` (status changes, FR-52), `VoyageService` (overrides) and `SettingsService` (snapshot restores). A service that works through JDBC is given an `AuditService` on `JdbcAuditLogRepository`, so the entry joins its JDBC transaction.

- `+record(user: User, type: AuditEntityType, id: int, action: String): void`
- `+record(user: User, type: AuditEntityType, id: int, action: String, oldValue: String, newValue: String): void`
- `+history(type: AuditEntityType, id: int): List<AuditLog>`
- `+recent(type: AuditEntityType, limit: int): List<AuditLog>` (Administrator only; newest first; `type` may be `null`; the limit is cut to `MAX_LISTED` = 1000; approved extension, Audit Log tab)

## AuthenticationException


## AuthService

The 5-minute block of NFR-27 takes its time from an injected `java.time.Clock` (row 21), so the exact boundary can be
tested without waiting; the two-argument constructor keeps the system clock.

- `-clock: Clock`
- `+AuthService(users: UserRepository, hasher: PasswordHasher)`
- `+AuthService(users: UserRepository, hasher: PasswordHasher, clock: Clock)`
- `+login(username: String, password: String): User`
- `+logout(): void` (tells the session listeners just before it ends)
- `+currentUser(): User`
- `+addSessionListener(listener: SessionListener): void` (fix `fix/help-request-login-highlight`, FR-82; a listener that throws is logged and stops nothing)
- nested `«interface» SessionListener`: `+loggedIn(user: User): void`, `+loggingOut(user: User): void`
- `-registerFailure(user: User): void`

## ChangeDetector

`service.sync`, row 20a. Pure logic: what changed between two stamps, and the event type the screens listen to for it (FR-43).

- `+changed(before: ChangeStamp, after: ChangeStamp): List<ChangeSource>` (static; in enum order)
- `+eventTypeOf(source: ChangeSource): FleetEventType` (static; INCIDENTS and REQUESTS both give `INCIDENT_REPORTED`)

## ChangeNotice

Record in `observer`, row 20a. The payload of an external event: which group of records changed in another window, not which record. A new chat message is the exception and carries the `ChatMessage`.

- `+source: ChangeSource`

## AuditText

Package-private helper of `AuditLogTab`, no Swing: writes the time, user, record ("Voyage #7"), action ("Role change") and values of an audit entry, and the names of the record filter.

## ChangePoller

`service.sync`, row 20a. Lets several windows (programs) on one database see each other's changes (FR-43, NFR-02): about once a second, on its own daemon thread, it reads a `ChangeStamp`, compares it with the previous one and publishes an external `FleetEvent` for each changed group. The first reading is only the baseline; a cycle is skipped while the previous probe runs; a database outage is logged once per outage and ends silently (NFR-08). Runs from login to logout.

- `+INTERVAL_MS: long = 1000`
- `+ChangePoller(probe: ChangeStampRepository, messages: NewMessages, events: FleetEventPublisher)`
- `+start(): void` (idempotent), `+stop(): void` (idempotent, waits up to 3 s), `+isRunning(): boolean`
- `+isDatabaseReachable(): boolean` (false while the last reading failed; for the status bar)
- `~pollOnce(): void` (one cycle; package-private, for tests)
- Nested `«interface» NewMessages`: `+after(lastMessageId: int): List<ChatMessage>` (`ChatService::messagesAfter`)

## «enumeration» ChangeSource

`domain.enums`, row 20a. The groups of records the poller watches: `ALERTS`, `INCIDENTS`, `REQUESTS`, `CHAT`, `VESSELS`, `VOYAGES`, `ZONES`, `PORTS`.

## ChangeStamp

`repository`, row 20a. A cheap fingerprint of the watched tables: for each `ChangeSource` a `Mark(count, maxId, changes)`, where `changes` is the sum of the `version` column (for ports: of their fields). Equal stamps mean nothing was added, removed or changed.

- `+ChangeStamp(marks: Map<ChangeSource, Mark>)` (a missing group is empty)
- `+mark(source: ChangeSource): ChangeStamp.Mark`
- Nested record `Mark`: `+count: long`, `+maxId: long`, `+changes: String`, `+EMPTY`

## «interface» ChangeStampRepository

Row 20a. Read-only; does not extend `Repository`.

- `+read(): ChangeStamp` (one query)

## ChatMessage

- `-messageId: int`
- `-body: String`
- `-sentAt: LocalDateTime`

## CaseActions

Which buttons of the Alerts and Incidents tabs are enabled, without Swing (row 19b). The services check the same rules (NFR-11).

- `+canRespond(row: CaseRow): boolean`
- `+canSetStatus(row: CaseRow, status: IncidentStatus): boolean`
- `+canAssign(row: CaseRow): boolean` (help requests only)
- `+canAcknowledge(alert: Alert): boolean`
- `+canResolve(alert: Alert): boolean`

## CaseFilter

The Type filter of the Incidents tab and the merge of incidents and help requests into one list, newest first (FR-49), without Swing.

- `+choices(): List<TypeChoice>` (All, All incidents, each incident type, All help requests, each kind of help)
- `+merge(incidents: List<Incident>, requests: List<AssistanceRequest>, type: TypeChoice): List<CaseRow>`

## CaseRow

One row of the Incidents tab (record): an incident or a help request (FR-49). Help requests have no severity and incidents no assignee, because the tables have no such columns.

- `-kind: Kind` (INCIDENT, HELP_REQUEST), `-id: int`, `-version: int`, `-vessel: Vessel`, `-type: Enum`, `-severity: IncidentSeverity`, `-status: IncidentStatus`, `-assignee: User`, `-reportedBy: User`, `-created: LocalDateTime`, `-closed: LocalDateTime`, `-description: String`, `-response: String`, `-linkedIncident: Integer`
- `+of(incident: Incident): CaseRow`
- `+of(request: AssistanceRequest): CaseRow`
- `+label(): String`
- `+waiting(): boolean` (a help request still Open, highlighted for FR-82)
- `+resolved(): boolean`
- `+sameRecord(other: CaseRow): boolean`

## ChatPanel

The chat with the vessel of the selected incident or help request (FR-48), in the Incidents tab (row 19b; the Vessel Operator screen uses it in row 20). It shows the stored messages with sender and time: those of the selected record, or with "Show all messages of this vessel" the whole history. A new message is linked to the record. It listens for `CHAT_MESSAGE` about its vessel while on screen.

- `-messageList: JList`
- `-inputField: JTextField`
- `+ChatPanel(chat: ChatService, events: FleetEventPublisher)`
- `+showRecord(row: CaseRow): void`
- `+reload(): void`
- `+onSend(): void`
- `+onEvent(fleetEvent: FleetEvent): void`

## «interface» ChatRepository

- `+findByVessel(vesselId: int): List<ChatMessage>`
- `+findAfter(messageId: int): List<ChatMessage>` (row 20a: messages of all vessels saved after one, in saved order; for the change poller)

## ChatService

The sender is the logged-in user. A Dispatcher may use the chat of any vessel, a Vessel Operator only the chat of the assigned vessel. A message belongs to at most one incident or one help request of the vessel. `CHAT_MESSAGE` is published for each new message.

- `+MAX_MESSAGE_LENGTH: int = 2000`
- `+send(vesselId: int, body: String, incidentId: Integer, requestId: Integer): ChatMessage`
- `+history(vesselId: int): List<ChatMessage>` (oldest first)
- `+messagesAfter(messageId: int): List<ChatMessage>` (row 20a, for the change poller: the newer messages the current user may see: every vessel for a Dispatcher, the assigned vessel for an operator; others are refused)

## ChatThread

Which chat messages the chat shows (FR-48), without Swing.

- `+select(history: List<ChatMessage>, row: CaseRow, allOfVessel: boolean): List<ChatMessage>`
- `+belongsTo(message: ChatMessage, row: CaseRow): boolean`
- `+concerns(event: FleetEvent, vesselId: int): boolean`

## ClockPanel

The simulated clock controls on the Dispatcher dashboard (FR-57): Start (the clock is paused at start-up, FR-87), Pause, Resume, and the speed from 1 to 3600 times real time. It calls `SimulationService` in the background, because pausing waits for a running clock step.

- `-simulation: SimulationService`
- `+ClockPanel(simulation: SimulationService)`
- `+reload(): void`
- `+controlClock(): void` (start, pause or resume, depending on the state)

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

The no-route alert ends with the recommended option and the fuel range from `DiversionAdvisor` (for example "Recommended: Doha (57.3 NM, 57.3 t). Fuel range 7100.0 NM."); the cause is shortened so the whole message fits 255 characters.

- `+OUT_OF_FUEL_PREFIX: String = "Out of fuel: "`
- `-advisor: DiversionAdvisor`
- `+ConflictDetectionService(alerts: AlertService, areas: RestrictedAreaRepository, voyages: VoyageRepository, vessels: VesselRepository, routing: RoutingService, advisor: DiversionAdvisor)`

- `+checkVoyage(voyage: Voyage): List<Alert>`
- `+checkVessel(vessel: Vessel): List<Alert>`
- `+isInsideZone(point: GeoPoint): boolean`
- `+checkAreaChange(area: RestrictedArea): List<Alert>`
- `+onEvent(fleetEvent: FleetEvent): void`
- `~recommendationText(recommendation: DiversionRecommendation): String` (static; the end of the no-route alert)

## DashboardTab

The Dashboard tab of the Dispatcher screen, as in the dashboard mockup: the shared map in view mode (FR-53 to FR-55), the `ClockPanel` (FR-57), the active alerts, most severe first, reloaded when an alert is raised (FR-41, FR-43), and the fleet status table with vessel, destination, fuel, status and colour state (FR-56), filled from the map's own snapshot (`snapshotLoaded`). A double click opens an alert or a vessel in the planner.

- `-fleetTable: JTable`
- `-alertTable: JTable`
- `+DashboardTab(alerts: AlertService, simulation: SimulationService, host: MapHost, events: FleetEventPublisher, openAlert: Consumer<Alert>, openVessel: IntConsumer)`
- `+shown(): void`
- `+reloadAlerts(): void`
- `+snapshotLoaded(snapshot: MapSnapshot): void`
- `+controlClock(): void`

## DatabaseManager

- `-dataSource: DataSource`
- `+getConnection(): Connection`
- `+begin(): void`
- `+commit(): void`
- `+rollback(): void`

## DispatcherDashboard

The Dispatcher screen (FR-02, NFR-05): tabs Dashboard, Voyages, Alerts, Incidents and Reports, and above them the `HelpRequestBanner` (FR-82, at login) and the `RecheckBanner` (FR-73). It creates one `LiveMapPanel` (`services.map()::snapshot`, `services.events()`) and a `MapHost` shared by the Dashboard, Voyages, Alerts and Incidents tabs; each tab is a `DispatcherTab` and is told when it is selected. The Reports tab is the Administrator's `ReportsTab` (FR-61). The Phase 1 field `fleetTable` moved into `DashboardTab`; `refreshFleet`, `openPlanner` and `controlClock` are kept and select their tab; `respondToIncident` opens the Incidents tab with the cursor in the response field of the selected record (row 19b). A double-click on an alert opens the Voyages tab, selects the voyage if there is one, and always selects the alert's vessel on the map and centres on it, also without a route or without any voyage (`feature/map-declutter-selection`).

- `-tabs: JTabbedPane`
- `-host: MapHost`
- `+DispatcherDashboard(services: DispatcherServices)`
- `+showTab(title: String): void`
- `+refreshFleet(): void`
- `+openPlanner(): void`
- `+controlClock(): void`
- `+respondToIncident(): void`

## DispatcherServices

The services the Dispatcher screen gets from `Main` (record), so the screen never sees `AppContext`, a repository or Hibernate.

- `-voyages: VoyageService`, `-vessels: VesselService`, `-ports: PortService`, `-alerts: AlertService`
- `-incidents: IncidentService`, `-chat: ChatService` (row 19b)
- `-simulation: SimulationService`, `-map: MapService`, `-reports: ReportService`, `-events: FleetEventPublisher`

## «interface» DispatcherTab

A tab of the Dispatcher screen; told when it is selected, so it reloads its data and takes the shared map.

- `+shown(): void`

## DispatcherText

The texts of the Dispatcher screen, without Swing (unit-tested): voyage title, status, distance, arrival and fuel check (FR-25, FR-37), diversion categories (Needs override shown as "Dangerous"), options and fuel verdicts (FR-79, FR-90), the fuel on board, reserve and range with the assistance advice, the clock state (FR-57), alert headlines, the FR-73 banner text and recalculation results. It also reads the typed departure time and finds the port nearest to a map click (FR-23).

- `+DEPARTURE_PATTERN: String = "yyyy-MM-dd HH:mm"`, `+NOT_AVAILABLE: String`, `+ASK_FOR_ASSISTANCE: String`
- `+parseDeparture(text: String): LocalDateTime` (static; `ValidationException` with an example)
- `+title(voyage)`, `+status(voyage)`, `+distance(voyage)`, `+eta(voyage)`, `+fuelCheck(voyage)`: `String` (static)
- `+category(category: DiversionCategory)`, `+option(option: DiversionOption)`, `+fuelShortVerdict(fuel: FuelCheck)`, `+fuelVerdict(fuel: FuelCheck)`, `+fuelOnBoard(fuel: FuelCheck)`, `+fuelRange(rangeNm: double)`: `String` (static)
- `+noOptionWithinFuelRange(recommendation: DiversionRecommendation): boolean` (static)
- `+recalculated(voyage: Voyage): String`, `+recheck(voyages: Collection<Voyage>): String`, `+recheckSummary(count: int): String` (static)
- `+status(voyage: Voyage, vessel: VesselMark): String`, `+statusIsProblem(voyage: Voyage, vessel: VesselMark): boolean` (static; PR #23: "At destination - <port>", "At port · waiting for a route")
- `+clock(running: boolean, speed: double): String` (static)
- `+nearestPort(ports: List<Port>, point: GeoPoint): Port` (static)

## DiversionAdvisor

Works out the categorised options for a voyage without a route (FR-27, FR-28, FR-68, FR-69, FR-73, FR-79; proposed FR-90), in `service.voyage`. It checks no role, because the no-route alert uses it too; `VoyageService.recommendDiversion` is the Dispatcher's entry point (NFR-11). It never changes a voyage. The rules (1 to 7) are in `docs/DESIGN_CHANGES.md`.

- `~INSIDE_STEP_NM: double = 0.1` (distances inside zones are ranked in steps of this size, so a port ranks before exit-and-hold on the same exit leg)
- `-routing: RoutingService`
- `-ports: PortRepository`
- `-fuel: FuelService`
- `+DiversionAdvisor(routing: RoutingService, ports: PortRepository, fuel: FuelService)`
- `+advise(voyage: Voyage): DiversionRecommendation`

## «enumeration» DiversionCategory

How an option is offered, in `service.voyage`.

- `RECOMMENDED` (at most one; may still need an override for a zone)
- `AVAILABLE`
- `NEEDS_OVERRIDE` (port inside an active zone, a route that enters one, or beyond the fuel range: FR-29, FR-79)
- `HOLD`

## DiversionOption

One option for a voyage without a route; a record in `service.voyage`, with the nested enum `Kind` = `PORT`, `EXIT_AND_HOLD`, `HOLD_HERE`, and, added on PR #23 (approved extension of FR-90), `STAY_AT_PORT` (a vessel at a port stays instead of holding position), `REQUEST_EXIT_ROUTE` (FR-68, never recommended) and `PROCEED_THROUGH` (the Dispatcher override of FR-29 along the route with least distance inside the zones, never recommended). Only `EXIT_AND_HOLD` and `HOLD_HERE` have no port; the other kinds name one (the port to divert to, the port to stay at, or the destination).

- `-category: DiversionCategory`
- `-kind: Kind`
- `-port: Port` (null for `EXIT_AND_HOLD` and `HOLD_HERE`)
- `-route: RouteResult`
- `-insideZonesNm: double`
- `-fuel: FuelCheck`
- `-overrideRequired: boolean`
- `-reason: String`
- `+totalNm(): double`
- `+withinFuelRange(): boolean`
- `+with(newCategory: DiversionCategory, newReason: String): DiversionOption`

## DiversionRecommendation

The ranked options with the recommended one first; a record in `service.voyage`, with the nested enum `Situation` = `ROUTE_EXISTS`, `EXIT_ROUTE_EXISTS`, `OUTSIDE_BLOCKED`, `INSIDE_BLOCKED`, `NO_SAFE_WATER`, `NOTHING_REACHABLE`, `AT_DESTINATION` (PR #23: the vessel is already at its destination; no options). At most one option is recommended.

- `-situation: Situation`
- `-options: List<DiversionOption>`
- `-fuelRangeNm: double`
- `-message: String`
- `+recommended(): Optional<DiversionOption>`

## DivertOption

A port a voyage can be diverted to (FR-28); a record in `service.voyage`.

- `-port: Port`
- `-route: RouteResult`
- `-fuel: FuelCheck`
- `+selectableWithoutOverride(): boolean` (false if the fuel cannot reach the port, FR-79)

## DistanceBasedFuelStrategy

- `-defaultBurnPerNm: DoubleSupplier`
- `+DistanceBasedFuelStrategy(defaultBurnPerNm: DoubleSupplier)`
- `+estimateFuel(route: RouteResult, vessel: Vessel): double`

## ErrorDialogs

`ui.common`. Shows error and information dialogs with plain messages and logs unexpected errors (NFR-06, NFR-28).

- `+show(parent: Component, error: Throwable): void` (static)
- `+showMessage(parent: Component, message: String): void` (static)
- `+showStartupFailure(error: Throwable): void` (static)
- `+logIfUnexpected(error: Throwable): void` (static)

## ExitRouteStrategy

- `-builder: RouteGraphBuilder`
- `-next: RouteStrategy`
- `+ExitRouteStrategy(builder: RouteGraphBuilder, next: RouteStrategy)`
- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult`
- `-nearestSafePoint(geometry: RouteGeometry, point: GeoPoint): GeoPoint`

## FirstAdministratorDialog

Modal dialog shown at start-up when `AdminBootstrap.isNeeded()` is true. It only collects the user name, the password and its confirmation; the checks and the saving are in `AdminBootstrap`, and the call runs in a `SwingWorker` (NFR-03). Cancelling or closing it creates nothing and the program ends.

- `+MINIMUM_SIZE: Dimension`
- `-bootstrap: AdminBootstrap`
- `-usernameField: JTextField`
- `-passwordField: JPasswordField`
- `-confirmationField: JPasswordField`
- `+FirstAdministratorDialog(bootstrap: AdminBootstrap)`
- `+showDialog(bootstrap: AdminBootstrap): boolean` (static; true if the account was created)
- `+onCreate(): void`
- `+wasCreated(): boolean`

## FixedWidthPanel

`ui.common`, extends `JPanel`. Holds one component at a fixed width and its own height (layout helper).

- `+FixedWidthPanel(child: JComponent, width: int)`

## FleetEvent

- `-type: FleetEventType`
- `-payload: Object`
- `-timestamp: LocalDateTime`
- `-external: boolean` (row 20a: `true` for an event the change poller published after another window changed something; services ignore it)
- `+external(type: FleetEventType, payload: Object): FleetEvent` (static)
- `+getType(): FleetEventType`
- `+getPayload(): Object`
- `+isExternal(): boolean`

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
- `PORT_CHANGED` (approved extension "Edit ports": a port was moved; the payload is the `Port`)

## FleetFileReader

`service.fleet`. Reads the TA's fleet JSON file with Jackson and checks every record (units, `[latitude, longitude]`
order, required fields, ranges); never changes the file (FR-11, FR-12, FR-15, NFR-25). Used by `ImportService`.

- `+read(file: Path, problems: List<String>): FleetFile` (adds every problem found to `problems`)

## FleetFile

`service.fleet`, record. The contents of a fleet JSON file after reading, before anything is saved (FR-11, FR-12).

- `scenarioName: String`, `water: List<GeoPoint>`, `ports: List<PortRecord>`, `vessels: List<VesselRecord>`
- nested records `PortRecord(code, name, position)` and `VesselRecord(code, name, cargoType, speedKnots, heading, fuelT, status, position)`

## FleetOpsException

- `-message: String`
- `+getMessage(): String`

## FleetTab

The Fleet tab: search and filter (FR-10), add (FR-07), edit (FR-08), retire (FR-09, FR-76 message from the service); the position is picked on the map. Vessels with status Position Invalid are counted and corrected by a map click through `VesselService.updatePosition` (FR-71). A vessel selected on the map is selected in the list; selecting a row selects the vessel on the map and centres on it at the current zoom (a docked vessel outlines its port tile), except while a position is picked (`feature/map-declutter-selection`).

- `-vessels: VesselService`
- `-host: MapHost`
- `-vesselTable: JTable`
- `+FleetTab(vessels: VesselService, host: MapHost)`
- `+shown(): void`, `+reload(): void`
- `+saveVessel(): void`
- `+pointPicked(point: GeoPoint): void`, `+vesselSelected(vessel: VesselMark): void`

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
- `+RANGE_REFERENCE_NM: double = 100`
- `+rangeNm(vessel: Vessel): double` (NM the fuel above the reserve lasts; assumes fuel grows with distance)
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

## GeoPolygon

`domain.model`. An immutable polygon that answers geometry questions without a database; used by `NavigableArea` and
`RestrictedArea`.

- `+GeoPolygon(corners: List<GeoPoint>)` (at least 3 points)
- `+getVertices(): List<GeoPoint>`
- `+contains(point: GeoPoint): boolean` (edge counts as inside)
- `+intersects(from: GeoPoint, to: GeoPoint): boolean`
- `+distanceNmTo(point: GeoPoint): double`

## HelpRequestBanner

The notice above the Dispatcher tabs at login: "N help requests are waiting for an answer." with "Show them" (opens the Incidents tab filtered to the open help requests) and a close button (FR-82). Known simplification: it counts every help request still Open, not only those created while no Dispatcher was logged in (`docs/DESIGN_CHANGES.md`, row 19b).

- `+HelpRequestBanner(incidents: IncidentService, showThem: Runnable)`
- `+reload(): void`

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
- `+delete(id: ID): void` (writes the delete at once, inside the current transaction, so a later insert may take a unique value of the deleted record; `feature/zone-edit-merge`)

## HibernateRestrictedAreaRepository


## HibernateUserRepository


## HibernateUtil

- `-sessionFactory: SessionFactory`
- `+getSessionFactory(): SessionFactory`

## HibernateVesselRepository


## HibernateVoyageRepository


## Html

`ui.common`. Turns plain text into escaped HTML so Swing labels wrap it.

- `+body(text: String): String` (static)

## ImportService

- `+importFleet(file: File, onDuplicate: String): String`
- `+validatePolygon(area: NavigableArea): void`
- `+checkPositions(): List<String>`

## ImportTab

The Data Import tab (FR-11 to FR-15, FR-86): choose the file (`data/fleet_adjusted.json` is preselected when present), choose skip or update for existing IDs, import in the background and show the service's summary, or the list of problems of a refused file such as `fleet.json`.

- `-imports: ImportService`
- `+ImportTab(imports: ImportService, afterImport: Runnable)`
- `+importFleetData(): void`
- `+shown(): void`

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

The vessel, position, time and active voyage of a report come from the Vessel Operator's account, not from the draft. Each new record is saved with its alert in one transaction; each status change goes to the audit log (old status, new status, user, time). Responding to an Open record makes it Acknowledged; a Resolved record cannot be changed. The record's alert follows its status (row 19b): Acknowledged or In Progress acknowledges it, Resolved resolves it with the note "auto-resolved", both as the Dispatcher and audited; when a vessel has no help request left in status Open, its reminder is resolved too. After each change `INCIDENT_REPORTED` is published, with an `Incident` or an `AssistanceRequest` as payload.

- `+MAX_TEXT_LENGTH: int = 2000`
- `+reportIncident(incident: Incident): Incident` (only type, severity and description of the draft are used)
- `+requestAssistance(request: AssistanceRequest): AssistanceRequest` (only assistance type and optional incident are used)
- `+assign(requestId: int, expectedVersion: int, dispatcherId: int): AssistanceRequest`
- `+assignToMe(requestId: int, expectedVersion: int): AssistanceRequest` (row 19b; help requests only, incidents have no assignee)
- `+IncidentService(..., auth: AuthService, previousPresence: Supplier<Optional<LocalDateTime>>)` (the ten-argument constructor passes an empty supplier, so every open request counts)
- `+countWaitingHelpRequests(): int` (FR-82 notice at Dispatcher login: help requests still Open that were created after the latest time a Dispatcher was present before this login; every open request if that time is unknown)
- `+respondToIncident(incidentId: int, expectedVersion: int, text: String): Incident`
- `+respondToRequest(requestId: int, expectedVersion: int, text: String): AssistanceRequest`
- `+updateIncidentStatus(incidentId: int, expectedVersion: int, status: IncidentStatus): Incident`
- `+updateRequestStatus(requestId: int, expectedVersion: int, status: IncidentStatus): AssistanceRequest`
- `+listIncidents(status: IncidentStatus, severity: IncidentSeverity, vesselId: Integer): List<Incident>`
- `+listRequests(status: IncidentStatus, vesselId: Integer): List<AssistanceRequest>`
- `+myIncidents(): List<Incident>`
- `+myRequests(): List<AssistanceRequest>`

## IncidentDetailPanel

The detail of the selected incident or help request in the Incidents tab (row 19b): what was reported, status, assignee of a help request, the response. Respond (asks "This replaces your earlier response. Continue?" when one exists; one response per record), the four statuses (FR-50, audited by the service, FR-52) and "Assign to me" for help requests.

- `+IncidentDetailPanel(incidents: IncidentService, width: int, changed: Runnable, reload: Runnable)`
- `+showRecord(row: CaseRow): void`
- `+onRespond(): void`
- `+onStatus(status: IncidentStatus): void`
- `+onAssign(): void`
- `+focusResponse(): void`

## IncidentsTab

The Incidents tab of the Dispatcher screen (row 19b): one list of incidents and help requests, newest first, with filters for type, status, severity (incidents only; help requests show "-") and vessel (FR-49); help requests still Open are highlighted (FR-82). Below it the `IncidentDetailPanel`; on the right the shared map and the `ChatPanel`. Selecting a row selects and centres its vessel on the map.

- `+IncidentsTab(incidents: IncidentService, chat: ChatService, vessels: VesselService, host: MapHost, events: FleetEventPublisher)`
- `+shown(): void`
- `+reload(): void`
- `+showWaitingHelpRequests(): void`
- `+focusResponse(): void`

## IncidentText

Texts of the Alerts and Incidents tabs and the chat, without Swing (row 19b): severity and assignee columns ("-" where a column does not apply), the FR-82 notice, the FR-83 stale-copy message, chat headings, who handled an alert.

- `+NONE: String = "-"`
- `+REPLACE_RESPONSE: String`
- `+severity(row: CaseRow): String`
- `+assignee(row: CaseRow): String`
- `+person(user: User): String`
- `+waitingNotice(count: int): String`
- `+staleCopy(what: String): String`
- `+isStale(error: Throwable): boolean`
- `+chatRecord(message: ChatMessage): String`
- `+chatHeading(message: ChatMessage, withRecord: boolean): String`
- `+handledBy(alert: Alert): String`
- `+note(alert: Alert): String`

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

## JdbcAuditLogRepository

`AuditLogRepository` for work that runs in a JDBC transaction (NFR-07), such as a settings restore; `HibernateAuditLogRepository` cannot join that transaction. It is append-only: `save` inserts a new entry and rejects a saved one, `delete` throws `UnsupportedOperationException`.

- `-db: DatabaseManager`
- `+JdbcAuditLogRepository(db: DatabaseManager)`
- `+findByEntity(type: AuditEntityType, id: int): List<AuditLog>` (oldest first)

## JdbcChangeStampRepository

Row 20a. `ChangeStampRepository` with one parameterless statement (a derived table per watched table, each read once), a 5 s query timeout, and `PreparedStatement` as always (NFR-12).

- `+JdbcChangeStampRepository(db: DatabaseManager)`
- `+read(): ChangeStamp`

## JdbcReportRepository

- `-db: DatabaseManager`
- `+saveReport(report: Report): void`
- `+saveSnapshot(snapshot: SettingsSnapshot): void`

## JdbcSettingsRepository

- `-db: DatabaseManager`
- `+get(key: String): SystemSetting`
- `+getRules(): List<AlertRule>`

## JdbcUnitOfWork

`UnitOfWork` for the JDBC repositories (NFR-07). It opens the transaction of `DatabaseManager`, which the JDBC repositories on the same thread join; `HibernateUnitOfWork` does not cover them. A unit started inside another one joins it.

- `-db: DatabaseManager`
- `+JdbcUnitOfWork(db: DatabaseManager)`
- `+inTransaction(work: Supplier<T>): T` (commits when the work returns, rolls back and rethrows if it throws)
- `+afterCommit(action: Runnable): void`

## LabelLayout

Decides which names the map shows at the current zoom (no Swing, unit-tested). Each kind of name has a smallest zoom and a priority; a name that would overlap a placed name or an obstacle (vessel marker, legend, header) is left out; a forced name (the selected vessel) is always drawn.

- `+PADDING: double`
- `+minScale(kind: MapLabel.Kind): double` (static)
- `+priority(kind: MapLabel.Kind): int` (static)
- `+choose(candidates: List<Candidate<K>>, obstacles: List<Box>, scale: double, screen: Box): List<Candidate<K>>` (static)
- `+placeAlways(names: List<Alternatives<K>>, obstacles: List<Box>, screen: Box): List<Candidate<K>>` (static, PR #23: for names that are never dropped, such as port names; each takes the first alternative box that covers nothing and lies inside the screen, else the one that covers least)
- `+PORT_DECLUTTER_BAR_NM: double = 100`, `+declutterPortNames(scaleBarNm: double): boolean` (static; true for a bar longer than 100 NM) and `+placeIfFree(names: List<Alternatives<K>>, obstacles: List<Box>, screen: Box): List<Candidate<K>>` (static; a name with no free alternative is left out) (`feature/map-declutter-selection`: port names zoomed out; the highlighted port's name is always placed first)
- nested records `Box(x, y, width, height)`, `Candidate<K>(key, kind, box, forced)` and `Alternatives<K>(key, kind, options)`

## PolygonWktConverter

`domain.model`, implements `AttributeConverter<List<GeoPoint>, String>`. Stores polygon corners as WKT text
(longitude first, as WKT requires; NFR-25) in `navigable_area.polygon_wkt`.

- `+convertToDatabaseColumn(corners: List<GeoPoint>): String`
- `+convertToEntityAttribute(wkt: String): List<GeoPoint>`

## LogoBadge

`ui.common`, extends `JComponent`. The FleetOps logo drawn with Java2D (no image file).

- `+LogoBadge(size: int)`

## PortClusterLayout

In `ui.map` (approved extension "Port cluster display", UI only; no Swing, unit-tested). Where the vessels at one port are drawn. Nothing is drawn for a port whose square is off the screen (more than `EDGE_MARGIN_PX` outside). **Tile mode** (the scale bar shows more than 1 NM): one tile "anchor N" beside the square, also for one vessel, no vessel marker. **Ring mode** (1 NM or less): the vessels stand on a ring of `RADIUS_PX` pixels (the same at every zoom), from the top, clockwise, newest arrival first; one vessel stands at the top, next to the square. At most `MAX_ON_RING` are drawn; the next place is a "+N" chip, `OVERFLOW_OFFSET_PX` outside the ring. The selected vessel is always drawn on the ring (it takes the oldest place). Only the first `NAMED` vessels get a name. A ring at the edge moves inward by at most `RADIUS_PX` and turns in steps to avoid overlays.

- `+RADIUS_PX: double = 38`, `+MAX_ON_RING: int = 6`, `+NAMED: int = 3`, `+FOOTPRINT_PX: double = 30`, `+OVERFLOW_OFFSET_PX: double = 22`, `+STEP_DEGREES: int = 15`, `+TILE_GAP_PX: double = 8`, `+EDGE_MARGIN_PX: double = 4`
- `+layout(cx, cy, newestFirst, selectedId, screen, obstacles, ringMode: boolean, overflowSize, tileSize): Cluster` (static)
- nested records `Slot(vesselId, x, y, named)` and `Cluster(slots, overflowChip, hidden, collapsed, portChip, ring, visible)`

## PortClusters

In `ui.map` (same extension, no Swing). Groups the vessels of a snapshot by the port they are at and works out where each is drawn.

- `+NEWEST_FIRST: Comparator<VesselMark>` (latest position change first, vessels without one last, then by vessel id)
- `+place(snapshot, viewport, selectedId, screen, obstacles, ringMode: boolean, overflowSize, portChipSize): Placement` (static; every port with vessels gets a cluster; a docked vessel is drawn only on a visible ring)
- `+place(..., overflowSize, tileSize: IntFunction<double[]>): Placement` (static, PR #25: each tile as wide as its count; in tile mode a tile that would cover another tile or another port's square moves to the nearest free spot with `ChipLayout` and gets a thin line to its port, `~spreadTiles`)
- nested records `PortCluster(port, x, y, vessels, layout)` and `Placement(clusters, positions)` with `cluster(portId)`

## PortVesselList

In `ui.map` (same extension). The list of all vessels at one port, opened from the "+N" chip or the port's tile: a fixed header "Port · N vessels" with a "Zoom to port" button and a close button (a cross drawn with Java2D) above a `JScrollPane` (vertical scrollbar; at most 8 rows or 60 percent of the map's height), rows with the state marker, name and the state in words (the Condition column of the fleet table). Click or Enter selects the vessel, Esc closes. The rows are replaced in place, so the scroll position survives clock updates.

- `+PortVesselList(onSelect: IntConsumer, onClose: Runnable, onZoom: Runnable)`
- `+show(port: PortMark, newestFirst: List<VesselMark>, selectedId: Integer, mapHeight: int): void`
- `+portId(): int`, `+focusRows(): void` (a click or Esc outside it closes it through the map; clicks on it never reach the map)

## MapSizes

In `ui.map` (PR #25, no Swing, unit-tested). The fixed pixel sizes of the port square, vessel marker, badges, selection ring and the port's count tile; nothing takes the zoom, the scale bar or the map size.

- `+PORT_SQUARE_PX = 8`, `+MARKER_LENGTH_PX = 17`, `+MARKER_WIDTH_PX = 13`, `+BADGE_PX = 9`, `+SELECTION_RADIUS_PX = 13`, `+TILE_PAD_X_PX = 5`, `+TILE_PAD_Y_PX = 3`, `+TILE_ICON_PX = 9`, `+TILE_ICON_GAP_PX = 3`
- `+tileSize(textWidth: double, textHeight: double): double[]` (static; padding + icon + gap + count + padding wide, count + 2 x 3 px high)
- `+tileIconCentreX(tileX: double): double`, `+tileTextX(tileX: double): double` (static)

## WrappedLabel

`ui.common`, extends `JLabel`. Wraps plain text at a fixed width and reports the wrapped height, so long messages are
never cut off (NFR-06).

- `+WrappedLabel(width: int)`, `+WrappedLabel(text: String, width: int)`
- `+setPlainText(text: String): void`

## StatusBar

The bar at the bottom of `MainFrame` (approved extension, as in the mockups): "Simulation clock: ...", "Restricted areas active: N" and "Database: connected" or "not reachable". Reads `StatusService` in the background every 2 s while it is on screen and keeps the last texts if a reading fails.

- `+StatusBar(service: StatusService)`
- `+refresh(): void`

## StatusService

`service.admin`. What the status bar shows; any logged-in user. The clock is the one of this program window; the database state comes from `ChangePoller::isDatabaseReachable`. A database problem gives `activeAreas = -1` and `databaseReachable = false`, not an exception.

- nested record `Status(clockRunning: boolean, clockSpeed: double, activeAreas: int, databaseReachable: boolean)`
- `+StatusService(auth: AuthService, areas: RestrictedAreaRepository, simulation: SimulationService, databaseReachable: BooleanSupplier)`
- `+current(): Status`

## StartupWindow

`ui.frame`, extends `JWindow`. The small window shown while FleetOps connects to the database at start-up.

- `+StartupWindow()`

## RoleLabels

`ui.common`. The words every screen uses for a role (FR-02).

- `+displayName(role: Role): String`, `+consoleName(role: Role): String`, `+description(role: Role): String` (static)

## ZoneEditModel

`ui.map`, `feature/zone-edit-merge` (record, no Swing, unit-tested). The shape of a restricted area while it is edited with the mouse (FR-18).

- `-corners: List<GeoPoint>`, `+MIN_CORNERS: int = 3`
- `+moveCorner(index: int, to: GeoPoint): ZoneEditModel`, `+moveAll(dLat: double, dLng: double): ZoneEditModel`
- `+insertCorner(edge: int, at: GeoPoint): ZoneEditModel`, `+deleteCorner(index: int): ZoneEditModel` (never below 3), `+canDeleteCorner(): boolean`, `+edgeMidpoint(index: int): GeoPoint`
- `+problem(): String` (null when valid; the same check as the service, `PolygonValidator`), `+isValid(): boolean`
- `+cornerAt(screen, x, y, tolerance): int`, `+edgeMidpointAt(screen, x, y, tolerance): int`, `+inside(screen, x, y): boolean` (static hit tests on screen points)

## ZoneGeometry

`service.fleet`, `feature/zone-edit-merge` (no Swing, JTS, unit-tested). The geometry of the overlap rule.

- `+overlaps(a: List<GeoPoint>, b: List<GeoPoint>): boolean` (static; insides meet, touching is not an overlap)
- `+union(shapes: List<List<GeoPoint>>): Optional<List<GeoPoint>>` (static; empty unless one polygon without holes)
- `+area(shape: List<GeoPoint>): double` (static; square degrees, for comparisons)

## OverlappingZoneException

`exception`, `feature/zone-edit-merge`: an area that is created, edited or activated overlaps other active areas; nothing was saved. Extends `FleetOpsException`.

- `-overlapped: List<String>` (names), `+OverlappingZoneException(areaName: String, overlapped: List<String>)`, `+getOverlapped(): List<String>`

## ZoneLabelLayout

In `ui.map` (`feature/map-declutter-selection`, no Swing, unit-tested). Where a restricted area's name is written inside the area, like the sea names (FR-22): horizontal lines through the part of the polygon on the screen; for each font size, largest first, the widest free stretch whose lines at the top, middle and bottom of the text all have room for it with a margin. A wide area gets the largest font, a narrow one a smaller font; an area too small for `MIN_FONT` gets no name. The full "name · risk" text is the area's tooltip.

- `+MIN_FONT: float = 8`, `+MAX_FONT: float = 14`, `+FILL: double = 0.85`
- `+MAX_BAR_NM: double = 100`, `+FALLBACK_FONT: float = 8` and `+showNames(scaleBarNm: double): boolean` (static; PR #25: names only up to a 100 NM scale bar)
- `+place(corners: List<double[]>, widthPerPoint: double, heightPerPoint: double, screen: Box): Optional<Label>` (static)
- `+placeOrCentre(corners, widthPerPoint, heightPerPoint, screen): Optional<Label>` (static; PR #25: an area too small for the text gets it centred on its centroid in `FALLBACK_FONT`, reaching past its edge)
- nested record `Label(x, y, fontSize, box, inside)`

## ChipLayout

In `ui.map` (PR #23, no Swing, unit-tested). Placed the zone label chips (FR-22) so that none covered another chip or a fixed part of the map. Since `feature/map-declutter-selection` the zone names are written inside the areas (`ZoneLabelLayout`) and no chip is placed any more; the map uses only `overlap` to put the port list where it covers least of the ring. `place` stays with its tests.

- `+GAP: double = 4`
- `+place(desired: List<Box>, fixed: List<Box>, area: Box): List<Box>` (static)
- `~overlap(box: Box, blockers: List<Box>): double` (static)

## MinExposureRouter

In `strategy.route` (PR #23). The route that crosses the active zones as little as possible: a Dijkstra over the nodes and zone corners (`RouteGeometry.exposureNodes`) with the cost (NM inside zones, total NM) compared in that order, so the fewest NM inside wins and the shortest decides ties. Edges are allowed wherever the line stays in water. Not a `RouteStrategy`, because the route may cross a zone.

- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult` (throws `NoRouteAvailableException` if a point is not in water or there is no path)

## LeastExposureRouter

In `strategy.route`. The route with the fewest NM inside active zones, then the shortest, for a start or destination inside a zone. It compares the composed route (exit leg to the nearest safe point on each side of the blocked region, normal route, entry leg into the destination's zone) with the route through the water only, and keeps the composed one on a tie so its exit leg stays marked. It does not implement `RouteStrategy`, because its routes may cross a zone.

- `-builder: RouteGraphBuilder`
- `-normal: RouteStrategy`
- `+LeastExposureRouter()`
- `+LeastExposureRouter(normal: RouteStrategy)`
- `+LeastExposureRouter(builder: RouteGraphBuilder, normal: RouteStrategy)`
- `+findRoute(from: GeoPoint, to: GeoPoint, area: NavigableArea, zones: List<RestrictedArea>): RouteResult`

## LiveMapPanel

The live map (FR-22, FR-53 to FR-55), drawn with Java2D from stored data and the bundled label file only (NFR-26). It implements `FleetEventListener`: while it is on screen it is subscribed to the publisher (in `addNotify`, removed in `removeNotify`), moves each event to the Swing thread, merges a burst with a short timer and reloads the snapshot in a `SwingWorker` (NFR-02, NFR-03). The background is cached; when only vessels changed, only their old and new places are repainted. No business logic, no repository: it draws what its `MapDataSource` returns.

- `+REFRESH_DELAY_MS: int`
- `-snapshot: MapSnapshot`
- `-viewport: MapViewport`
- `-mode: MapMode`
- `-listeners: List<MapListener>`
- `+LiveMapPanel(source: MapDataSource, publisher: FleetEventPublisher)`
- `+paintComponent(g: Graphics): void`
- `+toGeoPoint(point: Point): GeoPoint`
- `+onEvent(fleetEvent: FleetEvent): void`
- `+setMode(mode: MapMode): void`, `+getMode(): MapMode`
- `+addMapListener(listener: MapListener): void`, `+removeMapListener(listener: MapListener): void`
- `+refresh(): void`, `+fitToWater(): void`, `+setTitle(title: String): void`
- `+getSnapshot(): MapSnapshot`, `+getSelectedVessel(): VesselMark`
- `+setMeasureEnabled(enabled: boolean): void`, `+getMeasure(): MeasureModel`, `+clearMeasure(): void` (PR #23: the Measure toggle; turned on by the Dispatcher and Administrator screens only)
- `+toggleOverlay(overlay: Overlay): void`, `+hideAllOverlays(): void`, `+showAllOverlays(): void`, `+overlays(): OverlayState` (PR #23: collapsible overlays; "Layers" button in the toolbar)
- `+selectVessel(vesselId: int, centre: boolean): boolean` (PR #23: selection from the screen; ring, info card, optional centring at the same zoom; listeners are not called; false if the map does not show the vessel)
- `+selectPort(portId: int): boolean` (`feature/map-declutter-selection`: ring around the port's square, its name always drawn, centred at the same zoom; listeners are not called; false if the map does not show the port)
- `+selectZone(areaId: int): boolean` and `+ZONE_FIT_MAX_SCALE: double = 1500` (same branch: thicker outline, zoom to fit, never closer than 1500 px per degree; the mode and a drawing in progress are kept; listeners are not called)
- `+clearPlaceSelection(): void`, `+getSelectedPortId(): Integer`, `+getSelectedZoneId(): Integer` (one port or one area is highlighted at a time; another tab of `MapHost` clears it)
- `+setPlaceSelectionEnabled(enabled: boolean): void` (same branch, Administrator only: a click on a port or area in view mode highlights it and calls `portSelected` or `zoneSelected`; the map does not move)
- `+setZoneLabelsShown(shown: boolean): void` (same branch: the Layers menu item "Restricted area names"; the names are written inside the areas, never as chips)
- `+getDraftPolygon(): List<GeoPoint>`, `+isDraftClosed(): boolean`, `+setDraftPolygon(corners: List<GeoPoint>, closed: boolean): void`, `+clearDraft(): void`
- `+isDraftValid(): boolean`, `+draftProblem(): String` (`feature/zone-edit-merge`); on a closed draft in `DRAW_POLYGON` the mouse drags a corner, inserts a corner from an edge's midpoint handle, moves the whole shape from inside, and a right-click deletes a corner (never below 3); listeners hear each step through `polygonChanged`; an invalid draft is drawn in the warning colour
- `+getPickedPoint(): GeoPoint`, `+clearPickedPoint(): void`
- `+getToolTipText(e: MouseEvent): String` (vessel, port, or area: "name · risk" in bold and the description, HTML, at every zoom; the port name also where port names are decluttered)

## LoginFrame

The login window (FR-01). The login runs in a `SwingWorker` because hashing the password takes a moment (NFR-03). Every message is the plain text of the exception (NFR-06): a wrong user name or password, a blocked account with "Please try again in N minutes." (NFR-27), a deactivated account. An unexpected error is logged and shown as the standard plain message (NFR-28).

- `+MINIMUM_SIZE: Dimension`
- `-auth: AuthService`
- `-onLoggedIn: Consumer<User>`
- `-usernameField: JTextField`
- `-passwordField: JPasswordField`
- `+LoginFrame(auth: AuthService, onLoggedIn: Consumer<User>)`
- `+onLogin(): void`

## MainFrame

The window after login (FR-02, FR-06): a header with "Signed in as X (Role)" and a Log out button, and the screen of the user's role below it. Which screen a role gets comes from `RoleViews`; what logging out does comes from the `onLogout` callback (`Main` ends the session and opens a new `LoginFrame`).

- `+MINIMUM_SIZE: Dimension`
- `-currentUser: User`
- `-views: RoleViews`
- `+MainFrame(user: User, views: RoleViews, onLogout: Runnable)`
- `+MainFrame(user: User, views: RoleViews, onLogout: Runnable, status: StatusService)` (adds the `StatusBar` at the bottom; `null` gives no bar)
- `+showRoleView(role: Role): void`
- `+onLogout(): void`

## «interface» MapDataSource

Where `LiveMapPanel` gets what it draws; in the application `context.map()::snapshot`. Called off the Swing thread.

- `+load(): MapSnapshot`

## MapHitTester

What is under the mouse (no Swing, unit-tested).

- `+contains(polygon: List<GeoPoint>, point: GeoPoint): boolean` (static; ray casting)
- `+nearest(items: List<T>, position: Function<T, GeoPoint>, viewport: MapViewport, x: double, y: double, tolerancePx: double): T` (static)
- `+topmostContaining(items: List<T>, corners: Function<T, List<GeoPoint>>, point: GeoPoint): T` (static)

## MapHost

`ui.map`, public since row 19a (before: package-private in `ui.admin`). Shares one `LiveMapPanel` between the tabs of a role screen that need a map (the Administrator's Fleet, Ports and Restricted Areas tabs, the Dispatcher's Dashboard and Voyages tabs): only the selected tab holds it and gets its clicks, so one map subscribes to events (NFR-02).

- `-map: LiveMapPanel`
- `-listener: MapListener`
- `+MapHost(map: LiveMapPanel)`
- `+map(): LiveMapPanel`
- `+showIn(slot: JPanel, tabListener: MapListener): void` (view mode, swaps the listener, moves the panel; another tab clears the highlighted port or area)

## MapLabel

A place name from the bundled label file (record).

- `-text: String`
- `-kind: MapLabel.Kind` (`COUNTRY`, `SEA`, `STRAIT`; `PORT` and `VESSEL` for names from the data)
- `-position: GeoPoint`

## MapLabels

Reads `src/main/resources/map/labels.json` from the class path once (NFR-26); invalid entries are skipped and logged.

- `+RESOURCE: String`
- `+bundled(): List<MapLabel>` (static)
- `+read(in: InputStream): List<MapLabel>` (static)

## «interface» MapListener

What the user does on the map; the embedding screen implements what it needs. Called on the Swing thread.

- `+vesselSelected(vessel: VesselMark): void` (null when cleared)
- `+pointPicked(point: GeoPoint): void`
- `+polygonChanged(corners: List<GeoPoint>): void`
- `+polygonClosed(corners: List<GeoPoint>): void`
- `+snapshotLoaded(snapshot: MapSnapshot): void` (row 19a: after each shown snapshot, so a screen can list the same data without loading it twice)
- `+portSelected(port: PortMark): void`, `+zoneSelected(zone: ZoneShape): void` (`feature/map-declutter-selection`: a click on a port or area while place selection is on)

## «enumeration» MapMode

- `VIEW`
- `PICK_POINT`
- `DRAW_POLYGON`
- `MEASURE` (PR #23: the measure tool; clicks add points)

## MapService

Read-only service behind the live map (FR-53). Administrators and Dispatchers see every vessel that is not retired; a Vessel Operator only the assigned vessel and its voyage (FR-60, NFR-11). Only an Administrator also gets the inactive areas (`inactiveZones`); every other role gets none. Decides each vessel's colour state (FR-54, FR-67) with the order help requested > route blocked > low fuel > normal (the SRS fixes no order).

- `+MapService(vessels: VesselRepository, ports: PortRepository, areas: RestrictedAreaRepository, voyages: VoyageRepository, alerts: AlertRepository, requests: AssistanceRequestRepository, auth: AuthService)`
- `+MapService(..., auth: AuthService, positions: PositionCheck)` (PR #23: the tolerance that decides `VesselMark.atPort`; the shorter one uses the default 0.5 NM)
- `+snapshot(): MapSnapshot`

## MapSnapshot

What the map shows at one moment (record, immutable lists, equal when the content is equal).

- `-water: List<GeoPoint>`
- `-ports: List<PortMark>`
- `-vessels: List<VesselMark>`
- `-routes: List<RouteLine>`
- `-zones: List<ZoneShape>` (active areas only)
- `-inactiveZones: List<ZoneShape>` (inactive areas; Administrator only, drawn as a grey dashed outline)
- `+MapSnapshot(water, ports, vessels, routes, zones)` (without inactive areas)
- `+empty(): MapSnapshot` (static)
- `+vessel(vesselId: int): VesselMark`
- `+routeOf(vesselId: int): RouteLine`
- nested: `VesselState` (`NORMAL`, `LOW_FUEL`, `ROUTE_BLOCKED`, `HELP_REQUESTED`, `SHELTERING` since PR #23; each with `label()`); records `PortMark(portId, code, name, location)`, `VesselMark(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId, destination, voyageStatus, alerts, atPort: PortMark, lowFuel: boolean, atPortZone: String)` (since PR #23: `atPort` null at sea, `lowFuel` for the droplet badge, `atPortZone` the active area the port lies in; 13- and 14-argument constructors stay), `AlertMark(type, severity, message)`, `RouteLine(voyageId, vesselId, points, exitLegPoints, distanceNm)`, `ZoneShape(areaId, name, description, riskLevel, corners)`

## MapSnapshotDiff

What changed between two snapshots (record, no Swing, unit-tested), so the map repaints only that (NFR-02).

- `-backgroundChanged: boolean`
- `-changedVessels: Set<Integer>`
- `+between(before: MapSnapshot, after: MapSnapshot): MapSnapshotDiff` (static)
- `+isEmpty(): boolean`

## MapViewport

Projection, pan and zoom of the map (no Swing, unit-tested). Equirectangular with the cosine of a reference latitude, north up; coordinates as [lat, lng] (NFR-25).

- `+MIN_SCALE: double`, `+MAX_SCALE: double`, `+NM_PER_DEGREE: double`
- `+setSize(width: int, height: int): void`
- `+screenX(lng: double): double`, `+screenY(lat: double): double`, `+toGeo(x: double, y: double): GeoPoint`
- `+pan(dx: double, dy: double): void`
- `+centreOn(point: GeoPoint): void` (PR #23; the zoom stays)
- `+zoomAt(factor: double, x: double, y: double): void`, `+zoom(factor: double): void`
- `+fitTo(bounds: Bounds, marginPx: int): void`
- `+visibleBounds(): Bounds`, `+version(): long`
- `+nmPerPixel(): double`, `+scaleBarNm(maxPx: double): double`, `+gridStepDegrees(minPx: double): double`
- nested record `Bounds(minLat, minLng, maxLat, maxLng)` with `of(points)`, `center()`, `contains(point)`

## MarkerRules

`service.fleet`, since PR #23. Decides a map marker (pure, unit-tested): colour = what the Dispatcher must do, plus badges. Order: help requested; inside an active restricted area, docked or at sea (red: FR-67 takes precedence over marker colours); low fuel; sheltering (violet: at a port outside zones that is not its destination, voyage waiting: no route, held or diverted); route blocked; normal (also arrived at its destination). Anchor badge at a port, droplet badge whenever low on fuel. Display only.

- nested records `Facts(helpRequested, insideActiveZone, lowFuel, blocked, atPort, atDestinationPort, voyageWaiting)` and `Marker(state: VesselState, anchor: boolean, droplet: boolean)`
- `+marker(facts: Facts): Marker` (static)
- `+urgency(state: VesselState): int` and `+mostUrgent(states: Collection<VesselState>): VesselState` (static; help requested, red, low fuel, waiting at port, normal; colours the border of a port's chip on the zoomed-out map)
- `+state(facts: Facts): VesselState` (static)

## MeasureModel

`ui.map`, since PR #23 (approved extension, UI only). The points of the measure tool and the straight-line distances with `GeoPoint.distanceNmTo`, the same great-circle distance as route lengths. Memory only. Pure, unit-tested.

- `+NOTE: String = "Straight-line distance - ignores restricted areas"`
- `+add(point: GeoPoint): void`, `+removeLast(): void`, `+clear(): void`
- `+points(): List<GeoPoint>`, `+legsNm(): List<Double>`, `+totalNm(): double`
- `+format(nm: double): String` (static; one decimal)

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

## NoRoutePanel

The "No route available" box of the planner (FR-26 to FR-29, FR-68, FR-69, FR-75, FR-79, FR-90): the cause, and the options of `VoyageService.recommendDiversion` with category, total distance, distance inside zones, fuel needed and a short fuel verdict; the fuel on board, reserve and range above them; and the advice to ask the Operator to request assistance when no option is within range. Confirming calls `divert`, `hold` or `exitAndHold`; an option that needs an override asks for the reason first. It offers `requestExitRoute` when the exit route reaches the destination, and `overrideRoute` with a reason. The options are worked out again only when the voyage's version changes.

- `+NoRoutePanel(voyages: VoyageService, onChanged: IntConsumer)`
- `+show(voyage: Voyage, routeMessage: String): void`
- `+confirmSelected(): void`
- `+onOverride(): void`

## OperatorConsole

`ui.operator`, row 20b. The Vessel Operator screen, as **two pages** (tabs, since `feature/ui-operator-tabs`): **"My vessel"** (the `StatusPanel` details card with the fuel panel on the left; the map above `MyReportsPanel` on the right; quick buttons "Report incident" and "Request assistance" that open the other page with that form) and **"Report & update"** (the `ActionsPanel` forms card, as tall as the open form, above the `OperatorChatPanel` on the left; the map for "Pick on map" on the right). Each page has two adjustable dividers (`SplitLayout`), kept while the screen is open. **One map** (`LiveMapPanel`, own vessel only, FR-60) moves into the open page through `MapHost`, so selection, zoom and the picked position never differ; leaving "Report & update" ends picking. The page titles carry badges from `UnreadTracker` ("My vessel (n)" for new Dispatcher answers or status changes, "Report & update (n)" for new Dispatcher messages), cleared when the page is opened. An account without a usable vessel sees only an explanation and no action (FR-85). It reloads on events (also those the change poller announces for other windows). The Phase 1 methods `reportIncident()`, `requestAssistance()` and `updateProgress()` are realised by `IncidentForm`, `AssistanceForm` and `ProgressPanel`, which the console contains; the console keeps the vessel as `-vessel`.

- `+OperatorConsole(services: OperatorServices, user: User)`
- `-vessel: Vessel` (was `-assignedVessel`), `-voyage: Voyage`
- `+reload(): void` (loads the vessel, the active voyage and the fuel reserve and range in the background)
- `~onSnapshot(snapshot: MapSnapshot): void`, `~onPointPicked(point: GeoPoint): void`, `~showActions(form: String): void`, `~showRequestTab(): void`
- `+PAGE_VESSEL = "My vessel"`, `+PAGE_ACTIONS = "Report & update"` (package-private constants)

### Operator screen classes (row 20b, all in `ui.operator`)

| Class | Purpose |
|---|---|
| `OperatorServices` (record) | The services the screen uses: `vessels`, `voyages`, `fuel` (since the two pages: the reserve and range of the fuel panel), `incidents`, `chat`, `map`, `events`. `Main.operatorServices(context)` fills it. |
| `UnreadTracker` | Pure. `reportsLoaded`/`reportsSeen`/`unreadReports` (a report whose status or response changed since "My vessel" was last seen; the operator's own new reports never count) and `messagesLoaded`/`messagesSeen`/`unreadMessages` (Dispatcher messages after the last one read); `title(base, count)` gives "My vessel (2)". |
| `FuelFacts` (record) | Pure. `reserveT` from `FuelService.minimumReserveT()` and `rangeNm` from `FuelService.rangeNm(vessel)`, worded as the Dispatcher's "Fuel range" (`reserve()`, `range()`, `belowReserve()`); "Unlimited" when no fuel is burned. |
| `OperatorState` (record) | Pure. `of(vessel)` gives `READY`, `NOT_LINKED` or `RETIRED` with the explanation of FR-85. |
| `OperatorStatus` (record) | Pure. `of(vessel, voyage, mark)` builds the texts of the status card with the Dispatcher's docked wording (`DispatcherText`, `MapFormat`). |
| `OperatorText` | Pure. `reportId` (INC-n, HELP-n), `type`, `status`, `response`, `incidentChoice`, `incidentSent`, `requestSent`, `progressSent`, `submitted`. |
| `ProgressRequest` (record) | Pure. `parse(position, speedText, fuelText, choice)` reads the progress form; nested enum `StatusChoice` = Keep as it is, In transit, Held. |
| `ReportDrafts` | Pure. `incident(type, severity, description)` and `request(type, linkedIncident)`: the drafts `IncidentService` reads. |
| `AssistanceFlow` | No Swing. `submit(incidents, chat, type, linked, note)`: saves the help request, then sends the note as the first chat message linked to it (the table has no description column). |
| `StatusPanel` | The "Vessel and voyage" card: sections Vessel, Voyage (with a progress bar), Fuel and Active alerts, a marker-colour chip and the docked sentence; scrolls. The fuel section shows on board, the reserve, the range and the fuel check (`showFuel(FuelFacts)`). |
| `ProgressPanel` | "Update voyage progress" (FR-58): position (current or clicked on the map), speed, fuel, voyage status; asks to confirm an implausible jump (FR-80). |
| `IncidentForm` | "Report incident" (FR-45) with the "Request assistance" button. |
| `AssistanceForm` | "Request assistance" (FR-46): kind of help, optional unresolved incident of the vessel (`setOwnIncidents`, refreshed when its tab opens), optional note, Clear. A tab of `ActionsPanel` (the first version's `AssistanceDialog` was removed). |
| `ActionsPanel` | The three forms as tabs (Update progress, Report incident, Request assistance in red) with mnemonics Alt+U, Alt+R, Alt+A; `showTab(title)`. As tall as the open form, so the chat below gets the rest. |
| `MyReportsPanel` | "My reports" (FR-51): own incidents and help requests, newest first, status and the Dispatcher's response, a summary in the heading ("3 reports · 2 not resolved · 1 waiting for an answer"), and the selected report's `ReportDetailPanel` behind a divider; `merge` is pure. `setOnLoaded(listener)` reports each load (badges). |
| `ReportDetailPanel` | The selected report: type, severity, status, submitted, closed, related incident, what was reported and the whole response. |
| `OperatorChatPanel` | "Messages with the Dispatcher" (FR-48): the own vessel's chat, by selected report or as a whole; own messages on the right, the Dispatchers' on the left; a line says where the next message goes. `setOnLoaded(listener)` reports each load (badges). |
| `HintTextField` | Package-private: a text field with a muted hint while empty. |
| `FieldRows` | Package-private: a compact form, label and field pairs side by side (`row(...)`, `wide(...)`, `atTop()`). |
| `SplitLayout` | Package-private: `keepShare(pane, share)` and `keepPreferredFirst(pane)` keep a divider in place while the window changes size until the operator drags it or clicks its arrows. `reapply(pane)` places a divider again from its rule (the forms card after a form change). |
| `OperatorDetails` (record) | Pure. `of(vessel, voyage, mark, route)`: last report time, route, departure, distance, distance still to go and progress, fuel check, route check, active alerts (`AlertLine`). |
| `VoyageProgress` (record) | Pure. `of(route, position)`: route length, distance still to go from the nearest point of the route, `fraction()`. |

The console's four areas are `JSplitPane`s (details and map, reports and chat, actions and the rest, left and right), each one-touch expandable. `LiveMapPanel` got `+fitTo(points: Collection<GeoPoint>): boolean` (display only) for "Show my voyage".

## OverlayState

`ui.map`, since PR #23. Which overlays of the live map are open, collapsed to a chip, or all hidden, in memory for the session (pure, unit-tested). Default: the legend collapsed, the others open. Nested enum `Overlay` = `TITLE`, `ZONE_LABELS`, `LEGEND`, `VESSEL_CARD`, `READOUT`, `MEASURE`, each with a chip name. Since `feature/map-declutter-selection` a collapsed `ZONE_LABELS` means the area names are switched off in Layers; it leaves no chip.

- `+isOpen(overlay: Overlay): boolean`, `+isCollapsed(overlay: Overlay): boolean`, `+isHidden(): boolean`
- `+toggle(overlay: Overlay): void`
- `+setOpen(overlay: Overlay, open: boolean): void` (same branch; shows hidden overlays again first, as `toggle` does)
- `+hideAll(): void`, `+showAll(): void`

## PasswordHasher

- `+hash(password: String): String`
- `+verify(password: String, hash: String): boolean`

## Port

- `-portId: int`
- `-code: String`
- `-name: String`
- `-country: String`
- `-active: boolean`

## PortProximity

`service.fleet`, since PR #23. Tells whether a vessel is at a port: its position lies within the position tolerance (FR-14) of the port. Derived each time, never stored. Pure, unit-tested.

- `+portAt(position: GeoPoint, ports: Collection<T>, location: Function<T, GeoPoint>, toleranceNm: double): Optional<T>` (static; the nearest port within the tolerance)
- `+isAt(position: GeoPoint, place: GeoPoint, toleranceNm: double): boolean` (static)

## «interface» PortRepository

- `+findByCode(code: String): Port`
- `+findByName(name: String): Port`
- `+getNavigableArea(): NavigableArea`

## PortService

- `+PortService(ports: PortRepository, auth: AuthService, positions: PositionCheck, voyages: VoyageRepository, audit: AuditService, work: UnitOfWork, events: FleetEventPublisher)` (approved extension "Edit ports"; before: `(ports, auth)`)
- `+addPort(port: Port): Port`
- `+updatePort(portId: int, name: String, country: String, location: GeoPoint, confirmed: boolean): Port` (approved extension "Edit ports": Administrators only; the port ID stays; unique name; a moved port must lie in the navigable water within the FR-14 tolerance; a move that unfinished voyages use throws `PortInUseException` unless confirmed; audited as `PORT`/`UPDATE` with old and new values in the same transaction; a move publishes `PORT_CHANGED`)
- `+ACTION_UPDATE: String = "UPDATE"`
- `+getNavigableArea(): NavigableArea`
- `+updateNavigableArea(navigableArea: NavigableArea): void`

## PortsTab

The Ports tab: the list with names and coordinates (FR-16) and adding a port whose location is picked on the map (`PortService.addPort`). Selecting a row edits that port's name, country and location (`PortService.updatePort`, approved extension "Edit ports"; port ID read-only, "New port" goes back to adding); a move that voyages use asks for a confirmation and is sent again as confirmed. The same selection rings the port on the map and centres on it (`LiveMapPanel.selectPort`); a click on a port on the map selects its row (and so fills the edit form) without moving the map; not while a location is picked (`feature/map-declutter-selection`). No retire: not in the SRS.

- `-ports: PortService`
- `-host: MapHost`
- `+PortsTab(ports: PortService, host: MapHost)`
- `+shown(): void`, `+reload(): void`
- `+portSelected(port: PortMark): void` (`feature/map-declutter-selection`: selects the row)

## RecheckBanner

The banner above the Dispatcher tabs (FR-73). It asks `VoyageService.voyagesToRecheck()` when the screen opens and after every restricted-area change, so it also covers changes made while no Dispatcher was logged in, and offers "Recalculate all", "Show in Voyages" and "Dismiss".

- `+RecheckBanner(voyages: VoyageService, events: FleetEventPublisher, showInVoyages: Runnable, onRecalculated: Runnable)`
- `+reload(): void`
- `+recalculateAll(): void`
- `+setExpanded(expanded: boolean): void` (PR #23: one line by default, the arrow shows the voyages)

## Report

The stored row of a report. The bytes in `payload` are a serialized `ReportData`, not this entity.

- `-reportId: int`
- `-reportType: String`
- `-generatedBy: User`
- `-generatedAt: LocalDateTime`
- `-payload: byte[]`
- `-parameters: String`

## ReportData

The content of a report: what is turned into bytes with Java serialization, stored in `reports.payload` and written to an export file (FR-61, FR-62). A normal class with a fixed `serialVersionUID` (a record would skip the version check, NFR-24). It holds only text, numbers and dates. In `domain.model`.

- `-reportType: String`
- `-parameters: String`
- `-title: String`
- `-generatedAt: LocalDateTime`
- `-generatedBy: String` (the user's full name)
- `-noData: boolean` (true when there is no voyage section, FR-88)
- `-message: String` (for a report without records: "There is no data: ...")
- `-voyages: List<VoyageSection>`
- `+ReportData(reportType, parameters, title, generatedAt, generatedBy, message, voyages)`
- `+getVoyages(): List<VoyageSection>` (unmodifiable; the other attributes have getters, `isNoData()` for the flag)

## ReportData.VoyageSection

One voyage in a report; a nested class of `ReportData` with its own fixed `serialVersionUID`.

- `-voyageId: int`
- `-vessel: String` (code and name)
- `-origin: String`
- `-destination: String`
- `-status: String`
- `-departureTime: LocalDateTime`
- `-eta: LocalDateTime`
- `-distanceNm: Double`
- `-estFuelT: Double`
- `-fuelSufficient: Boolean`
- `-route: List<double[]>` (`[latitude, longitude]` pairs)
- `-alerts: List<String>` (one line per alert)
- `-incidents: List<String>` (one line per incident)
- `+getRoute(): List<double[]>` (a copy; the other attributes have plain getters)

## «interface» ReportRepository

- `+saveReport(report: Report): void`
- `+saveSnapshot(name: SettingsSnapshot): void`

## ReportService

Only the Dispatcher and the Administrator may use reports (FR-61, NFR-11); a Vessel Operator may not. A period report holds the voyages whose departure day is in the period (both days included); a period without voyages gives a report that says there is no data (FR-88). A damaged file or one from an incompatible version is rejected with one clear message and nothing is stored (FR-65). The methods are synchronous; the UI runs them in a `SwingWorker` (NFR-03).

- `+TYPE_VOYAGE: String = "VOYAGE"` (parameter `voyageId`)
- `+TYPE_PERIOD: String = "PERIOD"` (parameters `from` and `to` as `yyyy-MM-dd`)
- `+PARAM_VOYAGE_ID: String = "voyageId"`
- `+PARAM_FROM: String = "from"`
- `+PARAM_TO: String = "to"`
- `+ReportService(reports, voyages, alerts, incidents, auth)`
- `+generate(type: String, parameters: Map<String, String>): Report` (not stored; a start after the end is rejected)
- `+saveReport(report: Report): void`
- `+loadReport(reportId: int): Report`
- `+listReports(): List<Report>` (newest first)
- `+open(report: Report): ReportData` (reads the stored content for display, FR-62)
- `+exportReport(report: Report, file: Path): void`
- `+importReport(file: Path): ReportData` (displays the file; nothing is stored)

## ReportText

Package-private, no Swing: turns a `ReportData` into text (vessel, route, distance, fuel, alerts, incidents), or the no-data message of an empty period (FR-61, FR-88).

- `~format(report: ReportData): String` (static)
- `~describe(type: String, parameters: String): String` (static)

## ReportsTab

The Reports tab (FR-61, FR-62, FR-65, FR-88): voyage report for a voyage from `VoyageService.listVoyages`, or period report with two dates; show, save, list, open, export and open an exported file. Generation and opening run in the background.

- `-reports: ReportService`
- `-voyages: VoyageService`
- `+ReportsTab(reports: ReportService, voyages: VoyageService)`
- `+shown(): void`, `+reload(): void`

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

FR-66: creating, editing (an active or an inactive area, any change) and activating take `confirmed`. Without it, a non-retired vessel inside the shape to be saved makes the method throw `VesselsInsideAreaException` listing the vessels, and nothing is saved. Deactivating and deleting never ask.

- `+RestrictedAreaService(areas: RestrictedAreaRepository, vessels: VesselRepository, auth: AuthService, events: FleetEventPublisher, audit: AuditService, work: UnitOfWork)` (`feature/zone-edit-merge`; before without `audit` and `work`)
- Overlap rule (approved extension, changes FR-72): `createArea`, `update` of an active area and `setActive(…, true, …)` throw `OverlappingZoneException` when the shape overlaps another active area (insides meet; touching is allowed; deactivated areas are ignored). Areas that already overlap are kept until saved again.
- `+proposeMerge(areaId: int, name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>): MergeProposal` (the union with every overlapped active area, repeated until nothing more is overlapped; refused if not one polygon without holes; nothing saved)
- `+mergeArea(areaId: int, version: int, name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>, mergedName: String, confirmed: boolean): RestrictedArea` (one transaction: the overlapped areas deleted, the edited area changed or the new one saved with the union, the highest risk and the joined descriptions, one audit entry `MERGE` listing the old ids; one `ZONE_CHANGED` after the commit; FR-66 on the union)
- `+overlapsBetweenActiveAreas(): Map<Integer, List<String>>` (the areas that already overlap, for the list)
- `+ACTION_MERGE: String = "MERGE"`
- nested record `MergeProposal(overlapped: List<RestrictedArea>, name, riskLevel, description, vertices)`
- `+createArea(name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>, confirmed: boolean): RestrictedArea`
- `+createArea(name: String, description: String, riskLevel: RiskLevel, vertices: List<GeoPoint>, active: boolean, confirmed: boolean): RestrictedArea` ("Save as Inactive", approved extension: an inactive area skips the overlap rule until it is activated; FR-66 still applies)
- Audit entries (approved extension, branch `feature/area-audit-entries`): `createArea`, `update`, `setActive` and `delete` each save the area and write one `RESTRICTED_AREA` entry in one transaction, and publish the zone-change event after the commit. Actions `ACTION_CREATE`, `ACTION_UPDATE`, `ACTION_ACTIVATE`, `ACTION_DEACTIVATE`, `ACTION_DELETE` (and the older `ACTION_MERGE`). A change that is refused, or that changes nothing, writes none.
- `+vesselsInsideByArea(): Map<Integer, Integer>` (Administrator only; for every area the number of non-retired vessels inside it; "Vessels inside" column, approved extension)
- `+setActive(areaId: int, active: boolean, confirmed: boolean): void` (`confirmed` ignored when deactivating)
- `+getActiveAreas(): List<RestrictedArea>`
- `+listAreas(): List<RestrictedArea>`
- `+getArea(areaId: int): RestrictedArea`
- `+update(area: RestrictedArea, confirmed: boolean): void`
- `+delete(areaId: int): void`

## «enumeration» RiskLevel

- `LOW`
- `MEDIUM`
- `HIGH`

## «enumeration» Role

- `ADMINISTRATOR`
- `DISPATCHER`
- `VESSEL_OPERATOR`

## «interface» RoleViews

Decides which screen a role sees in `MainFrame` (FR-02, NFR-05). `placeholders()` gives every role a welcome page (`RoleHomePanel`). `Main.roleViews(context)` gives the Administrator the `AdminPanel` (row 18) and the Dispatcher the `DispatcherDashboard` (row 19a); the operator screen replaces its placeholder in row 20.

- `+create(role: Role, user: User): JComponent`
- `+placeholders(): RoleViews` (static)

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
- `~exitPoints(point: GeoPoint): List<GeoPoint>` (the nearest safe point on each piece of the zone edge, and `bestExitPoint`, for `LeastExposureRouter`)
- `~bestExitPoint(point: GeoPoint): GeoPoint` (PR #23: the point outside every zone, in any direction, with the least distance inside the zones from the point, then the shortest; the candidates are the exit candidates and a densified rim of the blocked region, kept when the leg stays in water)
- `~insideNm(from: GeoPoint, to: GeoPoint): double`
- `~exposureNodes(): List<GeoPoint>` (the nodes plus the corners of the blocked region that lie in water, for `MinExposureRouter`)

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
- `+calculateExitFrom(from: GeoPoint, destination: Port): RouteResult` (destination null = exit leg only)
- `+calculateLeastExposure(from: GeoPoint, destination: Port): RouteResult` (may cross a zone; see `LeastExposureRouter`)
- `+calculateMinExposure(from: GeoPoint, destination: Port): RouteResult` (PR #23: the better of `MinExposureRouter` and `calculateLeastExposure`, fewest NM inside zones first; used by "Proceed through" and the override `VoyageService.overrideRoute`)
- `+insideZonesNm(route: RouteResult): double`
- `+ENTRY_TOLERANCE_NM: double = 0.01`
- `+entersActiveZone(route: RouteResult): boolean` (inside a zone after the exit leg: needs an override)
- `+isInsideActiveZone(point: GeoPoint): boolean`
- `+positionToleranceNm(): double` (PR #23: the FR-14 tolerance, also used to tell whether a vessel is at a port)

## SerialCodec

Package-private helper in `service.admin`: writes and reads `ReportData` and `SettingsData` as bytes and files (FR-62, FR-63). Reading uses an `ObjectInputFilter` that only allows the expected class, its nested classes and basic `java.*` types, because files come from outside. A damaged file, another kind of file or a file with another `serialVersionUID` gives one `FleetOpsException` message ending "Nothing was changed"; the details go to the log (FR-65, NFR-24, NFR-28).

- `~MAX_BYTES: long = 33554432`
- `~toBytes(object: Serializable): byte[]`
- `~fromBytes(bytes: byte[], type: Class<T>, what: String): T`
- `~writeFile(file: Path, bytes: byte[], what: String): void`
- `~readFile(file: Path, what: String): byte[]`

## «interface» Serializable


## SettingsData

The content of a settings snapshot: what is turned into bytes with Java serialization, stored in `settings_snapshots.payload` and written to an export file (FR-63). A normal class with a fixed `serialVersionUID`. Alert types and severities are kept as text, so that a name that does not exist is rejected by the range check (FR-89) and not by the reader. In `domain.model`.

- `-name: String`
- `-createdAt: LocalDateTime`
- `-settings: Map<String, String>` (setting name to value)
- `-rules: List<RuleEntry>`
- `+SettingsData(name, createdAt, settings, rules)`
- `+getSettings(): Map<String, String>` (unmodifiable; the other attributes have getters)
- `+getRules(): List<RuleEntry>` (unmodifiable)

## SettingsData.RuleEntry

One alert rule in a snapshot; a nested class of `SettingsData` with its own fixed `serialVersionUID`.

- `-alertType: String`
- `-enabled: boolean`
- `-severity: String`
- `-threshold: Double`

## «interface» SettingsRepository

- `+get(text: String): SystemSetting`
- `+getRules(): List<AlertRule>`

## SettingsService

Only the Administrator may save, list, export and restore snapshots (FR-63, FR-64, NFR-11); any logged-in user may read a setting. A snapshot holds the system settings and the alert rules. A restore reads the snapshot, checks every value against its allowed range and lists all problems together (FR-89), requires the confirmation, and only then writes everything in one transaction (NFR-07); a rejected snapshot, damaged file or incompatible file leaves the current settings unchanged (FR-65). Allowed settings: `position.tolerance.nm`, `fuel.burn.default.t_per_nm` and `fuel.reserve.min.t`. Settings and rules that are not in the snapshot are kept. Give it a `JdbcUnitOfWork` (the JDBC repositories do not join a Hibernate transaction). An applied restore is written to the audit log (`SETTINGS_SNAPSHOT`, with the Administrator, the time and the snapshot name) in the same transaction as the settings, so both are stored or neither (NFR-13, NFR-07); a rejected or unconfirmed restore logs nothing.

- `+MAX_NAME_LENGTH: int = 100`
- `+MAX_VALUE_LENGTH: int = 255`
- `+ACTION_RESTORE: String = "RESTORE"`, `+ACTION_RESTORE_FILE: String = "RESTORE_FILE"`, `+FILE_SNAPSHOT_ID: int = 0` (the audit action and entity id of a restore, NFR-13)
- `+SettingsService(settings: SettingsRepository, snapshots: ReportRepository, work: UnitOfWork, auth: AuthService, audit: AuditService)` (`audit` must write through a repository that joins `work`: the JDBC audit repository for the JDBC unit of work)
- `+getSetting(key: String): String` (null if it was never stored)
- `+setPositionToleranceNm(nauticalMiles: double): void` (Administrator; 0 to 10 NM, the restore range; FR-14)
- `+saveSnapshot(name: String): SettingsSnapshot`
- `+listSnapshots(): List<SettingsSnapshot>` (newest first)
- `+exportSnapshot(snapshotId: int, file: Path): void`
- `+restoreSnapshot(snapshotId: int, confirmed: boolean): void` (without `confirmed` a `ValidationException` is thrown and nothing changes)
- `+restoreFromFile(file: Path, confirmed: boolean): void` (the snapshot is not added to the database)

## SettingsSnapshot

The stored row of a snapshot. The bytes in `payload` are a serialized `SettingsData`, not this entity.

- `-snapshotId: int`
- `-name: String`
- `-createdBy: User`
- `-createdAt: LocalDateTime`
- `-payload: byte[]`

## SettingsTab

The Settings tab: `AlertRulesPanel` on the left, `SystemLimitsPanel` and `SnapshotsPanel` on the right; after a restore the rules and limits are loaded again.

- `+SettingsTab(alerts: AlertService, fuel: FuelService, settings: SettingsService)`
- `+shown(): void`
- `+saveSnapshot(): void`

## SnapshotsPanel

Package-private panel of `SettingsTab` (FR-63 to FR-65, FR-89): save a snapshot under a name, list, restore after confirmation, export to a `.snapshot` file, restore from a file after confirmation. A rejected snapshot or file shows the service's single message.

- `-settings: SettingsService`
- `+SnapshotsPanel(settings: SettingsService, onRestored: Runnable)`
- `~reload(): void`, `~saveSnapshot(): void`, `~exportTo(snapshot: SettingsSnapshot, file: Path): void`, `~restoreFrom(file: Path): void`

## SimulationService

Starts paused (FR-87). Each tick moves the vessels under way, one transaction per vessel (a conflict skips only that vessel); events are published after that vessel's commit. Does nothing while nobody is logged in. Runs on its own executor, never on the Swing thread. A separate heartbeat checks for unanswered help requests every 30 seconds (FR-82). A voyage whose route is an exit leg alone with route status No route (exit and hold) moves too, and is held at the end of the leg instead of completed (FR-68, FR-73).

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
- `+setDispatcherBeat(action: Runnable): void` (what the heartbeat also does while a Dispatcher is logged in: `PresenceService::touch`, FR-82)

## «interface» PresenceRepository

`repository`, FR-82. The time a Dispatcher was last present, outside the entity model (not versioned).

- `+latestDispatcherPresence(): Optional<LocalDateTime>`
- `+recordPresence(userId: int, at: LocalDateTime): void`

## JdbcPresenceRepository

Implements `PresenceRepository` over the column `users.last_seen_at` (migration M005) with prepared statements; it never touches `users.version`, so the heartbeat cannot conflict with an edit of the account (FR-83).

- `+JdbcPresenceRepository(db: DatabaseManager)`

## PresenceService

`service.auth`, FR-82. Listens to `AuthService` (`SessionListener`): at a Dispatcher's login it remembers the latest presence of any Dispatcher as `previousPresence()` (taken as now when it is at most `STILL_PRESENT` = 45 s old, because another Dispatcher is then logged in) and records the new presence; the reminder heartbeat refreshes it every 30 s through `touch()`; logout records it again. Other roles are ignored. A database problem is logged and never stops a login or logout; without a time every open help request is highlighted.

- `+STILL_PRESENT: Duration = 45 s`
- `+PresenceService(presence: PresenceRepository, auth: AuthService, clock: Clock)`
- `+loggedIn(user: User): void`, `+loggingOut(user: User): void`
- `+touch(): void`
- `+previousPresence(): Optional<LocalDateTime>`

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

## SystemLimitsPanel

Package-private panel of `SettingsTab`: default burn rate and minimum reserve (FR-33, `FuelService`) and position tolerance (FR-14, `SettingsService.setPositionToleranceNm`); only changed values are saved.

- `+SystemLimitsPanel(fuel: FuelService, settings: SettingsService)`
- `~reload(): void`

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
- `+isLocked(now: LocalDateTime): boolean` (true while `now` is before `lockedUntil`; the caller gives the time, row 21)

## «interface» UnitOfWork

Runs several repository calls in one transaction (NFR-07). Implemented by `HibernateUnitOfWork` (Hibernate repositories) and `JdbcUnitOfWork` (JDBC repositories).

- `+inTransaction(work: Supplier<T>): T`
- `+afterCommit(action: Runnable): void` (runs after the outermost transaction commits; dropped on rollback)

## «interface» UserRepository

- `+findByUsername(username: String): User`

## UserService

Administrator only (NFR-11). Every account change is written to the audit log with the Administrator and the time (NFR-13), in the same transaction as the change (NFR-07): `CREATE` (new value: the role), `UPDATE` (old and new "user name (full name)", only if something changed), `ROLE_CHANGE`, `DEACTIVATE` and `ACTIVATE` (`ACTIVE` and `INACTIVE`). A password or hash is never logged; a refused change or one that does nothing logs nothing.

- `+MAX_USERNAME_LENGTH: int = 50`, `+MAX_FULL_NAME_LENGTH: int = 100`
- `+UserService(users: UserRepository, hasher: PasswordHasher, auth: AuthService, audit: AuditService, work: UnitOfWork)`
- `+createUser(user: User, password: String): User` (the plain password is needed once to make the hash)
- `+updateUser(userId: int, username: String, fullName: String): User`
- `+changeRole(userId: int, role: Role): void`
- `+deactivate(userId: int): void`
- `+activate(userId: int): void`
- `+setPassword(userId: int, password: String, confirmation: String): void` (FR-04: Administrators only, the same rule and salted hashing as `createUser`, both entries must match, unblocks a locked account; audited as `PASSWORD_SET` without the password)
- `+listUsers(): List<User>` (ordered by user name)

## UsersTab

The Users tab (FR-03 to FR-05): list, create with one role and a password, edit user name and full name, change role, deactivate and activate, set a new password for the selected user (a dialog with a confirm field, `UserService.setPassword`), link a Vessel Operator to a vessel or remove the link. The FR-84 rules stay in `UserService`; the tab shows its messages.

- `-users: UserService`
- `-vessels: VesselService`
- `-userTable: JTable`
- `+UsersTab(users: UserService, vessels: VesselService)`
- `+shown(): void`, `+reload(): void`
- `+saveUser(): void`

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

## PortInUseException

Approved extension "Edit ports": a port that is moved is the origin or destination of unfinished voyages (the FR-66 pattern); nothing was saved. Extends `FleetOpsException`.

- `-voyages: List<String>` (one line per voyage: number, vessel, origin, destination, status)
- `+PortInUseException(portName: String, voyages: List<String>)`
- `+getVoyages(): List<String>`

## RecalculationSummary

`service.voyage`, record ("Recalculate all", approved extension).

- `-routed: int`, `-stillNoRoute: List<String>`, `-skipped: List<String>`, `-failed: List<String>`
- `+recalculated(): int` (routed plus still without a route)

## VesselsInsideAreaException

A restricted area that is created, edited or activated already contains vessels (FR-66); nothing was saved. Extends `FleetOpsException`.

- `-vessels: List<String>` (one line per vessel: ID, name, status and position)
- `+VesselsInsideAreaException(areaName: String, vessels: List<String>)`
- `+getVessels(): List<String>`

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

## VoyageActions

Which voyage buttons the planner enables (record, no Swing, unit-tested). Display only: the service checks every action (NFR-11).

- `-start`, `-hold`, `-resume`, `-recalculate`, `-edit`, `-cancel`: `boolean`
- `+NONE: VoyageActions`
- `+of(voyage: Voyage): VoyageActions` (static)

## VoyageDetailPanel

The selected voyage in the Voyages tab: status (FR-31), route, departure, distance, arrival and fuel check (FR-25, FR-37), the buttons Start, Hold, Resume, Recalculate (FR-30), Edit and Cancel (FR-32), and the `NoRoutePanel` for a voyage without a route. Resume and Recalculate call `recalculate`; a held voyage without a route stays held, and the cause is shown as a message, not as an error.

- `+VoyageDetailPanel(voyages: VoyageService, onChanged: Consumer<Voyage>, onEdit: Consumer<Voyage>)`
- `+VoyageDetailPanel(..., markOf: IntFunction<VesselMark>)`, `+refreshVesselTexts(): void` (PR #23: status and "Vessel location" from the map)
- `+show(voyage: Voyage, routeMessage: String): void`
- `+onHold(): void`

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

## VoyageListPanel

The voyage list of the Voyages tab (FR-31): ID, vessel, origin, destination, status, distance, arrival and fuel check. It reloads every voyage (`listVoyages`) on voyage and area changes and shows only the newest of overlapping loads. PR #25 (approved extension "Voyage list filters", UI only): a status entry with its count, a vessel filter and a search that applies while typing, combined in memory (`VoyageFilter`); a header click sorts, a second click reverses (`VoyageSort`), newest first by default; "Clear filters"; "No voyages match these filters" in the empty table. The selected voyage stays while listed, otherwise the selection is cleared and `onSelect` hears `null`. The FR-73 banner's "Show in Voyages" opens "Needs attention".

- `+VoyageListPanel(voyages: VoyageService, events: FleetEventPublisher, onSelect: Consumer<Voyage>)`
- `+VoyageListPanel(..., markOf: IntFunction<VesselMark>)`, `+repaintRows(): void` (PR #23: status texts from the map)
- `+reload(): void`
- `+select(voyageId: int): void`
- `+showVoyageOfVessel(vesselId: int): void`, `+showHeldAndBlocked(): void`, `+showActive(): void`
- `+selectVoyageOfVessel(vesselId: int): boolean` (PR #23: selects the vessel's active voyage in the list as it is, without loading)
- `+clearFilters(): void` (PR #25: the active voyages of every vessel, newest first)

## VoyageFilter

`ui.dispatcher`, PR #25 (approved extension "Voyage list filters", UI only; record, no Swing, unit-tested). The status entry, vessel and text of the voyage list, combined, on the voyages already loaded. "Active alert" comes from the map snapshot (alerts of the voyage's vessel) and counts only for unfinished voyages.

- `-status: Status`, `-vesselId: Integer`, `-text: String`; `+DEFAULT` (Active, every vessel, no text)
- nested enum `Status`: `ALL`, `ACTIVE` (planned, in transit, diverted, held), `PLANNED`, `IN_TRANSIT`, `DIVERTED`, `HELD`, `NO_ROUTE` (unfinished), `COMPLETED`, `CANCELLED`, `OVERRIDDEN` (route status Overridden, finished or not), `NEEDS_ATTENTION` (unfinished and held, without a route or with an active alert); `+label(): String`, `+label(count: int): String`, `+matches(voyage: Voyage, hasActiveAlert: boolean): boolean`
- `+test(voyage: Voyage, hasActiveAlert: boolean): boolean`, `+apply(voyages: List<Voyage>, hasActiveAlert: Predicate<Voyage>): List<Voyage>`
- `+counts(voyages: List<Voyage>, hasActiveAlert: Predicate<Voyage>): Map<Status, Integer>` (every entry with this filter's vessel and text)
- `+withStatus(status)`, `+withVessel(vesselId)`, `+withText(text)`, `+isDefault(): boolean`

## VoyageSort

`ui.dispatcher`, PR #25 (same extension; no Swing, unit-tested). The column orders of the voyage list by the value behind the text (voyage number, status in its life-cycle order, distance, arrival, fuel needed); values that are not available sort last in both directions; ties newest first.

- `+NEWEST_FIRST: Comparator<Voyage>`
- `+byColumn(column: int): Comparator<Voyage>` (static)
- `+sort(voyages: List<Voyage>, column: int, ascending: boolean): List<Voyage>` (static; a negative column is the default order)

## VoyagePlannerPanel

The Voyages tab (FR-23 to FR-37): the form to plan or edit a voyage (vessel, origin, destination port, departure time; the destination can be picked by clicking near a port on the map, FR-23; origin rule on PR #25: the origin is the vessel's current position, shown as a read-only line at sea, or a choice of the current position and the port the vessel is at, loaded with `VoyageService.originPortOf` whenever the vessel changes; no "Pick on map" for the origin), the selected voyage (`VoyageDetailPanel`), the shared map and the voyage list (`VoyageListPanel`). Calculate calls `planVoyage` (or `editVoyage` while editing, FR-32), which saves the voyage with its route, distance, arrival and fuel check, or as No route with the cause. It keeps the last route message of each voyage it changed, because that message is transient in `Voyage`.

- `-vesselCombo: JComboBox`
- `-originCombo: JComboBox`
- `-destCombo: JComboBox`
- `-departureField: JTextField`
- `+VoyagePlannerPanel(voyages: VoyageService, vessels: VesselService, ports: PortService, host: MapHost, events: FleetEventPublisher)`
- `+shown(): void`
- `+onCalculate(): void`
- `+onHold(): void`
- `+onOverride(): void`
- `+openVessel(vesselId: int): void`, `+openVoyage(voyageId: int): void`, `+showHeldAndBlocked(): void`

## «interface» VoyageRepository

- `+findByVessel(vesselId: int): List<Voyage>`
- `+findActive(): List<Voyage>`

## VoyageService

Implements `FleetEventListener`: on `ZONE_CHANGED` it recalculates planned, in-transit and diverted voyages (FR-30). `updateProgress` and FR-80 come with row 13 (simulated clock).

- `+listVoyages(): List<Voyage>` (Administrator and Dispatcher, newest first; for the voyage report, FR-61)
- `+voyagesToRecheck(): List<Voyage>` (Dispatcher; unfinished voyages that are Held or have the route status No route, oldest first, FR-73)
- `+planVoyage(vesselId: int, originPortId: int, destinationId: int, departureTime: LocalDateTime): Voyage` (originPortId 0 = the vessel's current position)
- `+editVoyage(voyageId: int, originPortId: int, destinationId: int, departureTime: LocalDateTime): Voyage`
- `+originPortOf(vesselId: int): Optional<Port>` (PR #25, origin rule, narrows FR-23: the port the vessel is at, or empty at sea; `planVoyage` and `editVoyage` refuse any origin port other than this one)
- `+start(voyageId: int): void`
- `+hold(voyageId: int): void`
- Every Dispatcher action on a voyage also exists with `expectedVersion: int` after `voyageId` (`editVoyage`, `start`, `hold`, `cancel`, `overrideRoute`, `divert`, `recalculate`, `requestExitRoute`, `exitAndHold`; fix `fix/voyage-stale-edit`, FR-83): the screens pass the version they showed, and a voyage changed since gives `ConcurrentUpdateException` ("voyage"). The versions without it do not check (the clock, tests, `recalculateUnfinished`).
- `+divertOptions(voyageId: int): List<DivertOption>`
- `+recommendDiversion(voyageId: int): DiversionRecommendation` (Dispatcher only; saves and publishes nothing)
- `+divert(voyageId: int, portId: int, overrideReason: String): Voyage` (refuses the port the vessel is already at, "<vessel> is already at <port>.", since PR #23; from inside a zone: least-exposure route, the current destination allowed, a reason needed if the route enters a zone after the exit leg)
- `+arriveIfAtDestination(voyageId: int): boolean` (PR #23: for the clock, before any route check; a started voyage whose vessel is within the FR-14 tolerance of its destination is completed)
- `+isAtDestination(voyage: Voyage): boolean` (PR #23)
- `+exitAndHold(voyageId: int, overrideReason: String): Voyage` (exit leg alone, route status stays No route; reason needed if the fuel cannot cover it; since PR #23 a voyage not started yet and planned from the current position is started for the exit leg only, one planned from a port is refused)
- `+overrideRoute(voyageId: int, reason: String): void`
- `+updateProgress(position: GeoPoint, speedKnots: double, fuelT: double, status: VoyageStatus, confirmed: boolean): Vessel` (the operator's own vessel; status In Transit, Held or null)
- `+myActiveVoyage(): Optional<Voyage>` (row 20b; Vessel Operator only: the active voyage of the own vessel, for the status card; an unlinked or retired vessel gives the FR-85 message)
- `+completeArrival(voyageId: int): Voyage` (for the clock; Dispatcher only since `fix/clock-actions-role`, NFR-11)
- `+holdOutOfFuel(voyageId: int): Voyage` (for the clock; Dispatcher only, NFR-11)
- `+holdAtSafePoint(voyageId: int): Voyage` (for the clock at the end of an exit-and-hold leg; Dispatcher only, NFR-11)
- `+cancel(voyageId: int): void`
- `+recalculate(voyageId: int): Voyage`
- `+recalculateUnfinished(progress: BiConsumer<Integer, Integer>): RecalculationSummary` ("Recalculate all", approved extension: `recalculate(int)` for every Planned, In Transit and Diverted voyage and every Held voyage without a route, each in its own transaction; overridden voyages and voyages held with a route are left as they are; Dispatchers only)
- `+onEvent(fleetEvent)` also handles `PORT_CHANGED` (approved extension "Edit ports": the Planned, In Transit and Diverted voyages that end at the moved port, or start at it and have not left, are recalculated)
- `+requestExitRoute(voyageId: int): Voyage`
- `+onEvent(fleetEvent: FleetEvent): void`
- `+VoyageService(voyages, vessels, ports, routing, fuel, audit, positions, work, events, auth, clock: Clock, advisor: DiversionAdvisor)` (the shorter constructors build the advisor themselves)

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

## ZoneExposure

Static helper in `strategy.route`: NM a route sails inside the active zones (overlaps count once, inactive zones ignored, no margin).

- `+insideNm(route: RouteResult, zones: List<RestrictedArea>): double`
- `+insideNmAfterExitLeg(route: RouteResult, zones: List<RestrictedArea>): double`

## Relationships (source -> target, label)

- MainFrame -> AdminPanel
- MainFrame -> DispatcherDashboard
- MainFrame -> OperatorConsole
- DispatcherDashboard -> VoyagePlannerPanel «create»
- DispatcherDashboard -> LiveMapPanel «create, shared through MapHost»
- DispatcherDashboard -> AlertPanel, IncidentsTab, HelpRequestBanner «create»
- AlertPanel, IncidentsTab -> DispatcherTab «implements»
- AlertPanel, IncidentsTab -> MapListener «implements»
- AlertPanel, IncidentsTab -> MapHost
- AlertPanel, IncidentsTab -> VesselService «vessel filter»
- IncidentsTab -> IncidentDetailPanel, ChatPanel «create»
- IncidentsTab, IncidentDetailPanel, HelpRequestBanner -> IncidentService
- IncidentsTab -> CaseFilter, CaseRow «use»
- AlertPanel, IncidentDetailPanel -> CaseActions «use»
- ChatPanel -> ChatThread «use»
- AlertPanel, IncidentsTab, IncidentDetailPanel, ChatPanel, HelpRequestBanner -> IncidentText «use»
- DispatcherDashboard -> DispatcherServices
- DispatcherDashboard -> MapHost «create»
- DispatcherDashboard -> DashboardTab, ReportsTab, RecheckBanner «create»
- DashboardTab, VoyagePlannerPanel -> DispatcherTab «implements»
- DashboardTab, VoyagePlannerPanel -> MapListener «implements»
- DashboardTab, VoyagePlannerPanel -> MapHost
- DashboardTab -> ClockPanel «create»
- DashboardTab -> AlertService «listAlerts»
- ClockPanel -> SimulationService
- VoyagePlannerPanel -> VoyageListPanel, VoyageDetailPanel «create»
- VoyagePlannerPanel -> VesselService «searchVessels»
- VoyagePlannerPanel -> PortService «listPorts»
- VoyageDetailPanel -> NoRoutePanel «create»
- VoyageDetailPanel -> VoyageActions «use»
- VoyageListPanel, VoyageDetailPanel, NoRoutePanel, RecheckBanner -> VoyageService
- NoRoutePanel -> DiversionRecommendation «shows»
- DashboardTab, VoyagePlannerPanel, VoyageListPanel, VoyageDetailPanel, NoRoutePanel, RecheckBanner -> DispatcherText «use»
- RoleViews -> DispatcherDashboard «Main.roleViews»
- OperatorConsole -> OperatorChatPanel «create» (replaces the Phase 1 `ChatPanel` arrow: `ChatPanel` is built for the Dispatcher's records)
- OperatorConsole -> MapHost «one map moves between the two pages»; OperatorConsole -> UnreadTracker «badges»; StatusPanel -> FuelFacts «shows»; OperatorServices -> FuelService
- OperatorConsole -> StatusPanel, ProgressPanel, IncidentForm, MyReportsPanel, OperatorChatPanel «create»
- IncidentForm -> ActionsPanel «Request assistance opens its tab»; ActionsPanel -> ProgressPanel, IncidentForm, AssistanceForm «tabs»; MyReportsPanel -> ReportDetailPanel «create»; StatusPanel -> OperatorDetails «shows»; OperatorDetails -> VoyageProgress «use»
- AssistanceForm -> AssistanceFlow «use»; AssistanceFlow -> IncidentService, ChatService
- ProgressPanel -> VoyageService, ProgressRequest «use»; IncidentForm -> IncidentService, ReportDrafts «use»
- MyReportsPanel -> IncidentService, CaseRow «reuse from ui.dispatcher»; OperatorChatPanel -> ChatService, ChatThread, IncidentText «reuse from ui.dispatcher»
- StatusPanel -> OperatorStatus «shows»; OperatorStatus -> DispatcherText, MapFormat «use»; OperatorConsole -> OperatorState, OperatorStatus, OperatorText «use»
- OperatorServices -> VesselService, VoyageService, IncidentService, ChatService, MapService, FleetEventPublisher
- LoginFrame -> AuthService
- AdminPanel -> AdminServices
- AdminPanel -> MapHost «create»
- AdminPanel -> UsersTab, FleetTab, PortsTab, AreasTab, ImportTab, SettingsTab, ReportsTab «create»
- UsersTab -> UserService
- UsersTab -> VesselService «operator links»
- FleetTab -> VesselService
- PortsTab -> PortService
- AreasTab -> RestrictedAreaService
- AreasTab -> VesselsInsideAreaException «handles»
- ImportTab -> ImportService
- SettingsTab -> AlertRulesPanel, SystemLimitsPanel, SnapshotsPanel «create»
- AlertRulesPanel -> AlertService
- SystemLimitsPanel -> FuelService
- SystemLimitsPanel -> SettingsService
- SnapshotsPanel -> SettingsService
- ReportsTab -> ReportService
- ReportsTab -> VoyageService «listVoyages»
- ReportsTab -> ReportText «use»
- FleetTab, PortsTab, AreasTab -> MapHost
- FleetTab, PortsTab, AreasTab -> MapListener «implements»
- UsersTab, FleetTab, PortsTab, AreasTab, ImportTab, SettingsTab, ReportsTab -> AdminTab «implements»
- MapHost -> LiveMapPanel
- RestrictedAreaService -> VesselRepository «FR-66»
- RestrictedAreaService -> VesselsInsideAreaException «throws»
- PortService -> PortInUseException «throws», PortService -> VoyageRepository, PortService -> PositionCheck, PortService -> AuditService, PortService -> UnitOfWork, PortService -> FleetEventPublisher «PORT_CHANGED»
- VoyageService -> RecalculationSummary «create»
- VoyagePlannerPanel -> VoyageService «recalculateUnfinished»
- VesselsInsideAreaException -> FleetOpsException
- VoyagePlannerPanel -> VoyageService
- OperatorConsole -> IncidentService
- AlertPanel -> AlertService
- ChatPanel -> ChatService
- DispatcherDashboard -> ReportService «through ReportsTab»
- LiveMapPanel -> FleetEventListener
- LiveMapPanel -> MapDataSource
- LiveMapPanel -> FleetEventPublisher «subscribes while shown»
- LiveMapPanel -> MapViewport
- LiveMapPanel -> MapListener «notifies»
- LiveMapPanel -> OverlayState «create»
- LiveMapPanel -> MeasureModel «create»
- LiveMapPanel -> MapHitTester «use»
- LiveMapPanel -> LabelLayout «use»
- LiveMapPanel -> ChipLayout «use» (only `overlap`, for the port list, since `feature/map-declutter-selection`)
- LiveMapPanel -> ZoneLabelLayout «use»
- PortClusters -> ChipLayout «use» (PR #25: tiles that would stack)
- MapPainter, PortClusters -> MapSizes «use»
- VoyagePlannerPanel -> VoyageService «originPortOf»
- VoyageListPanel -> VoyageFilter «use», VoyageListPanel -> VoyageSort «use»
- LiveMapPanel -> PortClusters «use»
- LiveMapPanel -> PortVesselList «create»
- PortClusters -> PortClusterLayout «use»
- PortVesselList -> MapSnapshot «reads»
- RoutingService -> MinExposureRouter «create»
- MinExposureRouter -> RouteGeometry «use»
- MinExposureRouter -> RouteGraphBuilder «use»
- LiveMapPanel -> MapSnapshotDiff «use»
- LiveMapPanel -> MapLabels «use»
- LiveMapPanel -> MapSnapshot «draws»
- MapService -> VesselRepository
- MapService -> PortRepository
- MapService -> RestrictedAreaRepository
- MapService -> VoyageRepository
- MapService -> AlertRepository
- MapService -> AssistanceRequestRepository
- MapService -> AuthService
- MapService -> MapSnapshot «create»
- MapService -> MarkerRules «use»
- MapService -> PortProximity «use»
- MapLabels -> MapLabel «create»
- AdminPanel -> LiveMapPanel «create, one shared map»
- AlertPanel -> FleetEventListener «through EventReload»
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
- UserService -> AuthService
- UserService -> UnitOfWork
- VesselService -> VesselRepository
- PortService -> PortRepository
- RestrictedAreaService -> RestrictedAreaRepository
- RestrictedAreaService -> FleetEventPublisher
- RestrictedAreaService -> ZoneGeometry «use», RestrictedAreaService -> OverlappingZoneException «throws», RestrictedAreaService -> AuditService «MERGE», RestrictedAreaService -> UnitOfWork
- LiveMapPanel -> ZoneEditModel «use», AreasTab -> RestrictedAreaService «proposeMerge, mergeArea»
- VoyageService -> VoyageRepository
- VoyageService -> VesselRepository
- VoyageService -> PortRepository
- VoyageService -> UnitOfWork
- VoyageService -> FleetEventPublisher
- VoyageService -> FleetEventListener «implements»
- VoyageService -> DivertOption «create»
- VoyageService -> DiversionAdvisor
- DiversionAdvisor -> RoutingService
- DiversionAdvisor -> PortRepository
- DiversionAdvisor -> FuelService
- DiversionAdvisor -> DiversionRecommendation «create»
- DiversionRecommendation -> DiversionOption
- DiversionOption -> DiversionCategory
- DiversionOption -> FuelCheck
- DiversionOption -> RouteResult
- ConflictDetectionService -> DiversionAdvisor
- RoutingService -> LeastExposureRouter «create»
- RoutingService -> ZoneExposure «use»
- LeastExposureRouter -> RouteStrategy
- LeastExposureRouter -> RouteGraphBuilder
- LeastExposureRouter -> ZoneExposure «use»
- SimulationService -> VoyageService «holdAtSafePoint»
- AppContext -> DiversionAdvisor «create»
- IncidentService -> IncidentRepository
- ChatService -> ChatRepository
- ReportService -> ReportRepository
- ReportService -> VoyageRepository
- ReportService -> AlertRepository
- ReportService -> IncidentRepository
- ReportService -> AuthService
- ReportService -> SerialCodec «use»
- ReportService -> ReportData «create»
- SettingsService -> SettingsRepository
- SettingsService -> ReportRepository «stores snapshots»
- SettingsService -> UnitOfWork
- SettingsService -> AuthService
- SettingsService -> AuditService
- SettingsService -> SerialCodec «use»
- SettingsService -> SettingsData «create»
- SettingsService -> AlertService «use checkThreshold»
- SettingsService -> PositionCheck «use limits»
- SettingsService -> FuelService «use keys»
- SettingsService -> VesselService «use limits»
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
- JdbcUnitOfWork -> DatabaseManager
- JdbcAuditLogRepository -> DatabaseManager
- JdbcAuditLogRepository -> AuditLogRepository «implements»
- JdbcUnitOfWork -> UnitOfWork «implements»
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
- ReportData -> Serializable
- ReportData -> ReportData.VoyageSection
- ReportData.VoyageSection -> Serializable
- SettingsData -> Serializable
- SettingsData -> SettingsData.RuleEntry
- SettingsData.RuleEntry -> Serializable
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
- MainFrame -> LoginFrame «via the onLogout callback in Main»
- FleetEvent -> FleetEventType
- HibernateAssistanceRequestRepository -> AssistanceRequestRepository
- HibernateAuditLogRepository -> AuditLogRepository
- HibernateAssistanceRequestRepository -> HibernateRepository «bind»&lt;AssistanceRequest, Integer&gt;
- HibernateAuditLogRepository -> HibernateRepository «bind»&lt;AuditLog, Integer&gt;
- UserService -> AuditService
- AuditService -> AuditLogRepository
- OperatorConsole -> LiveMapPanel
- DispatcherDashboard -> ChatPanel «through IncidentsTab»
- DispatcherDashboard -> IncidentService «through DispatcherServices»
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
- MainFrame -> RoleViews
- RoleViews -> AdminPanel «Main.roleViews»
- RoleViews -> DispatcherDashboard «from row 19»
- RoleViews -> OperatorConsole «Main.roleViews, row 20b»
- FirstAdministratorDialog -> AdminBootstrap
- AdminBootstrap -> UserRepository
- AdminBootstrap -> PasswordHasher «use»
- AdminBootstrap -> AuditService
- AdminBootstrap -> UnitOfWork
- AppContext -> FleetEventPublisher
- AppContext -> MapService «create»
- AppContext -> every service, repository and UnitOfWork «create»
- AppContext -> VoyageService «subscribes»
- AppContext -> ConflictDetectionService «subscribes»
- AppContext -> SimulationService «starts the heartbeat, stops it on close»
- AppContext -> ChangePoller «create; starts after login, stops at logout and close» (row 20a)
- ChangePoller -> ChangeStampRepository, ChangeDetector, FleetEventPublisher, ChatService «via NewMessages»
- ChangePoller -> FleetEvent «publishes external events with a ChangeNotice»
- JdbcChangeStampRepository -> ChangeStampRepository «implements», -> DatabaseManager
- ChangeStampRepository -> ChangeStamp
- ChangeStamp -> ChangeSource
- VoyageService, ConflictDetectionService -> FleetEvent «ignore external events»
