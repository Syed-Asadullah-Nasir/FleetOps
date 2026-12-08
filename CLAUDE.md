# FleetOps - Project Memory for Claude Code

Read this file first in every session. Details live in `docs/`; open them only when the task needs them.

## What this project is
FleetOps is a Java Swing desktop system for planning and monitoring ship voyages, detecting route, restricted-area and fuel conflicts, and coordinating incidents and assistance. University project (ITU CodeRush, Group 3). Grading is relative, so quality, tests and clean history matter.

Roles: **Administrator**, **Dispatcher**, **Vessel Operator** (one operator is linked to one vessel).

## Source of truth (do not contradict these)
| File | Use it for |
|---|---|
| `docs/SRS.md` | Every requirement. IDs: FR-01..FR-92, NFR-01..NFR-29 (version 2 of 2026-12-08 adds FR-90..FR-92 and the changed rows; see its section 1.5). |
| `docs/CLASS_CATALOG.md` | Class names, attributes, method signatures, relationships. Implement as drawn. |
| `docs/DATABASE_SCHEMA.md` | Tables, columns, ENUM values. |
| `docs/ARCHITECTURE.md` | Packages, layering rules, patterns, tech stack. |
| `docs/IMPLEMENTATION_PLAN.md` | Ordered feature list with branch names. Work through it in order. |
| `docs/GIT_WORKFLOW.md` | Branch and commit rules (summary below). |
| `docs/DATA_NOTES.md` | Quirks of the TA's `fleet.json`. |
| `docs/diagrams/*.drawio` | Original UML/ERD/use-case/package diagrams. |
| `docs/diagrams/png/*.png` | Pictures of the version 2 diagrams; export again after changing a `.drawio` file. |
| `docs/mockups/*.png` | UI mockups for the three role screens. |

If code and documents disagree, stop and tell the user which one you think is wrong. Do not silently change a document. If a change to a diagram or the SRS is really needed, propose it first.
- Read `docs/DESIGN_CHANGES.md` before changing `docs/CLASS_CATALOG.md`: it records how the code already differs from the Phase 1 diagrams and catalog.
- Any table change must update `schema.sql`, `docs/DATABASE_SCHEMA.md` and `docs/DB_MIGRATIONS.md`, and give the user the `ALTER TABLE` to run (never run it on the user's database).

## Tech stack
Java 26, Maven, Swing, Hibernate 6 (ORM) **and** JDBC (reports, settings snapshots, bulk work), MySQL 8, JTS (geometry), Jackson (reading the fleet JSON file), JUnit 5, Mockito, JaCoCo, JavaDoc. H2 in MySQL mode is allowed for repository tests only. No internet needed at run time: the map is drawn with Java2D from stored data (NFR-26). No SeaRoute, no JXMapViewer, no web tiles.

**Java level (decision of 2026-11-21):** the project stays on Java 26 (`maven.compiler.release` is not changed) until after the evaluation. NFR-26 asks for "JDK 17 or later", so **new code must use only Java 17 language features and APIs** (no pattern matching in `switch`, no record patterns, no `List.getFirst()`/`getLast()`/`reversed()`, no virtual threads, nothing newer than 17), and must **name UTF-8 explicitly for any file I/O** (`StandardCharsets.UTF_8`, never the platform default). A dry run on 2026-11-21 compiled all of `src/main` (245 files) and `src/test` (193 files) at release 17 with zero errors, and all 1745 tests passed on JDK 26 and JDK 21. Re-checked on 2026-11-27 after rows 21-23: all of `src/main` (276 files) and `src/test` (229 files) compile at release 17 with zero errors.

## Architecture rules
- Package root `com.fleetops`: `ui`, `service`, `strategy`, `observer`, `security`, `exception`, `repository`, `domain` (see `docs/ARCHITECTURE.md`).
- Layers depend downward only: ui -> service -> repository -> domain. UI never touches repositories or Hibernate. Services never import `javax.swing`.
- Permissions are enforced in the **service layer** (NFR-11), not just by hiding buttons.
- Patterns required: **Strategy** (`RouteStrategy`, `FuelStrategy`), **Observer** (`FleetEventPublisher` / `FleetEventListener`), **Repository/DAO** (`Repository<T, ID>` with Hibernate and JDBC implementations). Apply SOLID: depend on interfaces, inject dependencies through constructors.
- Long work (routing, import, reports) runs off the Swing thread (`SwingWorker`); UI updates happen on the EDT (NFR-03).
- Multi-table changes run in one transaction with rollback on error (NFR-07). All JDBC uses `PreparedStatement` (NFR-12).
- Optimistic locking: entities with a `version` column throw `ConcurrentUpdateException` on conflict (FR-83).
- Exceptions extend `FleetOpsException`; never show a stack trace to the user (NFR-28). Log to a file.
- Reports and settings snapshots use Java serialization with a fixed `serialVersionUID` (NFR-24).

## Domain facts you must not get wrong
- Coordinates are `[latitude, longitude]` in decimal degrees (NFR-25). Distance in nautical miles, speed in knots, fuel in tons.
- Routing is our own: visibility graph + Dijkstra/A* over the navigable-water polygon, avoiding **active** restricted areas (JTS for geometry). Result is `RouteResult`; no path throws `NoRouteAvailableException` and the planner shows "No route available" with Hold / Divert / Override options (FR-26..FR-30). A vessel already inside a zone gets an exit route (`ExitRouteStrategy`).
- "No route available" is an expected, correct result when a zone blocks the strait. It is not a bug.
- Users never type coordinates: they click the map (FR-17, FR-23).
- Simulated clock moves vessels; it starts paused (FR-57, FR-87).
- Statuses (exact ENUM names are in `docs/DATABASE_SCHEMA.md`): vessel IDLE/ON_VOYAGE/HELD/UNDER_ASSISTANCE/RETIRED/POSITION_INVALID; voyage PLANNED/IN_TRANSIT/HELD/DIVERTED/COMPLETED/CANCELLED; incident and assistance OPEN/ACKNOWLEDGED/IN_PROGRESS/RESOLVED.
- Login lockout: 5 failed attempts blocks the account for 5 minutes (NFR-27). Passwords are salted hashes (NFR-10).

## Git rules (full detail in `docs/GIT_WORKFLOW.md`)
1. **Never commit to `main`.** One feature = one branch, named `feature/<name>`, `fix/<name>`, `test/<name>`, `docs/<name>` or `chore/<name>`, created from an up-to-date `main`.
2. **Small commits.** Commit after every file or logical unit that compiles. Never batch a whole feature into one commit.
3. **Conventional Commits:** `type(scope): imperative subject` (max 72 chars, no trailing period). Types: feat, fix, test, docs, refactor, chore, build, style, perf. Mention requirement IDs in the body, for example `Implements FR-23, FR-24`.
4. Run `mvn -q test` before each commit that touches code. Do not commit code that does not compile.
5. `git push -u origin <branch>` after each commit. When the feature is done, open a PR into `main` with `gh pr create` (title in Conventional Commit style, body lists FR/NFR IDs and how it was tested). Do not merge your own PR; the user reviews and merges.
6. Never commit: `.idea/`, `*.iml`, `target/`, real passwords, `config.properties` with credentials. Only `config.properties.example` is tracked.
7. Never use `git push --force`, `git reset --hard` on shared branches, or `--no-verify`.

## Code conventions
- JavaDoc on every public class and method (NFR-17). English identifiers. Constants in `UPPER_SNAKE_CASE`.
- Keep classes small and single-purpose. No business logic in Swing classes.
- Every new service method gets a JUnit test in the same commit or the next one. Edge cases from SRS sections 2.11-2.13 need tests (NFR-29). Target at least 70 percent line coverage of `service` and `domain` (NFR-20).
- Prefer constructor injection and interfaces so tests can use fakes or Mockito.
- **Every test class carries exactly one category tag**: `@Tag("unit")` (plain JUnit/Mockito), `@Tag("integration")` (H2 or the whole application), `@Tag("ui")` (Swing), `@Tag("architecture")` (source scans). `TestTagsTest` fails the build otherwise. Run a category with `mvn test -P<tag>`.

## Commands
```
mvn -q compile                 # compile
mvn -q test                    # every test
mvn -q test -Pfast             # unit + architecture tests only (also -Punit, -Pintegration, -Pui, -Parchitecture)
mvn verify                     # tests + JaCoCo report in target/site/jacoco/index.html; checks the 70% minimums
mvn verify -Punit              # report for one category (the minimums are skipped)
.\scripts\test.ps1 -Tag fast -Open   # the same through a script that prints test count and coverage
mvn javadoc:javadoc            # JavaDoc
mvn exec:java                  # run the app (main class com.fleetops.Main)
```
Database setup: see README. Schema script: `src/main/resources/db/schema.sql`. Sample data import is done from the Administrator screen (FR-12).

## Working style
- Before coding a feature: read its FR/NFR rows in `docs/SRS.md`, the classes in `docs/CLASS_CATALOG.md`, and the tables in `docs/DATABASE_SCHEMA.md`. Then state a short plan.
- Do only the feature that was asked for. Do not add features that are not in the SRS.
- After finishing: run tests, summarise what was done in 3-5 lines, list the commits, and say which FR/NFR IDs are now covered. Update the checkbox for that feature in `docs/IMPLEMENTATION_PLAN.md` in the final commit.
- When unsure about a requirement, ask the user instead of guessing.

### Approved extensions beyond the SRS
The team decided to add these:
- **FR-90** diversion options for voyages without a route (branch `feature/diversion-recommendation`).
- The **refuelling ship**: **not built** (deadline); future work, branch `feature/refuel-ship` if it is ever started.
- The **Measure tool** on the map: straight-line distance between clicked points, UI only, on the Dispatcher and Administrator screens, not the Vessel Operator screen (added on PR #23, branch `feature/ui-dispatcher-voyages`).

- **Diversion rules for a vessel inside a restricted area** (extends **FR-90**, changes the text of **FR-27** and **FR-29**; PR #23): no "Hold position" at sea inside a zone ("Stay at <port>" at a port), up to five shelter ports always listed, "Exit the zone and hold outside" at the point with the least distance inside the zones, "Request exit route" (FR-68) never recommended, "Proceed through the restricted area" (the FR-29 override, least distance inside the zones) never recommended; recommended = least NM inside zones, then total NM, then a port.
- **No overlapping active zones** (changes **FR-72**, which allowed overlaps; branch `feature/zone-edit-merge`): a new, edited or activated zone that overlaps another active zone is refused in the service (`OverlappingZoneException`) unless merged: union (JTS) as one zone, highest risk, name of the highest-risk zone, descriptions joined, one transaction with one `MERGE` audit entry and one zone-change event. Zones that already overlap are kept until saved. Mouse editing of zones (drag corners, edges, the whole zone) on the same branch implements FR-18 and is not an extension.
- **Recalculate all** (branch `feature/admin-ports-passwords-recalc`): a button on the Voyages tab recalculates every unfinished voyage on request (`VoyageService.recalculateUnfinished`, the FR-73 method per voyage; overridden and held-with-route voyages left as they are), never automatically.
- **Edit ports** (same branch, migration M004): the Administrator edits a port's name, country and location (`PortService.updatePort`); a move that unfinished voyages use needs confirmation (FR-66 pattern) and recalculates them (`PORT_CHANGED`). "Set password" on the same branch is not an extension: it closes a gap of row 18 (FR-04).
- **Port cluster display** (UI only, no SRS row, no table change; branch `feature/map-port-cluster`): on the shared map, vessels at one port stand on a ring around it (at most six, then a "+N" chip that opens a scrollable list; one chip per port when zoomed out). Display only.
- **Map declutter and selection sync** (UI only, no table change; branch `feature/map-declutter-selection`, extends **FR-22**): restricted-area names written inside the areas (8-14 pt, hidden when too small) with "name · risk" as the tooltip, no zone chips; port names decluttered beyond a 100 NM scale bar; the Administrator's Fleet, Ports and Restricted Areas rows and the map select each other; a Dispatcher alert double-click always selects the alert's vessel on the map. Display and selection only. After testing on PR #25: zone names up to a 100 NM scale bar (small areas get a centred 8 pt name), compact count tiles that never stack (moved apart with a line to the port), marker sizes fixed in `MapSizes`.
- **Voyage list filters** (UI only, no SRS row, no table change; branch `feature/map-declutter-selection`, PR #25): the Dispatcher's voyage list has status entries with counts (All, Active, Planned, In transit, Diverted, Held, No route, Completed, Cancelled, Overridden, Needs attention), a vessel filter and a search, combined in memory (`VoyageFilter`), header sorting (`VoyageSort`) and "Clear filters".
- **Origin rule for voyages** (narrows **FR-23**; branch `feature/map-declutter-selection`, PR #25): a voyage starts where the vessel is: its current position, or the port it is at (position tolerance, `PortProximity`). `VoyageService.planVoyage` and `editVoyage` refuse any other origin; the planner offers only those origins (a read-only line at sea, no "Pick on map" for the origin). Existing voyages keep their origin; no data change.
- **Mockup gaps closed** (UI plus small service methods, no table change; branch `feature/admin-ui-mockup-gaps`, user request of 2026-11-28; extends **NFR-13** and **FR-17**, **FR-19**, **FR-66**): the Administrator's **Audit Log tab** (read-only list of the audit entries, newest first, filter by kind of record, `AuditService.recent`), a **status bar** at the bottom of every role's window (simulation clock of this window, active restricted areas, database reachable; `StatusService`), **Save as Inactive** for a new area (`RestrictedAreaService.createArea(..., active, confirmed)`: no overlap check until activated, FR-66 still applies) and a **Vessels inside** column in the area list (`vesselsInsideByArea`). **Area audit entries** (branch `feature/area-audit-entries`): creating, editing, activating, deactivating and deleting a restricted area write `RESTRICTED_AREA` audit entries (`CREATE`, `UPDATE`, `ACTIVATE`, `DEACTIVATE`, `DELETE`; `MERGE` already existed), so they show in the Audit Log tab.
- **Rule for new requests that contradict the SRS:** do not stop to ask; build it as an approved extension, record it here and in `docs/DESIGN_CHANGES.md` with the FR it extends or changes, and list it in the summary. Exception: the FR-67 marker-colour decision stays, SRS wins.

Everything else still follows the SRS only. All are recorded in `docs/DESIGN_CHANGES.md` ("Extensions beyond the SRS"). Since SRS version 2 (2026-12-08) the requirement changes above are part of the SRS: FR-90, FR-91 (edit ports) and FR-92 (Measure tool) are new rows, and FR-04, FR-19, FR-22, FR-23, FR-27, FR-29, FR-30, FR-43, FR-53, FR-56, FR-66, FR-72, NFR-05 and NFR-13 carry the changed wording.
