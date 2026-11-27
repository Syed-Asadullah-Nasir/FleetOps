# FleetOps

FleetOps is a Java Swing desktop system for planning and monitoring ship voyages in the Strait of Hormuz scenario of
the TA's `fleet.json` (15 vessels, 10 ports, one navigable-water polygon). It calculates its own routes inside the
navigable water around active restricted areas, checks fuel, raises alerts for route, restricted-area and fuel
conflicts, and lets Dispatchers and Vessel Operators handle incidents and help requests with a chat. A simulated clock
moves the vessels on a live map drawn from the stored data (no internet needed).

University project, ITU CodeRush, **Group 3**: Mahrukh Rehman (24L-3037), Asadullah Nasir (24L-3089),
Hamna Faisal (24L-2551).

![Dispatcher screen](docs/screenshots/main-dispatcher.png)

## Requirements
- **JDK 26** (`JAVA_HOME` must point to it). The build targets Java 26 (`maven.compiler.release` 26); the code uses only
  Java 17 language features and APIs and also compiles at release 17 (last checked on 2026-11-27).
- **Maven 3.9** or later.
- **MySQL 8** running locally (MySQL Workbench is the easiest way to run the SQL below).
- Git. The tests need no MySQL: they use an H2 database in MySQL mode.

## 1. Create the database and its user
In MySQL Workbench (or the `mysql` client) as `root`, choose your own password instead of the placeholder:
```sql
CREATE DATABASE fleetops CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'fleetops'@'localhost' IDENTIFIED BY 'choose-a-password';
GRANT ALL PRIVILEGES ON fleetops.* TO 'fleetops'@'localhost';
```
Then create the tables from `src/main/resources/db/schema.sql` (18 tables; it already contains every migration):
- **MySQL Workbench:** File > Open SQL Script > `schema.sql`, select the `fleetops` schema, Execute.
- **Command line:** `mysql -u fleetops -p fleetops < src/main/resources/db/schema.sql` (in **cmd**; PowerShell has no
  `<` redirection, use `cmd /c "mysql -u fleetops -p fleetops < src\main\resources\db\schema.sql"` there). On Windows
  `mysql.exe` is usually not on `PATH`; it is in `C:\Program Files\MySQL\MySQL Server 8.0\bin`.

A database created before a table change needs the `ALTER TABLE` statements of `docs/DB_MIGRATIONS.md` (M001 to
M004) instead; a new database does not.

## 2. Configure the connection
Copy the example and fill in your own values. `config.properties` is in `.gitignore` and must never be committed;
there is no default password anywhere in the code.
```
copy src\main\resources\config.properties.example src\main\resources\config.properties      (cmd)
Copy-Item src\main\resources\config.properties.example src\main\resources\config.properties (PowerShell)
cp src/main/resources/config.properties.example src/main/resources/config.properties         (Linux, Git Bash)
```
```properties
db.url=jdbc:mysql://localhost:3306/fleetops
db.user=fleetops
db.password=the password you chose
```
The file is read from the class path, so after changing it run `mvn compile` (or `mvn clean verify`) again before
`mvn exec:java`. It is read as UTF-8; a byte-order mark (Notepad's "UTF-8 with BOM") is ignored.

## 3. Build, test and run
Run every command from the project folder (the program reads `data/` and writes `logs/fleetops.log` there).
```
mvn clean verify        # compile, all tests, JaCoCo report and coverage checks
mvn exec:java           # start FleetOps (main class com.fleetops.Main)
mvn javadoc:javadoc     # JavaDoc in target/reports/apidocs/index.html
```
- **Coverage report:** `target/site/jacoco/index.html` (per package, with lines and branches). The build fails if
  line coverage of `service` + `domain`, or of the whole project, drops below 70 percent (NFR-20).
- **Tests:** about 2200 JUnit 5 tests (Mockito, H2). Without a display (`-Djava.awt.headless=true`) the 26 window tests
  are skipped; `MySqlConnectionTest` runs only when `config.properties` exists.
- On Windows, if `mvn` is not found, add Maven's `bin` folder to `PATH` or call it with its full path; a folder name
  with spaces must be quoted (`& "C:\path with spaces\mvn.cmd" clean verify` in PowerShell). `JAVA_HOME` must be the
  JDK 26 folder, not its `bin`; check with `mvn -version`.

## 4. First start
1. On an empty database FleetOps asks for the **first Administrator** (user name and password, twice). There is no
   default account.
2. Log in, open **Data Import** and choose `data/fleet_adjusted.json`. The TA's original `data/fleet.json` is
   **refused on purpose**: its polygon has a spike and a crossing near Hormuz (FR-13), and the original file is kept
   unchanged (FR-15). See `docs/DATA_NOTES.md`.
3. **Users** > New user: create Dispatchers and Vessel Operators, and link each operator to one vessel.
4. Start a second `mvn exec:java` to log in as another role at the same time; the windows see each other's changes
   within about a second through the database.

Five wrong passwords block an account for 5 minutes (NFR-27). Errors are written to `logs/fleetops.log`; the user sees a
plain message, never a stack trace.

## Roles
| Role | Can do |
|---|---|
| **Administrator** | Accounts (create, edit, deactivate, role, set password), vessels (add, edit, retire), ports (add, edit), restricted areas (draw, edit with the mouse, activate, delete, merge), data import, system limits, fuel settings, alert rules, settings snapshots, reports |
| **Dispatcher** | Fleet table and live map, voyage planning (route, ETA, fuel check), the "No route available" options (hold, divert, override, exit route), recalculation, the simulated clock, alerts (acknowledge, resolve), incidents and help requests (respond, status, assign to me), chat, reports |
| **Vessel Operator** | Own vessel and voyage only: status and map, progress updates (position picked on the map), incidents, help requests, the Dispatcher's answers and chat |

Permissions are enforced in the services, not only by hiding buttons (NFR-11).

## Demo
`docs/TEST_PLAN.md` is a click-through per role with the requirement of every step. Optional demo data, run in MySQL
Workbench after the import; each script has an undo script and changes nothing else:

| Script | Adds | Undo |
|---|---|---|
| `docs/demo/edge_cases_demo.sql` | MV-15 on land (Position Invalid), MV-13 without fuel, MV-6 nearly empty | `edge_cases_demo_undo.sql` |
| `docs/demo/dispatcher_alerts_demo.sql` | Demo operators with incidents, help requests (one older than 15 minutes), chat and alerts | `dispatcher_alerts_demo_undo.sql` |
| `docs/demo/port_cluster_demo.sql` | Ten demo vessels at Bandar Abbas | `port_cluster_demo_undo.sql` |

If MySQL Workbench refuses an undo with error 1175, run `SET SQL_SAFE_UPDATES = 0;` first.

## Project structure
Layers depend downward only: ui -> service -> repository -> domain (checked by `LayeringTest`).

| Package (`com.fleetops`) | Contents |
|---|---|
| (root) | `Main` (start-up), `AppContext` (wires all services), `AppLogging` |
| `ui` | Swing screens: `frame` (login, main window), `admin`, `dispatcher`, `operator`, `map` (Java2D live map), `common` |
| `service` | Business logic and permissions: `auth`, `fleet`, `voyage`, `alert`, `admin`, `sync` (change poller) |
| `strategy` | `route` (visibility graph + shortest path with JTS, exit route) and `fuel` (distance-based, speed-adjusted) |
| `observer` | `FleetEvent`, `FleetEventPublisher`, `FleetEventListener` |
| `security` | `PasswordHasher` (salted PBKDF2), `AccessControl` |
| `repository` | `Repository<T, ID>`, `UnitOfWork`, Hibernate (`hibernate`) and JDBC (`jdbc`) implementations |
| `domain` | Entities and enums (`model`, `enums`) |
| `exception` | `FleetOpsException` and its subclasses |

Patterns: Strategy (routes, fuel), Observer (alerts, map updates), Repository/DAO with Unit of Work, optimistic
locking with a `version` column. More in `docs/ARCHITECTURE.md`.

## Documentation
| Document | Content |
|---|---|
| `docs/SRS.md` | Requirements FR-01..FR-89, NFR-01..NFR-29 |
| `docs/ARCHITECTURE.md` | Layers, packages, patterns, routing design |
| `docs/CLASS_CATALOG.md` | Classes, attributes, methods, relationships |
| `docs/DATABASE_SCHEMA.md`, `docs/DB_MIGRATIONS.md` | Tables and ENUM values; every table change since Phase 1 |
| `docs/DESIGN_CHANGES.md` | How the code differs from the Phase 1 design, row by row |
| `docs/FINAL_CHANGE_LIST.md` | What to update in the Phase 1 SRS, ERD, diagrams and Design Document |
| `docs/TEST_TRACEABILITY.md`, `docs/TEST_PLAN.md` | Requirement-to-test table; manual demo checklist |
| `docs/IMPLEMENTATION_PLAN.md`, `docs/GIT_WORKFLOW.md` | Build order; branch and commit rules |
| `docs/diagrams/`, `docs/mockups/`, `docs/screenshots/` | draw.io diagrams, UI mockups, screenshots |

## Approved extensions beyond the SRS
Recorded with the requirement they extend in `docs/DESIGN_CHANGES.md`:
- **Diversion options (FR-90)** for a voyage without a route, including the rules for a vessel inside a zone (no hold
  at sea inside a zone, up to five shelter ports, exit and hold outside; changes the wording of FR-27 and FR-29).
- **No overlapping active zones** (changes FR-72): an overlapping zone is refused unless the zones are merged.
- **Origin rule** (narrows FR-23): a voyage starts where the vessel is, at its position or at the port it is at.
- **Recalculate all** voyages on request; **edit ports**; **Measure tool** (Dispatcher and Administrator maps).
- **Port cluster display**, **map declutter and selection sync**, **voyage list filters** (display only).
- **Change poller**: separate programs on one database see each other's changes within about a second.
- **Operator tab badges** for new answers and messages.

## Known simplifications and limits
- **FR-82:** at Dispatcher login every help request still Open is highlighted, not only those created while no
  Dispatcher was logged in (no table records when the last Dispatcher logged out). The 15-minute reminder works as
  specified.
- **FR-83 for voyages:** two saves at the same moment are rejected, but a voyage changed by one Dispatcher can be
  changed again from another Dispatcher's older screen without "please reload" (voyage actions carry no version).
- **NFR-11, clock actions:** the internal methods the clock uses to complete or hold a voyage need only a login; no
  screen of another role calls them.
- Run the clock in **one** Dispatcher window: two running clocks move vessels twice per beat.
- Linux was not tried; the program uses no Windows-only API.

## Team
| Name | Roll no. |
|---|---|
| Mahrukh Rehman | 24L-3037 |
| Asadullah Nasir | 24L-3089 |
| Hamna Faisal | 24L-2551 |
