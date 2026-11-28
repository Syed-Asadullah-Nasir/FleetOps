# Database Migrations

Every change to the tables after the Phase 1 schema, as the `ALTER TABLE` statements to run on an existing database. A new database needs none of them: `src/main/resources/db/schema.sql` always contains the current schema.

**Rule:** a table change updates `schema.sql`, `docs/DATABASE_SCHEMA.md` and this file in the same branch, and the `ALTER TABLE` statements are handed to the user, who runs them on the local database. Claude Code does not run them.

**Baseline:** the schema of row 2 (`feature/database-schema`, PR #4), generated from `docs/diagrams/FleetOps_ERD.drawio`.

| # | Row | Change | Commit | Local database |
|---|---|---|---|---|
| M001 | 6 (`feature/fleet-data-import`, PR #8) | Vessel and port codes; unknown fuel values and country allowed | `ebd63dc` | Applied (confirmed by the user on 2026-11-15) |
| M002 | 13 (`feature/simulation-clock`, PR #15) | Time of the last position change | `def4fdd` | Applied (confirmed by the user on 2026-11-15 with `DESCRIBE vessels`) |
| M003 | 15 (`feature/audit-log`) | Audit entity type `SETTINGS_SNAPSHOT` | `41f8060` | Applied (confirmed by the user on 2026-11-16 with `SHOW COLUMNS FROM audit_log`) |
| M004 | `feature/admin-ports-passwords-recalc`, PR #26 (approved extension "Edit ports") | Audit entity type `PORT` | `809b257` | Applied (confirmed by the user on 2026-11-27 with `SHOW COLUMNS FROM audit_log`) |

## M001: vessel and port codes, nullable unknown values (row 6)

The fleet file identifies ports and vessels by IDs such as `KWT-1` and `MV-1` (FR-07, FR-86), and it gives no tank capacity, burn rate or country, so these became nullable. A NULL burn rate means the vessel uses the system default (FR-33).

```sql
ALTER TABLE vessels ADD COLUMN code VARCHAR(20) NOT NULL AFTER operator_id;
ALTER TABLE vessels ADD CONSTRAINT uk_vessels_code UNIQUE (code);
ALTER TABLE vessels MODIFY COLUMN fuel_capacity_t DECIMAL(10,2) NULL;
ALTER TABLE vessels MODIFY COLUMN fuel_burn_t_per_nm DECIMAL(8,4) NULL;

ALTER TABLE ports ADD COLUMN code VARCHAR(20) NOT NULL AFTER port_id;
ALTER TABLE ports ADD CONSTRAINT uk_ports_code UNIQUE (code);
ALTER TABLE ports MODIFY COLUMN country VARCHAR(60) NULL;
```

The two `NOT NULL` code columns can only be added this way while `vessels` and `ports` are empty, as the local database was when the statements were run. A table that already holds rows needs the column added as `NULL`, a code filled in for every row, and then `MODIFY COLUMN code VARCHAR(20) NOT NULL` before the unique constraint.

**Status:** applied on the local database. During row 6 the tables were still empty, so they were dropped and re-created from the new `schema.sql` (with the user's approval) instead of running the statements above; the result is the same. The user confirmed on 2026-11-15 that `vessels` has `code`, `fuel_capacity_t` and `fuel_burn_t_per_nm` and `ports` has `code` and `country` as above.

## M002: time of the last position change (row 13)

FR-80 compares a progress update with the time of the vessel's previous position. The column is NULL until the position changes for the first time.

```sql
ALTER TABLE vessels ADD COLUMN position_updated_at DATETIME NULL AFTER heading_deg;
```

**Status:** applied on the local database. The user ran the statement and confirmed the column with `DESCRIBE vessels` on 2026-11-15.

## M003: audit entity type for settings snapshots (row 15)

A snapshot restore is written to the audit log (NFR-13 and the row 14 follow-up). The restore needs its own kind of record, so `SETTINGS_SNAPSHOT` is added to the `audit_log.entity_type` ENUM. `entity_id` is the snapshot id; a restore from an exported file has no stored snapshot and uses 0. The statement lists every existing value in the same order and adds the new one at the end, so existing rows stay valid.

```sql
ALTER TABLE audit_log MODIFY COLUMN entity_type
    ENUM('USER', 'ALERT', 'INCIDENT', 'ASSISTANCE_REQUEST', 'VOYAGE', 'RESTRICTED_AREA', 'SETTINGS_SNAPSHOT') NOT NULL;
```

Check it with `SHOW COLUMNS FROM audit_log LIKE 'entity_type';`: the type must list all seven values.

**Status:** applied on the local database. The user ran the statement in Workbench and confirmed on 2026-11-16 that `SHOW COLUMNS FROM audit_log LIKE 'entity_type';` lists all seven values. Claude Code did not run it.

## M004: audit entity type for ports (approved extension "Edit ports")

The Administrator can now edit a port's name, country and location (`PortService.updatePort`), and every edit is written to the audit log (NFR-13). A port needs its own kind of record, so `PORT` is added to the `audit_log.entity_type` ENUM; `entity_id` is the port id. As in M003 the statement lists every existing value in the same order and adds the new one at the end, so existing rows stay valid.

```sql
ALTER TABLE audit_log MODIFY COLUMN entity_type
    ENUM('USER', 'ALERT', 'INCIDENT', 'ASSISTANCE_REQUEST', 'VOYAGE', 'RESTRICTED_AREA', 'SETTINGS_SNAPSHOT', 'PORT') NOT NULL;
```

Check it with `SHOW COLUMNS FROM audit_log LIKE 'entity_type';`: the type must list all eight values. Without it, saving a port edit fails with a database error and nothing is changed (the edit and its audit entry are one transaction).

**Status:** applied on the local database (confirmed by the user on 2026-11-27: `SHOW COLUMNS FROM audit_log LIKE 'entity_type'` lists all eight values). Claude Code did not run it; the user did.

## M005: when a Dispatcher was last present (FR-82)

FR-82 says help requests created while no Dispatcher is logged in are highlighted at the next Dispatcher login. Until now the notice counted every help request that was still Open, because nothing recorded when a Dispatcher was last there. The column `users.last_seen_at` records it: set at a Dispatcher's login, refreshed every 30 seconds by the reminder heartbeat while the Dispatcher is logged in, and set again at logout. At the next Dispatcher login the notice counts the Open help requests created after the latest `last_seen_at` of any Dispatcher.

```sql
ALTER TABLE users ADD COLUMN last_seen_at DATETIME NULL AFTER locked_until;
```

Check it with `SHOW COLUMNS FROM users LIKE 'last_seen_at';`. Existing rows get `NULL`, which means "never seen", so the first Dispatcher login after the migration still lists every open request. Without the column the program keeps working: the presence calls fail, a warning goes to the log and the notice falls back to counting every open help request (the old reading).

**Status:** applied on the local database (confirmed by the user on 2026-11-28: `SHOW COLUMNS FROM users LIKE 'last_seen_at'` lists a nullable `datetime`; every migration M001-M005 is now applied there). Claude Code did not run it; the user did.
