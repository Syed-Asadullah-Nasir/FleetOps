# FleetOps - Software Requirements Specification

Group 3: Mahrukh Rehman (24L-3037), Asadullah Nasir (24L-3089), Hamna Faisal (24L-2551). Converted from `FleetOps_SRS.docx` (both are version 2, updated to the delivered system; see 1.5); FR/NFR IDs are used in commit messages and tests.

# 1. Introduction

## 1.1 Purpose

This document lists the functional requirements (FRs) and non-functional requirements (NFRs) of FleetOps, a centralized Java Swing desktop application for planning and monitoring ship voyages, detecting route, restricted-area and fuel conflicts, tracking incidents, and coordinating assistance between dispatchers and vessel operators.

## 1.2 Scope

FleetOps is built around the Strait of Hormuz scenario provided by the TA (fleet.json): 15 cargo vessels, 10 ports and a polygon describing the navigable water. Routes are computed inside this polygon while avoiding active restricted areas. If a restricted area blocks every possible path, the system reports that no route is available. The routes are for planning only and are not intended for real navigation.

## 1.3 Users

| **Role**        | **Responsibilities**                                                                                                  |
|-----------------|-----------------------------------------------------------------------------------------------------------------------|
| Administrator   | Manages vessels, user accounts, restricted areas, system limits and alert rules.                                      |
| Dispatcher      | Plans and monitors voyages, assigns vessels, handles operational alerts, and responds to incidents and help requests. |
| Vessel Operator | Monitors the assigned vessel and voyage, updates voyage progress, reports incidents and requests assistance.          |

## 1.4 Definitions

| Term            | Meaning                                                                                                 |
|-----------------|---------------------------------------------------------------------------------------------------------|
| Restricted area | A polygon on the map that vessels must not cross while it is active (for example, the Hormuz Red Zone). |
| Navigable water | The polygon inside which vessels may travel.                                                            |
| Voyage          | A planned trip of one vessel from an origin to a destination port.                                      |
| Alert           | A system-generated notice for a dispatcher about a conflict, incident or help request.                  |
| Help request    | An assistance request sent by a vessel operator to dispatchers.                                         |
| Override        | A dispatcher decision to proceed although the system found no safe route, recorded with a reason.       |
| FR / NFR        | Functional requirement / non-functional requirement.                                                    |

Coordinates are written as \[latitude, longitude\] in decimal degrees, as in the TA's file. Distances are in nautical miles, speed in knots and fuel in tons.

## 1.5 Changes in Version 2

Version 1 is the Phase 1 document (November 2026). Version 2 (8 December 2026) brings the requirements in line with the delivered system; the changes were agreed by the team during implementation and are recorded with their reasons in docs/DESIGN_CHANGES.md.

New requirements: FR-90 (diversion options when a voyage has no route), FR-91 (edit ports) and FR-92 (measure distances on the map).

Changed requirements: FR-04 (set a password), FR-19 (save an area as inactive), FR-22 (area names on the map), FR-23 (a voyage starts where the vessel is), FR-27 and FR-29 (vessels inside a restricted area, override route), FR-30 (recalculate all unfinished voyages), FR-43 (separate program windows), FR-53 (vessels at a port, port names), FR-56 (voyage list filters), FR-66 (vessels inside each area), FR-72 (active areas may not overlap; merge), NFR-05 (status bar) and NFR-13 (more audit entries, Audit Log screen).

Not built: the refuelling ship that was discussed as an extension is future work.

# 2. Functional Requirements

## 2.1 User and Role Management

| ID    | Requirement                                                                                                                                                          | Actor         |
|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| FR-01 | The system shall require a username and password to log in.                                                                                                          | All users     |
| FR-02 | The system shall support three roles: Administrator, Dispatcher and Vessel Operator, and shall show each user only the screens and actions allowed for their role.   | All users     |
| FR-03 | The Administrator shall be able to create user accounts and assign each account exactly one role.                                                                    | Administrator |
| FR-04 | The Administrator shall be able to edit user accounts, deactivate or reactivate them, and set a new password for an account (stored as a salted hash; a blocked account is unblocked). A deactivated user shall not be able to log in. | Administrator |
| FR-05 | The Administrator shall be able to link each Vessel Operator account to one assigned vessel. A Vessel Operator shall only see and act on that vessel and its voyage. | Administrator |
| FR-06 | The system shall allow a logged-in user to log out and shall return to the login screen.                                                                             | All users     |

## 2.2 Fleet Management

| ID    | Requirement                                                                                                                                                                                     | Actor                     |
|-------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------|
| FR-07 | The Administrator shall be able to add a vessel with an ID, name, cargo type, speed, fuel on board, position, heading and status. The destination of a vessel is taken from its current voyage. | Administrator             |
| FR-08 | The Administrator shall be able to edit the details of an existing vessel.                                                                                                                      | Administrator             |
| FR-09 | The Administrator shall be able to retire a vessel. A retired vessel shall get the status Retired, shall be kept in the database for history and shall not be assignable to new voyages.        | Administrator             |
| FR-10 | The system shall let Administrators and Dispatchers view the list of vessels and search or filter it by name, status or cargo type.                                                             | Administrator, Dispatcher |
| FR-11 | The Administrator shall be able to import vessels from the TA's fleet JSON file into the database, and the system shall report any record that could not be imported.                           | Administrator             |

## 2.3 Port and Navigable-Water Management

| ID    | Requirement                                                                                                                                                                           | Actor                     |
|-------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------|
| FR-12 | The Administrator shall be able to import ports and the navigable-water polygon from the fleet JSON file into the database.                                                           | Administrator             |
| FR-13 | On import, the system shall validate the navigable-water polygon (closed, at least three points, no self-crossing edges) and shall reject an invalid polygon with a clear message.    | Administrator             |
| FR-14 | On import, the system shall check that every port and every vessel position lies inside the navigable water, within a small configurable tolerance, and shall list those that do not. | Administrator             |
| FR-15 | The system shall keep the original imported file unchanged and shall allow the Administrator to import an adjusted copy of the data.                                                  | Administrator             |
| FR-16 | The system shall let Administrators and Dispatchers view the list of ports with their names and coordinates.                                                                          | Administrator, Dispatcher |
| FR-91 | The Administrator shall be able to edit a port's name, country and location. Moving a port that unfinished voyages use shall require confirmation and shall recalculate their routes. | Administrator |

## 2.4 Restricted-Area Management

| ID    | Requirement                                                                                                                                                                     | Actor         |
|-------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| FR-17 | The Administrator shall be able to create a restricted area by drawing a polygon on the map and entering a name, description and risk level.                                    | Administrator |
| FR-18 | The Administrator shall be able to edit the shape and details of a restricted area.                                                                                             | Administrator |
| FR-19 | The Administrator shall be able to activate and deactivate a restricted area. Only active restricted areas shall be used in route calculation and conflict checks. A new restricted area may be saved as inactive; it is checked for overlaps with other areas only when it is activated. | Administrator |
| FR-20 | The Administrator shall be able to delete a restricted area after confirmation. Alerts that refer to it shall be kept in the history.                                           | Administrator |
| FR-21 | When a restricted area is created, changed, activated or deactivated, the system shall re-check all planned and in-transit voyages and shall raise or clear alerts accordingly. | System        |
| FR-22 | The system shall draw active restricted areas on the map in a distinct colour and shall let users see their name and risk level: the name is written inside the area while it fits, and the name and risk level are shown as a tooltip. | System |

## 2.5 Voyage Planning and Routing

| ID    | Requirement                                                                                                                                                                                                                                  | Actor              |
|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------|
| FR-23 | The Dispatcher shall be able to create a voyage by choosing a vessel, an origin (the vessel's current position, or the port the vessel is at), a destination port and a departure time. | Dispatcher |
| FR-24 | The system shall allow a vessel to have only one active voyage at a time and shall not allow retired vessels to be assigned.                                                                                                                 | System             |
| FR-25 | The system shall calculate the shortest route between origin and destination that stays inside the navigable water and does not cross any active restricted area, and shall show the route's waypoints, distance and estimated arrival time. | System             |
| FR-26 | If no route exists, the system shall show a "No route available" message, shall not draw any route through a restricted area, and shall create a critical alert for the voyage.                                                              | System             |
| FR-27 | When no route exists, the system shall offer the Dispatcher three options: hold position, divert to a reachable port, or override. For a vessel at sea inside an active restricted area, holding position is not offered; the options of FR-90 apply. | System |
| FR-28 | For the divert option, the system shall list the ports that can be reached without crossing an active restricted area, ordered by distance, and shall create the new route to the chosen port.                                               | System             |
| FR-29 | The override option shall require a written reason, shall record the Dispatcher and the time, shall mark the voyage as overridden, and shall use the route with the least distance inside active restricted areas. | Dispatcher |
| FR-30 | The Dispatcher shall be able to recalculate a route on demand, and the system shall also recalculate it when an active restricted area changes. The Dispatcher shall also be able to recalculate all unfinished voyages at once; overridden voyages and held voyages that have a route are left as they are. | Dispatcher, System |
| FR-31 | The system shall track a voyage status: Planned, In Transit, Held, Diverted, Completed or Cancelled.                                                                                                                                         | System             |
| FR-32 | The Dispatcher shall be able to edit or cancel a planned voyage.                                                                                                                                                                             | Dispatcher         |

## 2.6 Fuel Management

| ID    | Requirement                                                                                                                                                                              | Actor         |
|-------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| FR-33 | The Administrator shall be able to configure the default fuel burn rate (with an optional per-vessel override) and the minimum fuel reserve used by the system.                          | Administrator |
| FR-34 | For every voyage, the system shall estimate the fuel needed from the route distance and the configured burn rate, and shall compare it with the fuel on board plus the required reserve. | System        |
| FR-35 | If the fuel is not sufficient, the system shall flag the voyage, show the shortfall and create a low-fuel alert.                                                                         | System        |
| FR-36 | The system shall repeat the fuel check whenever a route changes, including after a diversion or a recalculation.                                                                         | System        |
| FR-37 | The system shall show the fuel estimate and the result of the fuel check on the voyage plan.                                                                                             | System        |

## 2.7 Alert and Conflict Detection

| ID    | Requirement                                                                                                                                                                                                                                                  | Actor         |
|-------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| FR-38 | The system shall automatically create alerts for: blocked route, restricted-area conflict, insufficient fuel, vessel approaching a restricted area, vessel inside a restricted area, new incident, new help request, and unanswered help request (reminder). | System        |
| FR-39 | Each alert shall record its type, severity (information, warning or critical), vessel, voyage, time created and status (open, acknowledged or resolved).                                                                                                     | System        |
| FR-40 | The Administrator shall be able to configure alert rules: enable or disable each alert type, set the approach distance to a restricted area, and set the severity of each type.                                                                              | Administrator |
| FR-41 | The Dispatcher shall be able to view the active alerts, sorted by severity and time, and filter them by type, severity, vessel or status.                                                                                                                    | Dispatcher    |
| FR-42 | The Dispatcher shall be able to acknowledge and resolve an alert with an optional comment, and the system shall record who did it and when.                                                                                                                  | Dispatcher    |
| FR-43 | New alerts shall appear on the dashboard and on the map without the user having to reload the screen. This also applies when Dispatchers and Vessel Operators use separate program windows on the same database; changes appear within about one second. | System |
| FR-44 | The system shall not create a duplicate alert while an open alert already exists for the same condition on the same vessel or voyage.                                                                                                                        | System        |

## 2.8 Incident and Assistance Management

| ID    | Requirement                                                                                                                                                                                                                                           | Actor                       |
|-------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------|
| FR-45 | The Vessel Operator shall be able to report an incident for the assigned vessel by choosing a type and severity and entering a description. The system shall add the vessel's position and the time automatically.                                    | Vessel Operator             |
| FR-46 | The Vessel Operator shall be able to send a help request for the assigned vessel, optionally linked to an incident.                                                                                                                                   | Vessel Operator             |
| FR-47 | Each new incident and help request shall create an alert for dispatchers.                                                                                                                                                                             | System                      |
| FR-48 | The Dispatcher and the Vessel Operator shall be able to exchange text messages in the context of an incident or help request. Each message shall be stored with its sender and time, and an operator shall only see messages for the assigned vessel. | Dispatcher, Vessel Operator |
| FR-49 | The Dispatcher shall be able to view incidents and help requests and filter them by status, severity or vessel.                                                                                                                                       | Dispatcher                  |
| FR-50 | The Dispatcher shall be able to respond to an incident or help request by entering a response text and updating its status: Open, Acknowledged, In Progress or Resolved.                                                                              | Dispatcher                  |
| FR-51 | The Vessel Operator shall be able to view their own reports, current status and the Dispatcher's responses.                                                                                                                                           | Vessel Operator             |
| FR-52 | The system shall keep a history of every status change of an incident or help request (old status, new status, user and time) in the audit log.                                                                                                       | System                      |

## 2.9 Live Map and Fleet Monitoring

| ID    | Requirement                                                                                                                                                                                                  | Actor           |
|-------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------|
| FR-53 | The system shall show an interactive map of the region with the navigable water, ports, vessels with their heading, planned routes, active restricted areas and active alerts. Vessels at the same port are drawn on a ring around it, with a "+N" list when there are more than six, and port names are thinned out when the map is zoomed out. | System |
| FR-54 | The system shall colour vessels by status: normal, route blocked, low fuel and help requested, and shall show a legend.                                                                                      | System          |
| FR-55 | The user shall be able to pan and zoom the map and select a vessel to see its details (position, speed, heading, fuel, destination and voyage status).                                                       | All users       |
| FR-56 | The Dispatcher shall be able to see a fleet status table with each vessel, its destination, fuel and status, and a voyage list that can be filtered by status, vessel and text and sorted by any column. | Dispatcher |
| FR-57 | The system shall provide a simulated clock that the Dispatcher can start, pause and resume, with an adjustable speed. While it runs, it shall move vessels along their routes and reduce their fuel.         | Dispatcher      |
| FR-58 | The Vessel Operator shall be able to update voyage progress by entering position, speed, remaining fuel and voyage status. The system shall validate the values and show the update on the Dispatcher's map. | Vessel Operator |
| FR-59 | When a vessel reaches its destination port, the system shall mark the voyage as Completed.                                                                                                                   | System          |
| FR-60 | The Vessel Operator shall see only the assigned vessel and its voyage on the map.                                                                                                                            | Vessel Operator |
| FR-92 | The Dispatcher and the Administrator shall be able to measure the straight-line distance in nautical miles between points clicked on the map. | Dispatcher, Administrator |

## 2.10 Reports and Settings Snapshots

| ID    | Requirement                                                                                                                                                                                                                         | Actor                     |
|-------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------|
| FR-61 | The Dispatcher and the Administrator shall be able to generate a voyage report for a selected voyage or time period, showing the vessel, route, distance, fuel, alerts and incidents.                                               | Dispatcher, Administrator |
| FR-62 | The system shall save a generated report using Java object serialization, store it in the database, allow it to be exported to a file, and be able to restore it later (from the database or from an exported file) and display it. | System                    |
| FR-63 | The Administrator shall be able to save a settings snapshot (system limits, fuel settings and alert rules) using Java object serialization, store it in the database, and export it to a file.                                      | Administrator             |
| FR-64 | The Administrator shall be able to restore a settings snapshot (from the database or from an exported file) after confirmation, and the system shall apply the restored settings.                                                   | Administrator             |
| FR-65 | If a report or snapshot file is corrupt or from an incompatible version, the system shall show an error message and shall leave the current data unchanged.                                                                         | System                    |

## 2.11 Restricted-Area and Position Edge Cases

| ID    | Requirement                                                                                                                                                                                                                                                                                                                                                                          | Actor         |
|-------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| FR-66 | When an Administrator creates, edits or activates a restricted area that already contains one or more vessels, the system shall list the affected vessels and ask for confirmation before applying the change. The list of restricted areas shall show how many vessels are inside each area. | Administrator |
| FR-67 | If a vessel is inside an active restricted area, the system shall raise a critical alert of type "vessel inside restricted area" instead of the "approaching restricted area" alert, and shall show the vessel in the blocked colour on the map.                                                                                                                                     | System        |
| FR-68 | For a vessel inside an active restricted area, the Dispatcher shall be able to request an exit route: the shortest path from the vessel to the nearest point outside the area. The system shall draw this exit leg in a different colour and shall continue the normal route from its end. If no exit path exists, the "No route available" handling of FR-26 and FR-27 shall apply. | Dispatcher    |
| FR-69 | If the origin or the destination of a voyage lies inside an active restricted area, the system shall report "No route available", state which point is inside which area, and offer hold position, divert to a reachable port, or override.                                                                                                                                          | System        |
| FR-70 | While a voyage has no valid route and is in the Held status, the simulated clock shall not move its vessel.                                                                                                                                                                                                                                                                          | System        |
| FR-71 | If a vessel position lies outside the navigable water, the system shall reject it when entered by a Vessel Operator. If it comes from an import, the system shall give the vessel the status Position Invalid and exclude it from routing until an Administrator corrects it.                                                                                                        | System        |
| FR-72 | When an Administrator draws or edits a restricted area, the system shall require at least three points and no self-crossing edges and shall ignore any part outside the navigable water. An active restricted area shall not overlap another active restricted area: the system shall offer to merge them into one area with the highest risk level, or the Administrator adjusts the shape. | Administrator |
| FR-73 | When a restricted area is deactivated or deleted, the system shall re-check voyages that are Held or have a "No route available" alert, shall clear the alerts that no longer apply, and shall offer the Dispatcher a recalculation.                                                                                                                                                 | System        |

## 2.12 Voyage and Fuel Edge Cases

| ID    | Requirement                                                                                                                                                                                                                                                             | Actor                   |
|-------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------|
| FR-74 | The system shall reject a voyage whose origin and destination are the same place, with a clear message.                                                                                                                                                                 | Dispatcher              |
| FR-75 | When no route exists, the system shall state the cause: either blocked by a restricted area, or no connection inside the navigable water even without restricted areas.                                                                                                 | System                  |
| FR-76 | The system shall not allow a vessel with an active voyage to be retired. The voyage must first be completed or cancelled.                                                                                                                                               | Administrator           |
| FR-77 | The system shall not allow a vessel with zero or missing fuel on board to be assigned to a voyage.                                                                                                                                                                      | System                  |
| FR-78 | If a vessel's fuel reaches zero during the simulation, the system shall raise a critical alert, stop the vessel and set its voyage to Held.                                                                                                                             | System                  |
| FR-79 | In the divert list, the system shall mark ports that cannot be reached with the fuel on board plus the reserve. Such a port shall only be selectable through the override option.                                                                                       | System                  |
| FR-80 | The system shall reject a progress update for a vessel that has no active voyage. It shall also ask the Vessel Operator to confirm an update whose new position is farther from the previous one than the vessel could travel at its maximum speed in the elapsed time. | Vessel Operator, System |
| FR-90 | When a voyage has no route, the system shall give the Dispatcher a list of options, each marked as recommended (at most one), available, needs override or hold, and each showing its route, total distance, distance inside active restricted areas, and fuel needed against fuel on board and reserve. The system shall not change the voyage until the Dispatcher confirms an option. For a vessel outside every active restricted area, the options are the ports reachable without entering an active restricted area, the nearest one recommended, and holding position. For a vessel inside an active restricted area whose destination cannot be reached after an exit route, the options are the original destination, the other ports (at most five shelter ports) and exiting to the nearest safe point to hold there, ranked by the distance inside restricted areas and then the total distance; holding position at sea inside the area is not offered, and a vessel docked at a port inside the area is offered to stay at that port. Requesting the exit route and proceeding through the restricted area are listed but never recommended. A port inside an active restricted area, a route that enters one, or a port beyond the fuel range shall be selectable only through the override option. If the vessel has fuel on board but no option is within its fuel range, holding position is recommended, the fuel range is shown and the Operator is asked to request assistance. The "No route available" alert shall name the recommended option and the fuel range. | Dispatcher, System |

## 2.13 Alert, Concurrency and Data Edge Cases

| ID    | Requirement                                                                                                                                                                                                                                              | Actor           |
|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------|
| FR-81 | When the condition that raised an alert no longer holds, the system shall mark the alert as resolved automatically with the note "auto-resolved" and shall keep it in the history.                                                                       | System          |
| FR-82 | If a help request stays unanswered for longer than a configurable time (default 15 minutes), the system shall raise a critical reminder alert. Help requests created while no Dispatcher is logged in shall be highlighted at the next Dispatcher login. | System          |
| FR-83 | If two users change the same record (voyage, alert, incident or restricted area) at the same time, the system shall reject the second save and ask the user to reload the record, using optimistic locking.                                              | System          |
| FR-84 | The system shall not allow an Administrator to deactivate their own account or to change their own role, and shall always keep at least one active Administrator.                                                                                        | Administrator   |
| FR-85 | If a Vessel Operator account is not linked to a vessel, or is linked to a retired vessel, the operator shall be able to log in but shall see a message explaining this and shall not be offered any actions.                                             | Vessel Operator |
| FR-86 | A data import shall run as one transaction: either everything is imported or nothing is. If an ID already exists, the system shall let the Administrator choose to skip or update it, and shall show a summary at the end.                               | Administrator   |
| FR-87 | When the application starts, the simulated clock shall start paused, and the vessels, voyages and alerts shall be restored from the database.                                                                                                            | System          |
| FR-88 | If a report is requested for a period with no records, the system shall produce a report that states there is no data instead of showing an error.                                                                                                       | System          |
| FR-89 | The system shall reject a restored settings snapshot that contains values outside the allowed ranges and shall leave the current settings unchanged.                                                                                                     | Administrator   |

# 3. Non-Functional Requirements

## 3.1 Performance

| ID     | Requirement                                                                                                                             |
|--------|-----------------------------------------------------------------------------------------------------------------------------------------|
| NFR-01 | A route calculation for one voyage shall finish within 3 seconds on the TA's data (15 vessels, 10 ports).                               |
| NFR-02 | Map changes caused by a simulation step, a progress update or a new alert shall be visible within 1 second.                             |
| NFR-03 | Long operations (route calculation, import, report generation) shall run in the background so that the user interface stays responsive. |

## 3.2 Usability

| ID     | Requirement                                                                                                                                       |
|--------|---------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-04 | The user interface shall be built with Java Swing and shall follow a consistent layout across all screens.                                        |
| NFR-05 | Each role shall see a screen designed for its tasks, and the main tasks of each role shall be reachable within three clicks from the main screen. Every role's window shall show a status bar with the simulated clock, the number of active restricted areas and whether the database is reachable. |
| NFR-06 | Error and validation messages shall be written in plain language and shall tell the user what to correct.                                         |

## 3.3 Reliability and Data Integrity

| ID     | Requirement                                                                                                                                                                                                                      |
|--------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-07 | Operations that change several tables at once (for example, saving an incident and creating its alert, or saving a voyage with its route) shall run in one database transaction, with commit on success and rollback on failure. |
| NFR-08 | If the database connection is lost, the system shall show a clear message and shall not crash or lose data that was already saved.                                                                                               |
| NFR-09 | The system shall validate all input (ranges for coordinates, speed and fuel, required fields, valid dates) before saving it.                                                                                                     |

## 3.4 Security

| ID     | Requirement                                                                                                                          |
|--------|--------------------------------------------------------------------------------------------------------------------------------------|
| NFR-10 | Passwords shall be stored only as salted hashes and never as plain text.                                                             |
| NFR-11 | Role permissions shall be enforced in the service layer, not only by hiding buttons in the user interface.                           |
| NFR-12 | All SQL executed through JDBC shall use parameterized queries.                                                                       |
| NFR-13 | Overrides, alert actions, incident status changes and account changes shall be recorded with the user and the time in the audit log, as well as the creation, change, activation, deactivation, merging and deletion of restricted areas, port edits and snapshot restores. The Administrator shall be able to read the audit log, newest first, filtered by the kind of record. |

## 3.5 Maintainability and Design

| ID     | Requirement                                                                                                                                                                            |
|--------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-14 | The system shall use a layered architecture with separate presentation, service, repository and domain layers, where each layer depends only on the layer below it.                    |
| NFR-15 | SOLID principles shall be applied where they fit, for example by using interfaces for repositories and routing so that parts can be replaced and tested separately.                    |
| NFR-16 | At least three design patterns shall be implemented and justified: Strategy (route and fuel-burn calculation), Observer (alerts and map updates) and Repository/DAO (database access). |
| NFR-17 | All public classes and methods shall have JavaDoc.                                                                                                                                     |
| NFR-18 | The source code shall be kept in a GitHub or GitLab repository with regular commits from all group members.                                                                            |

## 3.6 Testability

| ID     | Requirement                                                                                                                                                                              |
|--------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-19 | The core business logic (route calculation, restricted-area checks, fuel check, alert generation, simulation) shall be covered by JUnit tests, including the case where no route exists. |
| NFR-20 | A JaCoCo coverage report shall be generated, with a target of at least 70 percent line coverage of the service and domain layers.                                                        |

## 3.7 Technology and Data

| ID     | Requirement                                                                                                                                                                                          |
|--------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-21 | The system shall be written in Java and built with Maven.                                                                                                                                            |
| NFR-22 | The system shall store its data in a MySQL database.                                                                                                                                                 |
| NFR-23 | The system shall use JDBC for database access (parameterized queries, transactions, commit and rollback) together with Hibernate for entity mapping and relationships.                               |
| NFR-24 | Reports and settings snapshots shall use Java object serialization with a fixed serialVersionUID, so that incompatible files can be detected.                                                        |
| NFR-25 | Coordinates shall be handled as decimal degrees in the order \[latitude, longitude\], distances in nautical miles, speed in knots and fuel in tons, as in the TA's data.                             |
| NFR-26 | The system shall run on Windows and Linux with JDK 17 or later and shall not need an internet connection for the map, which is drawn from the stored navigable-water, port and restricted-area data. |

## 3.8 Robustness and Error Handling

| ID     | Requirement                                                                                                                                      |
|--------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| NFR-27 | After 5 failed login attempts for the same account, the system shall block further attempts for that account for 5 minutes.                      |
| NFR-28 | Unexpected errors shall be written to a log file with a timestamp and the user, and the user shall see a plain message instead of a stack trace. |
| NFR-29 | The behaviors in sections 2.11 to 2.13 that involve business logic shall be covered by JUnit tests.                                              |

# 4. Traceability to the Proposal Features

Each proposal feature and the requirements that cover it:

| Proposal feature                                 | Requirements                     |
|--------------------------------------------------|----------------------------------|
| 1\. User and role management                     | FR-01 to FR-06, NFR-10, NFR-11   |
| 2\. Fleet management                             | FR-07 to FR-11                   |
| 3\. Port and navigable-water management | FR-12 to FR-16, FR-91 |
| 4\. Restricted-area management                   | FR-17 to FR-22                   |
| 5\. Voyage planning and routing | FR-23 to FR-32, FR-90 |
| 6\. Fuel management                              | FR-33 to FR-37                   |
| 7\. Alert and conflict detection                 | FR-38 to FR-44                   |
| 8\. Incident and assistance management           | FR-45 to FR-52                   |
| 9\. Live map and fleet monitoring | FR-53 to FR-60, FR-92 |
| 10\. Reports and settings snapshots              | FR-61 to FR-65, NFR-24           |
| Unusual and unexpected situations (all features) | FR-66 to FR-90, NFR-27 to NFR-29 |
| Course technical requirements                    | NFR-04, NFR-07, NFR-12 to NFR-24 |
