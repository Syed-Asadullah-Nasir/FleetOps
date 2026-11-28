# FleetOps

**Voyage planning and fleet monitoring for ships in the Strait of Hormuz: a Java Swing desktop application with its
own routing engine, live map, conflict alerts and dispatcher-to-vessel coordination.**

![Java](https://img.shields.io/badge/Java-26%20(17--compatible)-orange)
![Swing](https://img.shields.io/badge/UI-Swing%20%2B%20Java2D-blue)
![MySQL](https://img.shields.io/badge/MySQL-8-4479A1)
![Tests](https://img.shields.io/badge/tests-2%2C237%20passing-brightgreen)
![Coverage](https://img.shields.io/badge/line%20coverage-91.7%25-brightgreen)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

![FleetOps Dispatcher dashboard: live fleet map, simulated clock, active alerts and fleet status](docs/screenshots/dispatcher-dashboard.png)

## Overview

FleetOps lets a shipping operations team plan voyages across the Persian Gulf and the Gulf of Oman and keep them safe
while they sail. A **Dispatcher** plans routes and watches the fleet on a live map, an **Administrator** manages vessels,
ports and restricted areas, and each **Vessel Operator** reports progress, incidents and requests for help from on board.

The core of the system is its own routing engine. Routes are calculated inside the navigable water and around every
active restricted area. When a zone closes the strait, FleetOps doesn't draw an unsafe line: it says *"No route
available"*, explains why, and ranks safe alternatives by distance and fuel.

## Highlights

- **Own routing engine:** a visibility graph with shortest-path search over the navigable-water polygon (JTS geometry).
  Every voyage of the 15-vessel fleet is planned within the 3-second target.
- **Clear answers when there is no route:** the cause (blocked by a zone, or no water connection) and ranked options:
  divert to a reachable port, hold, exit the zone and hold outside, or a recorded override.
- **Fuel awareness:** fuel estimates with pluggable burn models, reserve checks, the range in nautical miles, and
  far ports flagged as "override only".
- **Live conflict detection:** alerts for blocked routes, vessels approaching or inside restricted areas, low fuel,
  incidents and unanswered help requests, resolved automatically once the condition clears.
- **Simulated clock:** vessels sail their routes, burn fuel, arrive and run dry in real time or up to 3600× faster.
- **Coordination:** Operators report incidents and request help; Dispatchers answer, set the status and chat in context.
- **Several windows, one database:** separate program windows see each other's changes within about a second.
- **Audit trail and status bar:** the Administrator reads every recorded override, alert action and account change in
  the Audit Log tab; every window shows the simulation clock, the active zones and the database state at the bottom.
- **Safe by design:** salted password hashes, login lockout, role checks in every service, optimistic locking against
  conflicting edits, and one transaction per multi-table change.

## Screens

| Voyage planner: route found | Voyage planner: strait blocked |
|---|---|
| ![Planned route with distance, ETA and fuel check](docs/screenshots/dispatcher-voyages-route.png) | ![No route available with ranked diversion options](docs/screenshots/dispatcher-voyages-no-route.png) |
| Distance, arrival time and fuel check for a planned voyage. | The blocked voyage gets its cause and ranked options; nothing crosses the zone. |

**Incidents and help requests.** Dispatchers see waiting requests at login, respond, assign them to themselves and chat
with the vessel in the context of the request.

![Incidents and help requests with chat and live map](docs/screenshots/dispatcher-incidents.png)

**Vessel Operator.** Operators see only their own vessel and voyage: status, route progress, fuel range, alerts and the
Dispatcher's answers.

![Vessel Operator screen: own vessel, route, fuel and reports](docs/screenshots/operator-my-vessel.png)

**Restricted areas.** Administrators draw and reshape zones with the mouse. Overlapping zones are merged into one,
and vessels already inside a zone must be confirmed first.

![Administrator editing a restricted area with the merge dialog](docs/screenshots/zone-merge-dialog.png)

## How it works

1. **Import the fleet.** The navigable-water polygon, 10 ports and 15 vessels are read from a JSON file and validated:
   closed polygon, no self-crossing, positions in the water. Records that fail are listed, and the import is all or
   nothing.
2. **Plan a voyage.** A voyage starts where the vessel is. The router builds a visibility graph around the active zones
   and finds the shortest safe path; the fuel check compares the estimate with fuel on board plus the reserve.
3. **Sail.** The simulated clock moves each vessel along its route in its own transaction. Alerts are raised and cleared
   as vessels approach zones, run low on fuel or arrive.
4. **React.** When an area changes, every affected voyage is re-checked. Held voyages are offered a recalculation, and
   the Dispatcher picks an option or overrides with a written, audited reason.

## Architecture

```
ui (Swing, Java2D map)  ->  service (rules, permissions)  ->  repository (Hibernate + JDBC)  ->  domain
                              |                                  |
                         strategy (routing, fuel)            MySQL 8
                         observer (events)
```

- **Strategy:** interchangeable route strategies (visibility graph, exit route) and fuel-burn models.
- **Observer:** services publish events after their transaction commits; the map, the alert lists and the conflict
  checks react to them. A change poller carries changes between separate program windows.
- **Repository and Unit of Work:** services use repository interfaces only. Hibernate maps the entities, and JDBC
  handles reports, settings snapshots and the audit log. Multi-table changes commit or roll back together.
- **Layering is enforced:** a test reads every import and fails the build if the UI touches the database or a service
  uses Swing.

## Quality

- **2,237 automated tests** (JUnit 5, Mockito, H2 in MySQL mode):
  - unit tests for routing, fuel, alerts and the clock;
  - end-to-end tests that run the whole application on a test database;
  - a permission matrix that calls all 88 role-limited service methods with every role that must be refused;
  - two-user concurrency tests;
  - timing tests for route calculation and window synchronisation.
- **91.7% line coverage** (JaCoCo). The build fails below 70% for the business layers or for the project as a whole.
- **Stable:** the suite passes run after run, with and without a display; time-based rules run on a controllable test clock.
- Every requirement is traced to its tests in [`docs/TEST_TRACEABILITY.md`](docs/TEST_TRACEABILITY.md).

## Getting started

**Requirements:** JDK 26 (the code also compiles at Java 17), Maven 3.9+, MySQL 8.

**1. Create the database** (MySQL Workbench or the `mysql` client, as `root`; choose your own password):
```sql
CREATE DATABASE fleetops CHARACTER SET utf8mb4;
CREATE USER 'fleetops'@'localhost' IDENTIFIED BY 'choose-a-password';
GRANT ALL PRIVILEGES ON fleetops.* TO 'fleetops'@'localhost';
```
Then run `src/main/resources/db/schema.sql` on the `fleetops` database (in Workbench: File > Open SQL Script >
Execute).

**2. Configure the connection.** Copy `src/main/resources/config.properties.example` to `config.properties` in the
same folder and enter your values. The file is git-ignored, so credentials never reach the repository.
```properties
db.url=jdbc:mysql://localhost:3306/fleetops
db.user=fleetops
db.password=your password
```

**3. Build and run** from the project folder:
```
mvn clean verify     # build, run all tests, coverage report in target/site/jacoco/index.html
mvn exec:java        # start FleetOps
```

**4. First start.** FleetOps asks you to create the first Administrator (there is no default account). Then open
**Data Import**, choose `data/fleet_adjusted.json`, and create Dispatcher and Vessel Operator accounts under **Users**.
To use two roles side by side, start the program twice.

<details>
<summary>Windows notes</summary>

- PowerShell has no `<` redirection: use Workbench, or `cmd /c "mysql -u fleetops -p fleetops < src\main\resources\db\schema.sql"`.
- `mysql.exe` is usually in `C:\Program Files\MySQL\MySQL Server 8.0\bin`, which is not on `PATH`.
- `config.properties` is read from the class path: after editing it, run `mvn compile` again before `mvn exec:java`.
  It is read as UTF-8, and a byte-order mark is ignored.
- `JAVA_HOME` must point to the JDK folder (not its `bin`); check with `mvn -version`. Quote paths with spaces.
</details>

## Demo data

[`docs/TEST_PLAN.md`](docs/TEST_PLAN.md) is a step-by-step demo per role. Optional scripts in `docs/demo/` prepare
interesting situations. Each one has an undo script, and none of them touches anything else.

| Script | What it sets up |
|---|---|
| `edge_cases_demo.sql` | A vessel on land (invalid position), one with no fuel, and one that runs dry while sailing |
| `dispatcher_alerts_demo.sql` | Incidents, help requests (one already overdue) and chat for the Dispatcher's screens |
| `port_cluster_demo.sql` | Ten vessels at one port, to show the clustered port display |

With a restricted area across the strait, a voyage to Muscat shows *"No route available"*: that is the expected, correct
answer.

## Project structure

```
src/main/java/com/fleetops/
  ui/          Swing screens: login, Administrator, Dispatcher, Vessel Operator, live map
  service/     business rules and permissions (auth, fleet, voyage, alert, admin, sync)
  strategy/    routing (visibility graph, exit route) and fuel models
  observer/    events between services and screens
  repository/  Hibernate and JDBC data access, Unit of Work
  domain/      entities and enums
src/main/resources/db/schema.sql     database schema
data/                                fleet data (original and adjusted copy)
docs/                                requirements, architecture, design notes, test plan, screenshots
```

## Known limitations

- A help request counts as "waiting" at Dispatcher login while it is still open, not only if it arrived while no
  Dispatcher was logged in.
- Simultaneous saves of the same voyage are rejected, but an edit made from an outdated voyage screen is not detected.
- Run the simulated clock in one Dispatcher window at a time.

## Documentation

[Requirements](docs/SRS.md) · [Architecture](docs/ARCHITECTURE.md) · [Class catalog](docs/CLASS_CATALOG.md) ·
[Database schema](docs/DATABASE_SCHEMA.md) · [Design changes](docs/DESIGN_CHANGES.md) ·
[Test traceability](docs/TEST_TRACEABILITY.md) · [Demo test plan](docs/TEST_PLAN.md)

## License

MIT License. See [LICENSE](LICENSE).
