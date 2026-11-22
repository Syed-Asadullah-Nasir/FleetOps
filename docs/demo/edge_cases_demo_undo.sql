-- Undoes docs/demo/edge_cases_demo.sql: gives MV-15 Orca, MV-13 Mirage and MV-6 Falcon back the values of the TA's
-- adjusted fleet file (position, heading, fuel, status IDLE).
-- First cancel any voyage you planned for these three vessels during the demo (Dispatcher > Voyages > select >
-- Cancel voyage); a vessel with an unfinished voyage is left as it is, so its voyage and status stay consistent.
-- Close every FleetOps window (or log out) before running it. Nothing else is touched.
-- MySQL Workbench in safe-update mode may refuse the updates (error 1175); run SET SQL_SAFE_UPDATES = 0; first.

UPDATE vessels
SET current_lat = 26.340000, current_lng = 55.910000, heading_deg = 215, fuel_current_t = 7100.00, status = 'IDLE',
    position_updated_at = NOW(), version = version + 1
WHERE code = 'MV-15'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

UPDATE vessels
SET fuel_current_t = 5900.00, status = 'IDLE', version = version + 1
WHERE code = 'MV-13'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

UPDATE vessels
SET fuel_current_t = 4100.00, status = 'IDLE', version = version + 1
WHERE code = 'MV-6'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

-- Check: Orca 26.34 / 55.91 with 7100 t, Mirage 5900 t, Falcon 4100 t, all IDLE.
SELECT code, name, current_lat, current_lng, fuel_current_t, status FROM vessels WHERE code IN ('MV-6', 'MV-13', 'MV-15');
