# FleetOps

A Java Swing desktop system for planning and monitoring ship voyages. FleetOps detects route, restricted-area and fuel conflicts, and helps dispatchers and vessel operators coordinate incidents and assistance.

University project - ITU CodeRush, **Group 3**: Mahrukh Rehman (24L-3037), Asadullah Nasir (24L-3089), Hamna Faisal (24L-2551).

## Features
- Role-based access: Administrator, Dispatcher, Vessel Operator
- Fleet, port and navigable-water management (import from the TA's `fleet.json`)
- Restricted-zone management (draw on the map, activate / deactivate, risk levels)
- Own route planning over the navigable water, avoiding active restricted zones, with a clear "No route available" result and Hold / Divert / Override options
- Fuel sufficiency checks (pluggable fuel-burn strategies)
- Alerts and conflict detection (observer-based, live updates)
- Incident and assistance requests with dispatcher-operator chat
- Live map with a simulated clock that moves vessels
- Reports and settings snapshots (Java serialization)

## Tech stack
Java 26 - Maven - Swing - Hibernate 6 + JDBC - MySQL 8 - JTS - JUnit 5 - Mockito - JaCoCo - JavaDoc

Design patterns: Strategy, Observer, Repository/DAO. Layered architecture (ui, service, repository, domain).

## Getting started
### Prerequisites
JDK 26, Maven 3.9+, MySQL 8 running locally, Git.

### 1. Clone
```
git clone <repo-url>
cd fleetops
```
### 2. Create the database
```
mysql -u root -p -e "CREATE DATABASE fleetops CHARACTER SET utf8mb4;"
mysql -u root -p fleetops < src/main/resources/db/schema.sql
```
### 3. Configure
```
cp src/main/resources/config.properties.example src/main/resources/config.properties
```
Edit `config.properties` with your MySQL user and password. This file is git-ignored.

### 4. Build, test and run
```
mvn clean verify          # compile, test, JaCoCo report
mvn exec:java             # start the app
```
Coverage report: `target/site/jacoco/index.html`. JavaDoc: `mvn javadoc:javadoc`.

### 5. First login and sample data
On the first start, when the database has no account yet, FleetOps asks you to create the first Administrator (user name and password; there is no default password). Sign in with it, open **Import fleet data** and choose `data/fleet.json` (or `data/fleet_adjusted.json`).

## Project layout
```
src/main/java/com/fleetops/   ui, service, strategy, observer, security, exception, repository, domain
src/main/resources/           db/schema.sql, config.properties.example
src/test/java/com/fleetops/   JUnit tests (mirrors main)
data/                         fleet.json (TA data) and adjusted copy
docs/                         SRS, class catalog, database schema, architecture, diagrams
```

## Documentation
| Document | Content |
|---|---|
| `docs/SRS.md` | Functional and non-functional requirements |
| `docs/ARCHITECTURE.md` | Layers, packages, patterns, routing design |
| `docs/CLASS_CATALOG.md` | Classes, attributes, methods, relationships |
| `docs/DATABASE_SCHEMA.md` | MySQL tables and ENUM values |
| `docs/DB_MIGRATIONS.md` | `ALTER TABLE` statements for every table change since Phase 1, and whether they are applied locally |
| `docs/DESIGN_CHANGES.md` | How the code differs from the Phase 1 diagrams and catalog (tables, signatures, classes, arrows, decisions) |
| `docs/mockups/` | UI mockups (dispatcher, planner, operator) |
| `docs/diagrams/` | Use case, class, ERD and package diagrams (draw.io) |
| `docs/GIT_WORKFLOW.md` | Branching and commit rules |

## Contributing
Branch from `main` (`feature/<name>`), commit small and often using Conventional Commits, push, open a pull request. See `docs/GIT_WORKFLOW.md`.

## Team
| Name | Roll no. |
|---|---|
| Mahrukh Rehman | 24L-3037 |
| Asadullah Nasir | 24L-3089 |
| Hamna Faisal | 24L-2551 |
