# Design Changes

Everything in the code that differs from the Phase 1 design: the diagrams in `docs/diagrams/*.drawio` and the original `docs/CLASS_CATALOG.md` and `docs/DATABASE_SCHEMA.md` (as merged in PR #1). The `.drawio` files are not updated; this file is the bridge between them and the code. Read it before changing the catalog.

Each row lists:
- tables and columns
- changed signatures (before and after)
- new classes and methods
- relationship arrows
- behaviour decisions

Each section says whether the catalog already shows the change. The SQL for table changes is in `docs/DB_MIGRATIONS.md`.

**Covered so far:** rows 6, 12 and 13, collected from the git history of PRs #8, #14 and #15. Rows 7 to 11 (PRs #9 to #13) also changed the catalog. Those changes are in `CLASS_CATALOG.md` and the PR descriptions but are not recorded here yet.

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
