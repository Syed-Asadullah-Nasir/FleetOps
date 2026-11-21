-- Removes what docs/demo/dispatcher_alerts_demo.sql added: the demo operators (demo.op.iris, demo.op.dragon,
-- demo.op.lotus), their incidents and help requests, all chat messages about those records or sent by the demo
-- operators, the alerts of those records (including reminders the application raised for them) and the audit
-- entries written while you tested them. Nothing else is touched.
-- MySQL Workbench in safe-update mode may refuse the deletes (error 1175); run SET SQL_SAFE_UPDATES = 0; first.

SET @ops = (SELECT GROUP_CONCAT(user_id) FROM users WHERE username IN ('demo.op.iris', 'demo.op.dragon', 'demo.op.lotus'));

CREATE TEMPORARY TABLE demo_incidents AS
    SELECT incident_id, vessel_id FROM incidents WHERE FIND_IN_SET(reported_by, @ops);
CREATE TEMPORARY TABLE demo_requests AS
    SELECT request_id, vessel_id FROM assistance_requests WHERE FIND_IN_SET(requested_by, @ops);
CREATE TEMPORARY TABLE demo_alerts AS
    SELECT a.alert_id FROM alerts a
    JOIN demo_incidents i ON a.vessel_id = i.vessel_id AND a.alert_type = 'INCIDENT'
                         AND a.message LIKE CONCAT('Incident #', i.incident_id, ' %')
    UNION
    SELECT a.alert_id FROM alerts a
    JOIN demo_requests r ON a.vessel_id = r.vessel_id AND a.alert_type IN ('HELP_REQUEST', 'HELP_REQUEST_REMINDER')
                        AND a.message LIKE CONCAT('Help request #', r.request_id, ' %');

DELETE FROM chat_messages
WHERE FIND_IN_SET(sender_id, @ops)
   OR incident_id IN (SELECT incident_id FROM demo_incidents)
   OR request_id IN (SELECT request_id FROM demo_requests);

DELETE FROM audit_log
WHERE (entity_type = 'INCIDENT' AND entity_id IN (SELECT incident_id FROM demo_incidents))
   OR (entity_type = 'ASSISTANCE_REQUEST' AND entity_id IN (SELECT request_id FROM demo_requests))
   OR (entity_type = 'ALERT' AND entity_id IN (SELECT alert_id FROM demo_alerts));

DELETE FROM alerts WHERE alert_id IN (SELECT alert_id FROM demo_alerts);
DELETE FROM assistance_requests WHERE request_id IN (SELECT request_id FROM demo_requests);
DELETE FROM incidents WHERE incident_id IN (SELECT incident_id FROM demo_incidents);
DELETE FROM users WHERE FIND_IN_SET(user_id, @ops);

DROP TEMPORARY TABLE demo_incidents;
DROP TEMPORARY TABLE demo_requests;
DROP TEMPORARY TABLE demo_alerts;
