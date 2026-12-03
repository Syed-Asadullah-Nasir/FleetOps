-- Demo data for the Alerts and Incidents tabs; needs the sample fleet and a Dispatcher account.
-- Undo with dispatcher_alerts_demo_undo.sql.

SET @iris   = (SELECT vessel_id FROM vessels WHERE code = 'MV-9');
SET @dragon = (SELECT vessel_id FROM vessels WHERE code = 'MV-4');
SET @lotus  = (SELECT vessel_id FROM vessels WHERE code = 'MV-12');
SET @disp   = (SELECT user_id FROM users WHERE role = 'DISPATCHER' AND active = TRUE ORDER BY user_id LIMIT 1);

-- Demo operators are inactive and cannot log in.
INSERT INTO users (username, password_hash, full_name, role, active, created_at, failed_attempts, locked_until, version)
VALUES ('demo.op.iris',   'demo-no-login', 'Demo Operator Iris',   'VESSEL_OPERATOR', FALSE, NOW(), 0, NULL, 0),
       ('demo.op.dragon', 'demo-no-login', 'Demo Operator Dragon', 'VESSEL_OPERATOR', FALSE, NOW(), 0, NULL, 0),
       ('demo.op.lotus',  'demo-no-login', 'Demo Operator Lotus',  'VESSEL_OPERATOR', FALSE, NOW(), 0, NULL, 0);
SET @op_iris   = (SELECT user_id FROM users WHERE username = 'demo.op.iris');
SET @op_dragon = (SELECT user_id FROM users WHERE username = 'demo.op.dragon');
SET @op_lotus  = (SELECT user_id FROM users WHERE username = 'demo.op.lotus');

-- MV-9 Iris: open incident and an open towing request linked to it
INSERT INTO incidents (vessel_id, voyage_id, reported_by, incident_type, description, lat, lng, status, reported_at,
                       resolved_at, severity, response_text, version)
SELECT @iris, NULL, @op_iris, 'MECHANICAL', 'Main engine overheating; speed reduced to 6 knots.', current_lat, current_lng,
       'OPEN', NOW() - INTERVAL 50 MINUTE, NULL, 'HIGH', NULL, 0
FROM vessels WHERE vessel_id = @iris;
SET @inc_iris = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@iris, NULL, NULL, NULL, 'INCIDENT', 'WARNING', CONCAT('Incident #', @inc_iris, ' from Iris (MECHANICAL, HIGH)'),
        'OPEN', NOW() - INTERVAL 50 MINUTE, NULL, NULL, 0);

INSERT INTO assistance_requests (incident_id, vessel_id, requested_by, assigned_to, assistance_type, status, created_at,
                                 closed_at, response_text, version)
VALUES (@inc_iris, @iris, @op_iris, NULL, 'TOWING', 'OPEN', NOW() - INTERVAL 40 MINUTE, NULL, NULL, 0);
SET @req_iris = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@iris, NULL, NULL, NULL, 'HELP_REQUEST', 'WARNING', CONCAT('Help request #', @req_iris, ' from Iris (TOWING)'),
        'OPEN', NOW() - INTERVAL 40 MINUTE, NULL, NULL, 0);

INSERT INTO chat_messages (vessel_id, sender_id, body, sent_at, incident_id, request_id)
VALUES (@iris, @op_iris, 'Engineer is checking the cooling pump.', NOW() - INTERVAL 48 MINUTE, @inc_iris, NULL),
       (@iris, @op_iris, 'Temperature is still rising. We need a tug, please.', NOW() - INTERVAL 39 MINUTE, NULL, @req_iris),
       (@iris, @op_iris, 'Holding position 2 NM off the traffic lane.', NOW() - INTERVAL 30 MINUTE, NULL, @req_iris);

-- MV-4 Dragon: acknowledged medical incident, help request in progress and assigned
INSERT INTO incidents (vessel_id, voyage_id, reported_by, incident_type, description, lat, lng, status, reported_at,
                       resolved_at, severity, response_text, version)
SELECT @dragon, NULL, @op_dragon, 'MEDICAL', 'Crew member with a deep cut on the hand; bleeding stopped.', current_lat,
       current_lng, 'ACKNOWLEDGED', NOW() - INTERVAL 180 MINUTE, NULL, 'MEDIUM',
       'Doctor on call advises rest and a clean dressing every 4 hours.', 1
FROM vessels WHERE vessel_id = @dragon;
SET @inc_dragon = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@dragon, NULL, NULL, @disp, 'INCIDENT', 'WARNING', CONCAT('Incident #', @inc_dragon, ' from Dragon (MEDICAL, MEDIUM)'),
        'ACKNOWLEDGED', NOW() - INTERVAL 180 MINUTE, NOW() - INTERVAL 170 MINUTE, NULL, 1);

INSERT INTO assistance_requests (incident_id, vessel_id, requested_by, assigned_to, assistance_type, status, created_at,
                                 closed_at, response_text, version)
VALUES (@inc_dragon, @dragon, @op_dragon, @disp, 'MEDICAL', 'IN_PROGRESS', NOW() - INTERVAL 170 MINUTE, NULL,
        'Medical launch from Doha will meet you at 16:00.', 3);
SET @req_dragon = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@dragon, NULL, NULL, @disp, 'HELP_REQUEST', 'WARNING', CONCAT('Help request #', @req_dragon, ' from Dragon (MEDICAL)'),
        'ACKNOWLEDGED', NOW() - INTERVAL 170 MINUTE, NOW() - INTERVAL 160 MINUTE, NULL, 1);

INSERT INTO chat_messages (vessel_id, sender_id, body, sent_at, incident_id, request_id)
VALUES (@dragon, @disp, 'The launch leaves Doha at 15:00. Please keep VHF channel 16 open.', NOW() - INTERVAL 150 MINUTE,
        NULL, @req_dragon),
       (@dragon, @op_dragon, 'Understood, we will slow down to meet it.', NOW() - INTERVAL 145 MINUTE, NULL, @req_dragon);

-- MV-12 Lotus: resolved security incident (history) and a fresh escort request
INSERT INTO incidents (vessel_id, voyage_id, reported_by, incident_type, description, lat, lng, status, reported_at,
                       resolved_at, severity, response_text, version)
SELECT @lotus, NULL, @op_lotus, 'SECURITY', 'Unidentified fast boat approached to 1 NM, then turned away.', current_lat,
       current_lng, 'RESOLVED', NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 20 HOUR, 'CRITICAL',
       'Coast guard informed; patrol in the area until tomorrow.', 2
FROM vessels WHERE vessel_id = @lotus;
SET @inc_lotus = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@lotus, NULL, NULL, @disp, 'INCIDENT', 'WARNING', CONCAT('Incident #', @inc_lotus, ' from Lotus (SECURITY, CRITICAL)'),
        'RESOLVED', NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 20 HOUR, 'auto-resolved', 2);

INSERT INTO assistance_requests (incident_id, vessel_id, requested_by, assigned_to, assistance_type, status, created_at,
                                 closed_at, response_text, version)
VALUES (NULL, @lotus, @op_lotus, NULL, 'ESCORT', 'OPEN', NOW() - INTERVAL 5 MINUTE, NULL, NULL, 0);
SET @req_lotus = LAST_INSERT_ID();
INSERT INTO alerts (vessel_id, voyage_id, restricted_area_id, handled_by, alert_type, severity, message, status,
                    created_at, handled_at, resolution_note, version)
VALUES (@lotus, NULL, NULL, NULL, 'HELP_REQUEST', 'WARNING', CONCAT('Help request #', @req_lotus, ' from Lotus (ESCORT)'),
        'OPEN', NOW() - INTERVAL 5 MINUTE, NULL, NULL, 0);
