-- FleetOps database schema (MySQL 8).
-- Written from docs/DATABASE_SCHEMA.md, which is generated from docs/diagrams/FleetOps_ERD.drawio.
-- Run once on an empty database:
--   mysql -u <user> -p fleetops < src/main/resources/db/schema.sql
--
-- ON DELETE rules:
--   * alerts.restricted_area_id is SET NULL, so deleting a restricted area keeps its alerts in the history (FR-20).
--   * restricted_area_points, route_waypoints and voyage_events CASCADE, because they are part of their parent row.
--   * Every other foreign key is RESTRICT: users are deactivated and voyages are cancelled, not deleted.
-- Tables with a version column use optimistic locking (FR-83).

CREATE TABLE users (
    user_id         INT AUTO_INCREMENT,
    username        VARCHAR(50)  NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(100) NOT NULL,
    role            ENUM('ADMINISTRATOR', 'DISPATCHER', 'VESSEL_OPERATOR') NOT NULL,
    active          BOOLEAN      NOT NULL,
    created_at      DATETIME     NOT NULL,
    failed_attempts INT          NOT NULL,
    locked_until    DATETIME     NULL,
    last_seen_at    DATETIME     NULL,
    version         INT          NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (user_id),
    CONSTRAINT uk_users_username UNIQUE (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE vessels (
    vessel_id          INT AUTO_INCREMENT,
    operator_id        INT           NULL,
    code               VARCHAR(20)   NOT NULL,
    name               VARCHAR(80)   NOT NULL,
    cargo_type         VARCHAR(40)   NOT NULL,
    fuel_capacity_t    DECIMAL(10,2) NULL,
    fuel_current_t     DECIMAL(10,2) NOT NULL,
    fuel_burn_t_per_nm DECIMAL(8,4)  NULL,
    speed_knots        DECIMAL(5,2)  NOT NULL,
    current_lat        DECIMAL(9,6)  NOT NULL,
    current_lng        DECIMAL(9,6)  NOT NULL,
    status             ENUM('IDLE', 'ON_VOYAGE', 'HELD', 'UNDER_ASSISTANCE', 'RETIRED', 'POSITION_INVALID') NOT NULL,
    heading_deg        DECIMAL(5,2)  NOT NULL,
    position_updated_at DATETIME     NULL,
    version            INT           NOT NULL,
    CONSTRAINT pk_vessels PRIMARY KEY (vessel_id),
    CONSTRAINT uk_vessels_code UNIQUE (code),
    CONSTRAINT uk_vessels_name UNIQUE (name),
    CONSTRAINT fk_vessels_operator FOREIGN KEY (operator_id) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE ports (
    port_id INT AUTO_INCREMENT,
    code    VARCHAR(20)  NOT NULL,
    name    VARCHAR(80)  NOT NULL,
    country VARCHAR(60)  NULL,
    lat     DECIMAL(9,6) NOT NULL,
    lng     DECIMAL(9,6) NOT NULL,
    active  BOOLEAN      NOT NULL,
    CONSTRAINT pk_ports PRIMARY KEY (port_id),
    CONSTRAINT uk_ports_code UNIQUE (code),
    CONSTRAINT uk_ports_name UNIQUE (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE navigable_area (
    area_id     INT AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    polygon_wkt LONGTEXT     NOT NULL,
    updated_at  DATETIME     NOT NULL,
    version     INT          NOT NULL,
    CONSTRAINT pk_navigable_area PRIMARY KEY (area_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE restricted_areas (
    restricted_area_id INT AUTO_INCREMENT,
    created_by         INT          NOT NULL,
    name               VARCHAR(100) NOT NULL,
    description        VARCHAR(255) NULL,
    active             BOOLEAN      NOT NULL,
    created_at         DATETIME     NOT NULL,
    updated_at         DATETIME     NOT NULL,
    risk_level         ENUM('LOW', 'MEDIUM', 'HIGH') NOT NULL,
    version            INT          NOT NULL,
    CONSTRAINT pk_restricted_areas PRIMARY KEY (restricted_area_id),
    CONSTRAINT uk_restricted_areas_name UNIQUE (name),
    CONSTRAINT fk_restricted_areas_created_by FOREIGN KEY (created_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE restricted_area_points (
    point_id           INT AUTO_INCREMENT,
    restricted_area_id INT          NOT NULL,
    seq                INT          NOT NULL,
    lat                DECIMAL(9,6) NOT NULL,
    lng                DECIMAL(9,6) NOT NULL,
    CONSTRAINT pk_restricted_area_points PRIMARY KEY (point_id),
    CONSTRAINT fk_restricted_area_points_area FOREIGN KEY (restricted_area_id)
        REFERENCES restricted_areas (restricted_area_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE voyages (
    voyage_id           INT AUTO_INCREMENT,
    vessel_id           INT           NOT NULL,
    origin_port_id      INT           NULL,
    destination_port_id INT           NOT NULL,
    planned_by          INT           NOT NULL,
    status              ENUM('PLANNED', 'IN_TRANSIT', 'HELD', 'DIVERTED', 'COMPLETED', 'CANCELLED') NOT NULL,
    route_status        ENUM('ROUTED', 'NO_ROUTE', 'OVERRIDDEN') NOT NULL,
    departure_time      DATETIME      NOT NULL,
    eta                 DATETIME      NULL,
    distance_nm         DECIMAL(10,2) NULL,
    est_fuel_t          DECIMAL(10,2) NULL,
    override_reason     VARCHAR(255)  NULL,
    origin_lat          DECIMAL(9,6)  NULL,
    origin_lng          DECIMAL(9,6)  NULL,
    fuel_sufficient     BOOLEAN       NULL,
    fuel_shortfall_t    DECIMAL(10,2) NULL,
    version             INT           NOT NULL,
    CONSTRAINT pk_voyages PRIMARY KEY (voyage_id),
    CONSTRAINT fk_voyages_vessel FOREIGN KEY (vessel_id) REFERENCES vessels (vessel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_voyages_origin_port FOREIGN KEY (origin_port_id) REFERENCES ports (port_id) ON DELETE RESTRICT,
    CONSTRAINT fk_voyages_destination_port FOREIGN KEY (destination_port_id) REFERENCES ports (port_id) ON DELETE RESTRICT,
    CONSTRAINT fk_voyages_planned_by FOREIGN KEY (planned_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE route_waypoints (
    waypoint_id INT AUTO_INCREMENT,
    voyage_id   INT          NOT NULL,
    seq         INT          NOT NULL,
    lat         DECIMAL(9,6) NOT NULL,
    lng         DECIMAL(9,6) NOT NULL,
    is_exit_leg BOOLEAN      NOT NULL,
    CONSTRAINT pk_route_waypoints PRIMARY KEY (waypoint_id),
    CONSTRAINT fk_route_waypoints_voyage FOREIGN KEY (voyage_id) REFERENCES voyages (voyage_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE voyage_events (
    event_id     INT AUTO_INCREMENT,
    voyage_id    INT          NOT NULL,
    performed_by INT          NOT NULL,
    event_type   ENUM('CREATED', 'STARTED', 'HELD', 'DIVERTED', 'OVERRIDDEN', 'RECALCULATED', 'EXIT_ROUTE',
                      'COMPLETED', 'CANCELLED') NOT NULL,
    note         VARCHAR(255) NULL,
    event_time   DATETIME     NOT NULL,
    CONSTRAINT pk_voyage_events PRIMARY KEY (event_id),
    CONSTRAINT fk_voyage_events_voyage FOREIGN KEY (voyage_id) REFERENCES voyages (voyage_id) ON DELETE CASCADE,
    CONSTRAINT fk_voyage_events_performed_by FOREIGN KEY (performed_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE alerts (
    alert_id           INT AUTO_INCREMENT,
    vessel_id          INT          NOT NULL,
    voyage_id          INT          NULL,
    restricted_area_id INT          NULL,
    handled_by         INT          NULL,
    alert_type         ENUM('NO_ROUTE', 'RESTRICTED_AREA_CONFLICT', 'LOW_FUEL', 'APPROACHING_RESTRICTED_AREA',
                            'VESSEL_IN_RESTRICTED_AREA', 'INCIDENT', 'HELP_REQUEST', 'HELP_REQUEST_REMINDER') NOT NULL,
    severity           ENUM('INFORMATION', 'WARNING', 'CRITICAL') NOT NULL,
    message            VARCHAR(255) NOT NULL,
    status             ENUM('OPEN', 'ACKNOWLEDGED', 'RESOLVED') NOT NULL,
    created_at         DATETIME     NOT NULL,
    handled_at         DATETIME     NULL,
    resolution_note    VARCHAR(255) NULL,
    version            INT          NOT NULL,
    CONSTRAINT pk_alerts PRIMARY KEY (alert_id),
    CONSTRAINT fk_alerts_vessel FOREIGN KEY (vessel_id) REFERENCES vessels (vessel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_alerts_voyage FOREIGN KEY (voyage_id) REFERENCES voyages (voyage_id) ON DELETE RESTRICT,
    CONSTRAINT fk_alerts_restricted_area FOREIGN KEY (restricted_area_id)
        REFERENCES restricted_areas (restricted_area_id) ON DELETE SET NULL,
    CONSTRAINT fk_alerts_handled_by FOREIGN KEY (handled_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE alert_rules (
    rule_id         INT AUTO_INCREMENT,
    updated_by      INT           NOT NULL,
    alert_type      ENUM('NO_ROUTE', 'RESTRICTED_AREA_CONFLICT', 'LOW_FUEL', 'APPROACHING_RESTRICTED_AREA',
                         'VESSEL_IN_RESTRICTED_AREA', 'INCIDENT', 'HELP_REQUEST', 'HELP_REQUEST_REMINDER') NOT NULL,
    threshold_value DECIMAL(10,2) NULL,
    enabled         BOOLEAN       NOT NULL,
    severity        ENUM('INFORMATION', 'WARNING', 'CRITICAL') NOT NULL,
    CONSTRAINT pk_alert_rules PRIMARY KEY (rule_id),
    CONSTRAINT uk_alert_rules_alert_type UNIQUE (alert_type),
    CONSTRAINT fk_alert_rules_updated_by FOREIGN KEY (updated_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE incidents (
    incident_id   INT AUTO_INCREMENT,
    vessel_id     INT          NOT NULL,
    voyage_id     INT          NULL,
    reported_by   INT          NOT NULL,
    incident_type ENUM('MECHANICAL', 'MEDICAL', 'COLLISION_RISK', 'SECURITY', 'OTHER') NOT NULL,
    description   TEXT         NOT NULL,
    lat           DECIMAL(9,6) NOT NULL,
    lng           DECIMAL(9,6) NOT NULL,
    status        ENUM('OPEN', 'ACKNOWLEDGED', 'IN_PROGRESS', 'RESOLVED') NOT NULL,
    reported_at   DATETIME     NOT NULL,
    resolved_at   DATETIME     NULL,
    severity      ENUM('LOW', 'MEDIUM', 'HIGH', 'CRITICAL') NOT NULL,
    response_text TEXT         NULL,
    version       INT          NOT NULL,
    CONSTRAINT pk_incidents PRIMARY KEY (incident_id),
    CONSTRAINT fk_incidents_vessel FOREIGN KEY (vessel_id) REFERENCES vessels (vessel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_incidents_voyage FOREIGN KEY (voyage_id) REFERENCES voyages (voyage_id) ON DELETE RESTRICT,
    CONSTRAINT fk_incidents_reported_by FOREIGN KEY (reported_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE assistance_requests (
    request_id      INT AUTO_INCREMENT,
    incident_id     INT      NULL,
    vessel_id       INT      NOT NULL,
    requested_by    INT      NOT NULL,
    assigned_to     INT      NULL,
    assistance_type ENUM('TOWING', 'MEDICAL', 'FUEL_SUPPLY', 'ESCORT', 'OTHER') NOT NULL,
    status          ENUM('OPEN', 'ACKNOWLEDGED', 'IN_PROGRESS', 'RESOLVED') NOT NULL,
    created_at      DATETIME NOT NULL,
    closed_at       DATETIME NULL,
    response_text   TEXT     NULL,
    version         INT      NOT NULL,
    CONSTRAINT pk_assistance_requests PRIMARY KEY (request_id),
    CONSTRAINT fk_assistance_requests_incident FOREIGN KEY (incident_id) REFERENCES incidents (incident_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assistance_requests_vessel FOREIGN KEY (vessel_id) REFERENCES vessels (vessel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assistance_requests_requested_by FOREIGN KEY (requested_by) REFERENCES users (user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_assistance_requests_assigned_to FOREIGN KEY (assigned_to) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE chat_messages (
    message_id  INT AUTO_INCREMENT,
    vessel_id   INT      NOT NULL,
    sender_id   INT      NOT NULL,
    body        TEXT     NOT NULL,
    sent_at     DATETIME NOT NULL,
    incident_id INT      NULL,
    request_id  INT      NULL,
    CONSTRAINT pk_chat_messages PRIMARY KEY (message_id),
    CONSTRAINT fk_chat_messages_vessel FOREIGN KEY (vessel_id) REFERENCES vessels (vessel_id) ON DELETE RESTRICT,
    CONSTRAINT fk_chat_messages_sender FOREIGN KEY (sender_id) REFERENCES users (user_id) ON DELETE RESTRICT,
    CONSTRAINT fk_chat_messages_incident FOREIGN KEY (incident_id) REFERENCES incidents (incident_id) ON DELETE RESTRICT,
    CONSTRAINT fk_chat_messages_request FOREIGN KEY (request_id) REFERENCES assistance_requests (request_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE system_settings (
    setting_id    INT AUTO_INCREMENT,
    updated_by    INT          NOT NULL,
    setting_key   VARCHAR(60)  NOT NULL,
    setting_value VARCHAR(255) NOT NULL,
    updated_at    DATETIME     NOT NULL,
    CONSTRAINT pk_system_settings PRIMARY KEY (setting_id),
    CONSTRAINT uk_system_settings_key UNIQUE (setting_key),
    CONSTRAINT fk_system_settings_updated_by FOREIGN KEY (updated_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE audit_log (
    audit_id    INT AUTO_INCREMENT,
    user_id     INT         NOT NULL,
    entity_type ENUM('USER', 'ALERT', 'INCIDENT', 'ASSISTANCE_REQUEST', 'VOYAGE', 'RESTRICTED_AREA', 'SETTINGS_SNAPSHOT', 'PORT') NOT NULL,
    entity_id   INT         NOT NULL,
    action      VARCHAR(40) NOT NULL,
    old_value   VARCHAR(60) NULL,
    new_value   VARCHAR(60) NULL,
    logged_at   DATETIME    NOT NULL,
    CONSTRAINT pk_audit_log PRIMARY KEY (audit_id),
    CONSTRAINT fk_audit_log_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE reports (
    report_id    INT AUTO_INCREMENT,
    generated_by INT          NOT NULL,
    report_type  VARCHAR(40)  NOT NULL,
    parameters   VARCHAR(255) NULL,
    payload      LONGBLOB     NOT NULL,
    generated_at DATETIME     NOT NULL,
    CONSTRAINT pk_reports PRIMARY KEY (report_id),
    CONSTRAINT fk_reports_generated_by FOREIGN KEY (generated_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE settings_snapshots (
    snapshot_id INT AUTO_INCREMENT,
    created_by  INT          NOT NULL,
    name        VARCHAR(100) NOT NULL,
    payload     LONGBLOB     NOT NULL,
    created_at  DATETIME     NOT NULL,
    CONSTRAINT pk_settings_snapshots PRIMARY KEY (snapshot_id),
    CONSTRAINT fk_settings_snapshots_created_by FOREIGN KEY (created_by) REFERENCES users (user_id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
