-- Demo data for the edge cases of SRS 2.11 and 2.12 (row 21, docs/TEST_PLAN.md section 5).
-- Run it in MySQL Workbench on the fleetops database AFTER the adjusted fleet file was imported (Administrator >
-- Data Import), with every FleetOps window closed or at the login screen.
-- It only UPDATES three vessels of the TA's fleet, and only if they have no unfinished voyage; nothing is inserted or
-- deleted, and no other row is touched.
-- Undo: docs/demo/edge_cases_demo_undo.sql (or Administrator > Data Import with "Update records whose ID already
-- exists", which restores the values of the file, FR-86).
--
-- What you get:
--   MV-15 Orca     position on land (28.0 N, 54.0 E), status POSITION_INVALID   -> FR-71: shown on the Fleet tab as
--                  an invalid position, cannot be planned, the clock never moves it; the Administrator corrects it
--   MV-13 Mirage   0 t fuel on board                                             -> FR-77: planning is refused with
--                  a clear message; the map shows it low on fuel
--   MV-6 Falcon    30 t fuel on board (burns about 0.5 t per NM)                 -> FR-35, FR-78, FR-79: a voyage is
--                  planned with a fuel shortfall, the divert list marks far ports "needs override", and at clock
--                  speed 3600 the vessel runs dry within a few beats: critical alert, vessel stopped, voyage Held

UPDATE vessels
SET current_lat = 28.000000, current_lng = 54.000000, status = 'POSITION_INVALID',
    position_updated_at = NOW(), version = version + 1
WHERE code = 'MV-15'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

UPDATE vessels
SET fuel_current_t = 0.00, version = version + 1
WHERE code = 'MV-13'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

UPDATE vessels
SET fuel_current_t = 30.00, version = version + 1
WHERE code = 'MV-6'
  AND NOT EXISTS (SELECT 1 FROM voyages v WHERE v.vessel_id = vessels.vessel_id
                  AND v.status NOT IN ('COMPLETED', 'CANCELLED'));

-- Check: three rows, with the values above.
SELECT code, name, current_lat, current_lng, fuel_current_t, status FROM vessels WHERE code IN ('MV-6', 'MV-13', 'MV-15');
