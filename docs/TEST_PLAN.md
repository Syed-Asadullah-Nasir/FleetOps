# Manual Test Plan and Demo Checklist

A click-through for the demo, one section per role. Each line is a screen action, what you should see, and the
requirement it shows. Tick the box as you go. The automated tests behind every line are in
`docs/TEST_TRACEABILITY.md`; this plan covers what a person has to look at (screens, colours, dialogs, two windows).

"Clicks" counts the clicks from the role's main screen to the action (NFR-05 asks for at most three for the main
tasks); typing and choosing in a list are not counted.

## 0. Setup (once, about 10 minutes)

1. MySQL 8 running, database `fleetops` created from `src/main/resources/db/schema.sql`, all migrations of
   `docs/DB_MIGRATIONS.md` applied (M004 is needed for the port edit). `src/main/resources/config.properties`
   points to it (see README).
2. `mvn exec:java` starts the program. On an empty database the **first Administrator** dialog appears: create
   `admin` with a password of your choice. (FR-03, FR-87)
3. Administrator > **Data Import**: choose `data/fleet.json` (the TA's original file) > Import. It is **refused** with
   the polygon problems (spike, crossing near Hormuz) and nothing is saved. (FR-13, FR-15)
4. Data Import: choose `data/fleet_adjusted.json` > Import. The summary lists 1 navigable area, 10 ports and
   15 vessels. (FR-11, FR-12, FR-14, FR-86)
5. Administrator > **Users** > New user: `dina` (Dispatcher), `dave` (Dispatcher), `olga` (Vessel Operator),
   `omar` (Vessel Operator). Select `olga`, link her to **MV-3 Cygnus**, Save vessel link. Leave `omar` unlinked.
   (FR-03, FR-05)
6. Optional edge-case data: run `docs/demo/edge_cases_demo.sql` in MySQL Workbench (section 5).

Each role runs in its own program: start `mvn exec:java` once per window (section 4).

## 1. Administrator

| ☐ | Clicks | Action | Expected | Requirement |
|---|---|---|---|---|
| ☐ | 0 | Log in as `admin` | Administrator screen with the tabs Users, Fleet, Ports, Restricted Areas, Data Import, Settings, Reports; header shows the name and Log out | FR-01, FR-02, NFR-04 |
| ☐ | 1 | Users: select `dave` > Deactivate; log in as `dave` in another window | "This account is deactivated" after the right password; Activate brings it back | FR-04 |
| ☐ | 1 | Users: select your own account > Deactivate; change your own role | Refused with a plain message; the last active Administrator always stays | FR-84 |
| ☐ | 2 | Users: select `omar` > Set password | Password is changed; the audit history shows who did it, never the password | FR-04, NFR-10, NFR-13 |
| ☐ | 1 | Fleet: type "Cy" in the search, pick a status | The list filters by name, status and cargo type; the row and the map select each other | FR-10, extension "selection sync" |
| ☐ | 2 | Fleet: New vessel, Pick on map, click open water, Save | The vessel appears on the map; a click on land is refused with "outside the navigable water" | FR-07, FR-71 |
| ☐ | 2 | Fleet: select a vessel > Edit speed > Save changes | Saved; status unchanged | FR-08 |
| ☐ | 2 | Fleet: select MV-3 Cygnus while it has a voyage > Retire | Refused: the voyage must be completed or cancelled first | FR-76 |
| ☐ | 2 | Fleet: select an idle vessel > Retire | Status Retired; it disappears from the Dispatcher's map and planner | FR-09 |
| ☐ | 1 | Ports | Ten ports with name and coordinates | FR-16 |
| ☐ | 2 | Ports: select Doha, change the name > Save changes | Saved; a move that voyages use asks for confirmation | extension "port edit" |
| ☐ | 2 | Restricted Areas: New area, click at least three corners on the map, double-click, name "Hormuz Red Zone", risk High, Save Area. Draw it over the strait from coast to coast (about 26.2-26.8 N, 56.3-56.6 E) | Saved and drawn in the zone colour; the name is written inside it; hover shows "name · risk" | FR-17, FR-22 |
| ☐ | 2 | Restricted Areas: draw a crossing (bow-tie) shape or only two corners | Save is refused with the reason | FR-72 |
| ☐ | 2 | Draw an area that overlaps the Hormuz zone > Save Area | Refused; "Merge overlapping" offers one zone with the highest risk | extension "no overlapping zones" (changes FR-72) |
| ☐ | 2 | Draw an area around MV-4 Dragon (east of Qeshm, about 26.4 N 56.0 E) > Save Area | A dialog lists Dragon as inside and asks to confirm; Cancel saves nothing | FR-66 |
| ☐ | 2 | Select the area > edit a corner by dragging it | Live preview; Save Area asks again for the vessels inside | FR-18, FR-66 |
| ☐ | 2 | Select the area > Deactivate, then Activate | Deactivate never asks; Activate asks for the vessels inside; Dispatcher voyages are re-checked | FR-19, FR-21, FR-66 |
| ☐ | 2 | Select the area > Delete > confirm | Removed; its alerts stay in the alert history | FR-20, FR-73 |
| ☐ | 1 | Settings: change the default burn rate and the minimum reserve > Save limits | Saved; a value out of range is refused with the allowed range | FR-33, NFR-09 |
| ☐ | 1 | Settings: alert rules, set the approach distance to 10 NM and Low fuel to Critical > Save alert rules (switch a type off and on again to see it) | Saved; new alerts follow the rule; a switched-off type raises nothing | FR-40 |
| ☐ | 2 | Settings: Save snapshot "Demo"; Export to file...; change a limit; Restore > confirm | The limit is back; restore needs the confirmation | FR-63, FR-64, NFR-24 |
| ☐ | 2 | Settings: Restore from file... with a text file renamed to `.snapshot` | "Damaged or incompatible file", nothing changes | FR-65 |
| ☐ | 2 | Reports: Period report for a day without voyages > Generate | A report that says there is no data, no error | FR-61, FR-88 |
| ☐ | 1 | Fleet map: Measure, click two ports | Straight-line distance in NM (not on the Operator screen) | extension "Measure tool" |
| ☐ | 1 | Log out | Back to the login screen | FR-06 |

## 2. Dispatcher

| ☐ | Clicks | Action | Expected | Requirement |
|---|---|---|---|---|
| ☐ | 0 | Log in as `dina` | Tabs Dashboard, Voyages, Alerts, Incidents, Reports; the clock is **paused** | FR-02, FR-87 |
| ☐ | 1 | Dashboard | Fleet table with each vessel, destination, fuel, status; live map with legend (chip), ports, vessels with heading | FR-53, FR-54, FR-56 |
| ☐ | 0 | Map: drag, mouse wheel, click a vessel | Pan and zoom; the details show position, speed, heading, fuel, destination, voyage status | FR-55 |
| ☐ | 1 | Voyages: Plan Voyage, vessel MV-3 Cygnus, origin "current position", destination Doha, departure now > Calculate Route | Route drawn, distance, ETA and a passed fuel check shown; only the vessel's position or its port is offered as origin | FR-23, FR-25, FR-34, FR-37, extension "origin rule" |
| ☐ | 1 | Plan a second voyage for Cygnus | Refused: one active voyage per vessel | FR-24 |
| ☐ | 1 | Plan a voyage to Doha for a vessel docked at Doha (Cygnus after it arrived there) | Refused: origin and destination are the same place | FR-74 |
| ☐ | 2 | Select the planned voyage > Edit, change the destination > save; then Cancel voyage | Saved; cancelled voyages leave the active list | FR-32, FR-31 |
| ☐ | 1 | With the Hormuz Red Zone active: plan MV-3 Cygnus to Muscat | **NO ROUTE AVAILABLE** with the cause "Blocked by an active restricted area"; nothing drawn through the zone; a critical alert appears | FR-26, FR-75, FR-38 |
| ☐ | 0 | Look at the options under NO ROUTE AVAILABLE | Hold, the reachable ports nearest first with distance and fuel (one Recommended), ports out of fuel range marked "needs override", "Proceed through" shown as dangerous | FR-27, FR-28, FR-79, FR-90 |
| ☐ | 1 | Choose the recommended port | Voyage diverted with a new route; the No route alert is resolved "auto-resolved" | FR-28, FR-36, FR-81 |
| ☐ | 2 | Plan Cygnus to Muscat again > Override with an empty reason, then with "Escorted by navy" | Empty reason refused; then the voyage is marked overridden; the audit log has the Dispatcher and time | FR-29, NFR-13 |
| ☐ | 1 | Plan a vessel to Muscat > Hold | Voyage Held; the clock never moves it | FR-27, FR-70 |
| ☐ | 0 | (Administrator deletes the Hormuz zone) | The banner offers the held voyage for recalculation; its No route alert is auto-resolved | FR-73, FR-81 |
| ☐ | 1 | Recalculate route (or Recalculate all) | A route through the strait; the voyage can go on | FR-30, FR-73, extension "recalculate all" |
| ☐ | 1 | Dashboard: Start the clock, speed 3600 | Vessels move along their routes and burn fuel; arrival marks the voyage Completed | FR-57, FR-59, NFR-02 |
| ☐ | 1 | Pause, then Resume | The vessels stop and go on | FR-57 |
| ☐ | 2 | Plan a voyage that passes near a zone (within the approach distance) and run the clock | Approaching restricted area warning; inside the zone it becomes a critical "vessel inside restricted area" alert and the marker turns red | FR-38, FR-67 |
| ☐ | 2 | For a vessel inside a zone: Request exit route | The exit leg is drawn in its own colour, then the normal route from its end | FR-68 |
| ☐ | 1 | Alerts | Sorted by severity and time; filters for type, severity, vessel and status | FR-39, FR-41 |
| ☐ | 2 | Select an alert > Acknowledge with a comment; then Resolve | Who and when are recorded; Resolved (history) shows it | FR-42, NFR-13 |
| ☐ | 1 | Incidents | Incidents and help requests in one list, filters by status, severity, vessel | FR-49 |
| ☐ | 2 | Select Olga's help request > Assign to me, Respond "Tug on the way", set Resolved | Status history in the audit log; the alert follows (acknowledged, then resolved); the vessel's blue marker clears | FR-50, FR-52, FR-54 |
| ☐ | 2 | Chat in the context of the request | Messages stored with sender and time | FR-48 |
| ☐ | 1 | Reports: Voyage report for Cygnus's voyage > Generate > Save in database > Export... > Open file... | Vessel, route, distance, fuel, alerts, incidents; the exported file opens again | FR-61, FR-62 |
| ☐ | 1 | Voyages list: status entries with counts, vessel filter, search, column sort, Clear filters | Filters combine | extension "voyage list filters" |

## 3. Vessel Operator

| ☐ | Clicks | Action | Expected | Requirement |
|---|---|---|---|---|
| ☐ | 0 | Log in as `omar` (no vessel) | A message explains that no vessel is linked; no actions | FR-85 |
| ☐ | 0 | Log in as `olga` | Pages "My vessel" and "Report & update"; the map shows **only** MV-3 Cygnus and its voyage | FR-05, FR-51, FR-60 |
| ☐ | 1 | Report & update > Update progress without an active voyage | Refused: no active voyage | FR-80 |
| ☐ | 2 | (Dispatcher plans and starts a voyage for Cygnus) Update progress: Pick on map, a point near the vessel, speed, fuel > Submit progress update | Saved; the Dispatcher's map shows the new position within about a second | FR-58, NFR-02 |
| ☐ | 2 | Update progress with a point far away (farther than the vessel could sail since the last update) | Asked to confirm the jump; No saves nothing | FR-80 |
| ☐ | 2 | Update progress with a point on land | Refused: outside the navigable water | FR-71 |
| ☐ | 2 | Report incident: Mechanical, High, "Engine overheating" > Submit incident | Saved with position and time; a Dispatcher alert appears without reloading | FR-45, FR-47, FR-43 |
| ☐ | 2 | Request assistance: Towing, linked to the incident, a note > Send request | The marker turns blue on the Dispatcher's map; the note is the first chat message | FR-46, FR-47, FR-54 |
| ☐ | 0 | Wait 16 minutes without a Dispatcher answer (or use `docs/demo/dispatcher_alerts_demo.sql`) | A critical reminder alert on the Dispatcher screen | FR-82 |
| ☐ | 1 | My vessel: own reports | The Dispatcher's response and the status; a badge counts new answers | FR-51, extension "tab badges" |

## 4. Two windows (separate programs on one database)

| ☐ | Action | Expected | Requirement |
|---|---|---|---|
| ☐ | Start two programs: `dina` (Dispatcher) and `olga` (Operator). Olga reports an incident | Dina's alert list and map show it within about one second (the change poller reads the database every second) | FR-43, NFR-02, extension "change poller" |
| ☐ | Start a second Dispatcher program as `dave`. Both open the same alert; Dina acknowledges; Dave then resolves the copy he still sees | Dave gets "This alert was changed by someone else. Please reload." and the list reloads | FR-83 |
| ☐ | Same with an incident (Respond in both windows) and with a restricted area (two Administrator windows, edit the same area) | The second save is refused with "please reload" | FR-83 |
| ☐ | Administrator: open the Audit Log tab after changing a user and a restricted area | The newest entries are on top with user, time, record and values; the filter shows one kind | NFR-13 |
| ☐ | Administrator: create, edit, deactivate, activate and delete a restricted area, then open the Audit Log tab and filter on Restricted area | One entry per change (Create, Update, Deactivate, Activate, Delete) with the user and the time | NFR-13 |
| ☐ | Administrator: draw an area and press Save as Inactive | The area is listed as Inactive and is not drawn as blocking; Activate asks FR-66 if vessels are inside | FR-17, FR-19, FR-66 |
| ☐ | Administrator: look at the Vessels inside column, then draw an area over a vessel | The count is red when above zero | FR-66 |
| ☐ | Any role: read the status bar; stop MySQL for a few seconds | Clock, active areas and database are shown; the database turns to "not reachable" and back | NFR-08 |
| ☐ | Both Dispatchers (`dina`, `dave`) select the same Planned voyage; Dina holds it; Dave then presses Cancel on his copy | Dave gets "This voyage was changed by someone else. Please reload." and the list reloads; the voyage stays Held | FR-83 |
| ☐ | (Run migration M005 first.) Log the Dispatcher out. As an Operator, request help. Log in as a Dispatcher | The notice says one help request is waiting. Answer it, request help again while the Dispatcher stays logged in, then open a second Dispatcher window: no notice for the second request | FR-82 |
| ☐ | Run the clock in one Dispatcher window only | Running it in two windows would move vessels twice per beat (known limit, `DESIGN_CHANGES.md` row 20a) | FR-57 |

## 5. Robustness and edge cases

| ☐ | Action | Expected | Requirement |
|---|---|---|---|
| ☐ | Log in with a wrong password five times | The fifth try blocks the account: "try again in 5 minutes"; the right password is refused until the 5 minutes are over | NFR-27 |
| ☐ | While logged in, stop the MySQL80 service (Services app), click around, start it again | A plain "database connection lost" message, no crash, no stack trace; the screens recover | NFR-08, NFR-28 |
| ☐ | Close the program while the clock runs, start it again | The clock starts paused; vessels, voyages and alerts are where they were | FR-87 |
| ☐ | Run `docs/demo/edge_cases_demo.sql`, log in as Administrator > Fleet | MV-15 Orca shows Position Invalid on land; correct it with Edit > Pick on map > open water > Save: it becomes Idle | FR-71 |
| ☐ | Dispatcher: plan MV-13 Mirage (0 t fuel) | Refused: no fuel on board | FR-77 |
| ☐ | Dispatcher: plan MV-6 Falcon (30 t) to a port about 100 NM away | Planned with a shortfall and a low-fuel alert; the divert list marks far ports "needs override" | FR-35, FR-79 |
| ☐ | Start Falcon's voyage, clock speed 3600 | Within a few beats: fuel 0, critical alert, vessel stopped, voyage Held | FR-78 |
| ☐ | Run `docs/demo/edge_cases_demo_undo.sql` after cancelling Falcon's voyage | The three vessels have the file's values again | |

## 6. Demo SQL scripts

All scripts live in `docs/demo/`. They are never run by the program or the tests; run them yourself in MySQL
Workbench on the `fleetops` database after the adjusted fleet was imported. Each has an undo script.

| Script | What it adds | Undo |
|---|---|---|
| `edge_cases_demo.sql` | Updates only MV-15 Orca (position on land, Position Invalid), MV-13 Mirage (0 t) and MV-6 Falcon (30 t), each only if it has no unfinished voyage | `edge_cases_demo_undo.sql` (file values back), or Data Import with "Update records whose ID already exists" |
| `dispatcher_alerts_demo.sql` | Three inactive demo operators with incidents, help requests (one older than 15 minutes), chat messages and their alerts | `dispatcher_alerts_demo_undo.sql` |
| `port_cluster_demo.sql` | Ten demo vessels DEMO-01..DEMO-10 at Bandar Abbas (six on the ring and a "+4" chip) | `port_cluster_demo_undo.sql` |

MySQL Workbench in safe-update mode may refuse an undo (error 1175); run `SET SQL_SAFE_UPDATES = 0;` first.

## 7. After the demo

Run the undo scripts of the demo scripts you used. To start from an empty database again, drop and re-create the
tables from `schema.sql` (ask before doing this on a shared database).
