-- Edge-case demo (MV-15 on land, MV-13 no fuel, MV-6 low fuel); import the fleet first.
-- Undo with edge_cases_demo_undo.sql.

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
