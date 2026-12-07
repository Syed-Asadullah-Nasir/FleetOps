# Database Schema (MySQL)

Generated from `docs/diagrams/FleetOps_ERD.drawio`; version 2 of the ERD (2026-12-08) shows every column below, including the migrations M001 to M005. The ERD is the source of truth; keep `schema.sql` and the Hibernate mappings in sync with it. `FK` columns reference the table named in the relationship lines of the ERD (e.g. `user_id` -> `users`).

> **Change in row 6 (fleet import):** `vessels.code` and `ports.code` (the IDs from the fleet file, for example `MV-1` and `KWT-1`; required by FR-07 and FR-86) were added, and `vessels.fuel_capacity_t`, `vessels.fuel_burn_t_per_nm` and `ports.country` became nullable. A NULL burn rate means the vessel uses the system default (FR-33); capacity and country are NULL when they are not known.

> **Change in row 13 (simulated clock):** `vessels.position_updated_at` (DATETIME NULL) records when the position last changed. FR-80 needs it to tell whether a progress update moved the vessel farther than its speed allows in the elapsed time. It is NULL until the first position change.

## alert_rules

| Key | Column | Type |
|---|---|---|
| PK | rule_id | INT AUTO_INCREMENT |
| FK | updated_by | INT NOT NULL |
| UK | alert_type | ENUM NOT NULL |
|  | threshold_value | DECIMAL(10,2) NULL |
|  | enabled | BOOLEAN NOT NULL |
|  | severity | ENUM NOT NULL |

## alerts

| Key | Column | Type |
|---|---|---|
| PK | alert_id | INT AUTO_INCREMENT |
| FK | vessel_id | INT NOT NULL |
| FK | voyage_id | INT NULL |
| FK | restricted_area_id | INT NULL |
| FK | handled_by | INT NULL |
|  | alert_type | ENUM NOT NULL |
|  | severity | ENUM NOT NULL |
|  | message | VARCHAR(255) NOT NULL |
|  | status | ENUM NOT NULL |
|  | created_at | DATETIME NOT NULL |
|  | handled_at | DATETIME NULL |
|  | resolution_note | VARCHAR(255) NULL |
|  | version | INT NOT NULL |

## assistance_requests

| Key | Column | Type |
|---|---|---|
| PK | request_id | INT AUTO_INCREMENT |
| FK | incident_id | INT NULL |
| FK | vessel_id | INT NOT NULL |
| FK | requested_by | INT NOT NULL |
| FK | assigned_to | INT NULL |
|  | assistance_type | ENUM NOT NULL |
|  | status | ENUM NOT NULL |
|  | created_at | DATETIME NOT NULL |
|  | closed_at | DATETIME NULL |
|  | response_text | TEXT NULL |
|  | version | INT NOT NULL |

## audit_log

| Key | Column | Type |
|---|---|---|
| PK | audit_id | INT AUTO_INCREMENT |
| FK | user_id | INT NOT NULL |
|  | entity_type | ENUM NOT NULL |
|  | entity_id | INT NOT NULL |
|  | action | VARCHAR(40) NOT NULL |
|  | old_value | VARCHAR(60) NULL |
|  | new_value | VARCHAR(60) NULL |
|  | logged_at | DATETIME NOT NULL |

## chat_messages

| Key | Column | Type |
|---|---|---|
| PK | message_id | INT AUTO_INCREMENT |
| FK | vessel_id | INT NOT NULL |
| FK | sender_id | INT NOT NULL |
|  | body | TEXT NOT NULL |
|  | sent_at | DATETIME NOT NULL |
| FK | incident_id | INT NULL |
| FK | request_id | INT NULL |

## incidents

| Key | Column | Type |
|---|---|---|
| PK | incident_id | INT AUTO_INCREMENT |
| FK | vessel_id | INT NOT NULL |
| FK | voyage_id | INT NULL |
| FK | reported_by | INT NOT NULL |
|  | incident_type | ENUM NOT NULL |
|  | description | TEXT NOT NULL |
|  | lat | DECIMAL(9,6) NOT NULL |
|  | lng | DECIMAL(9,6) NOT NULL |
|  | status | ENUM NOT NULL |
|  | reported_at | DATETIME NOT NULL |
|  | resolved_at | DATETIME NULL |
|  | severity | ENUM NOT NULL |
|  | response_text | TEXT NULL |
|  | version | INT NOT NULL |

## navigable_area

| Key | Column | Type |
|---|---|---|
| PK | area_id | INT AUTO_INCREMENT |
|  | name | VARCHAR(100) NOT NULL |
|  | polygon_wkt | LONGTEXT NOT NULL |
|  | updated_at | DATETIME NOT NULL |
|  | version | INT NOT NULL |

## ports

| Key | Column | Type |
|---|---|---|
| PK | port_id | INT AUTO_INCREMENT |
| UK | code | VARCHAR(20) NOT NULL |
| UK | name | VARCHAR(80) NOT NULL |
|  | country | VARCHAR(60) NULL |
|  | lat | DECIMAL(9,6) NOT NULL |
|  | lng | DECIMAL(9,6) NOT NULL |
|  | active | BOOLEAN NOT NULL |

## reports

| Key | Column | Type |
|---|---|---|
| PK | report_id | INT AUTO_INCREMENT |
| FK | generated_by | INT NOT NULL |
|  | report_type | VARCHAR(40) NOT NULL |
|  | parameters | VARCHAR(255) NULL |
|  | payload | LONGBLOB NOT NULL |
|  | generated_at | DATETIME NOT NULL |

## restricted_area_points

| Key | Column | Type |
|---|---|---|
| PK | point_id | INT AUTO_INCREMENT |
| FK | restricted_area_id | INT NOT NULL |
|  | seq | INT NOT NULL |
|  | lat | DECIMAL(9,6) NOT NULL |
|  | lng | DECIMAL(9,6) NOT NULL |

## restricted_areas

| Key | Column | Type |
|---|---|---|
| PK | restricted_area_id | INT AUTO_INCREMENT |
| FK | created_by | INT NOT NULL |
| UK | name | VARCHAR(100) NOT NULL |
|  | description | VARCHAR(255) NULL |
|  | active | BOOLEAN NOT NULL |
|  | created_at | DATETIME NOT NULL |
|  | updated_at | DATETIME NOT NULL |
|  | risk_level | ENUM NOT NULL |
|  | version | INT NOT NULL |

## route_waypoints

| Key | Column | Type |
|---|---|---|
| PK | waypoint_id | INT AUTO_INCREMENT |
| FK | voyage_id | INT NOT NULL |
|  | seq | INT NOT NULL |
|  | lat | DECIMAL(9,6) NOT NULL |
|  | lng | DECIMAL(9,6) NOT NULL |
|  | is_exit_leg | BOOLEAN NOT NULL |

## settings_snapshots

| Key | Column | Type |
|---|---|---|
| PK | snapshot_id | INT AUTO_INCREMENT |
| FK | created_by | INT NOT NULL |
|  | name | VARCHAR(100) NOT NULL |
|  | payload | LONGBLOB NOT NULL |
|  | created_at | DATETIME NOT NULL |

## system_settings

| Key | Column | Type |
|---|---|---|
| PK | setting_id | INT AUTO_INCREMENT |
| FK | updated_by | INT NOT NULL |
| UK | setting_key | VARCHAR(60) NOT NULL |
|  | setting_value | VARCHAR(255) NOT NULL |
|  | updated_at | DATETIME NOT NULL |

## users

| Key | Column | Type |
|---|---|---|
| PK | user_id | INT AUTO_INCREMENT |
| UK | username | VARCHAR(50) NOT NULL |
|  | password_hash | VARCHAR(255) NOT NULL |
|  | full_name | VARCHAR(100) NOT NULL |
|  | role | ENUM NOT NULL |
|  | active | BOOLEAN NOT NULL |
|  | created_at | DATETIME NOT NULL |
|  | failed_attempts | INT NOT NULL |
|  | locked_until | DATETIME NULL |
|  | last_seen_at | DATETIME NULL |
|  | version | INT NOT NULL |

`last_seen_at` (migration M005, FR-82): the last moment a Dispatcher's window was open (set at login, every 30 s by the reminder heartbeat and at logout). It is not mapped by Hibernate and not versioned; only `JdbcPresenceRepository` reads and writes it.

## vessels

| Key | Column | Type |
|---|---|---|
| PK | vessel_id | INT AUTO_INCREMENT |
| FK | operator_id | INT NULL |
| UK | code | VARCHAR(20) NOT NULL |
| UK | name | VARCHAR(80) NOT NULL |
|  | cargo_type | VARCHAR(40) NOT NULL |
|  | fuel_capacity_t | DECIMAL(10,2) NULL |
|  | fuel_current_t | DECIMAL(10,2) NOT NULL |
|  | fuel_burn_t_per_nm | DECIMAL(8,4) NULL |
|  | speed_knots | DECIMAL(5,2) NOT NULL |
|  | current_lat | DECIMAL(9,6) NOT NULL |
|  | current_lng | DECIMAL(9,6) NOT NULL |
|  | status | ENUM NOT NULL |
|  | heading_deg | DECIMAL(5,2) NOT NULL |
|  | position_updated_at | DATETIME NULL |
|  | version | INT NOT NULL |

## voyage_events

| Key | Column | Type |
|---|---|---|
| PK | event_id | INT AUTO_INCREMENT |
| FK | voyage_id | INT NOT NULL |
| FK | performed_by | INT NOT NULL |
|  | event_type | ENUM NOT NULL |
|  | note | VARCHAR(255) NULL |
|  | event_time | DATETIME NOT NULL |

## voyages

| Key | Column | Type |
|---|---|---|
| PK | voyage_id | INT AUTO_INCREMENT |
| FK | vessel_id | INT NOT NULL |
| FK | origin_port_id | INT NULL |
| FK | destination_port_id | INT NOT NULL |
| FK | planned_by | INT NOT NULL |
|  | status | ENUM NOT NULL |
|  | route_status | ENUM NOT NULL |
|  | departure_time | DATETIME NOT NULL |
|  | eta | DATETIME NULL |
|  | distance_nm | DECIMAL(10,2) NULL |
|  | est_fuel_t | DECIMAL(10,2) NULL |
|  | override_reason | VARCHAR(255) NULL |
|  | origin_lat | DECIMAL(9,6) NULL |
|  | origin_lng | DECIMAL(9,6) NULL |
|  | fuel_sufficient | BOOLEAN NULL |
|  | fuel_shortfall_t | DECIMAL(10,2) NULL |
|  | version | INT NOT NULL |

## ENUM values

- users.role: ADMINISTRATOR, DISPATCHER, VESSEL_OPERATOR
- vessels.status: IDLE, ON_VOYAGE, HELD, UNDER_ASSISTANCE, RETIRED, POSITION_INVALID
- voyages.status: PLANNED, IN_TRANSIT, HELD, DIVERTED, COMPLETED, CANCELLED
- voyages.route_status: ROUTED, NO_ROUTE, OVERRIDDEN
- alerts / alert_rules.alert_type: NO_ROUTE, RESTRICTED_AREA_CONFLICT, LOW_FUEL, APPROACHING_RESTRICTED_AREA, VESSEL_IN_RESTRICTED_AREA, INCIDENT, HELP_REQUEST, HELP_REQUEST_REMINDER
- severity: INFORMATION, WARNING, CRITICAL
- alerts.status: OPEN, ACKNOWLEDGED, RESOLVED
- incidents.status / assistance_requests.status: OPEN, ACKNOWLEDGED, IN_PROGRESS, RESOLVED
- incidents.severity: LOW, MEDIUM, HIGH, CRITICAL
- incidents.incident_type: MECHANICAL, MEDICAL, COLLISION_RISK, SECURITY, OTHER
- assistance_type: TOWING, MEDICAL, FUEL_SUPPLY, ESCORT, OTHER
- restricted_areas.risk_level: LOW, MEDIUM, HIGH
- voyage_events.event_type: CREATED, STARTED, HELD, DIVERTED, OVERRIDDEN, RECALCULATED, EXIT_ROUTE, COMPLETED, CANCELLED
- audit_log.entity_type: USER, ALERT, INCIDENT, ASSISTANCE_REQUEST, VOYAGE, RESTRICTED_AREA, SETTINGS_SNAPSHOT, PORT (`PORT` since M004)
