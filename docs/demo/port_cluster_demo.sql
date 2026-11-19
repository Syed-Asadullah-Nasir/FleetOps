-- Demo data for the port cluster display: ten extra vessels at Bandar Abbas.
-- Run it on a database that already has the sample fleet imported (it reads the port's position from `ports`).
-- It only INSERTS rows with the codes DEMO-01 .. DEMO-10; nothing existing is changed.
-- Undo: docs/demo/port_cluster_demo_undo.sql
--
-- What to look at on the Dispatcher map: Bandar Abbas shows six vessels on a ring and a "+4" chip; click the chip
-- for the list. DEMO-10 is the newest arrival, DEMO-01 the oldest. DEMO-03 and DEMO-07 have no fuel on board
-- (low fuel, orange); the others are normal (green).

INSERT INTO vessels (operator_id, code, name, cargo_type, fuel_capacity_t, fuel_current_t, fuel_burn_t_per_nm,
                     speed_knots, current_lat, current_lng, status, heading_deg, position_updated_at, version)
SELECT NULL, d.code, d.name, 'demo cargo', 10000, d.fuel, NULL, 12, p.lat, p.lng, 'IDLE', 0,
       NOW() - INTERVAL d.minutes_ago MINUTE, 0
FROM ports p
JOIN (
    SELECT 'DEMO-01' AS code, 'Demo Vessel 01' AS name, 5000 AS fuel, 100 AS minutes_ago
    UNION ALL SELECT 'DEMO-02', 'Demo Vessel 02', 5000, 90
    UNION ALL SELECT 'DEMO-03', 'Demo Vessel 03', 0, 80
    UNION ALL SELECT 'DEMO-04', 'Demo Vessel 04', 5000, 70
    UNION ALL SELECT 'DEMO-05', 'Demo Vessel 05', 5000, 60
    UNION ALL SELECT 'DEMO-06', 'Demo Vessel 06', 5000, 50
    UNION ALL SELECT 'DEMO-07', 'Demo Vessel 07', 0, 40
    UNION ALL SELECT 'DEMO-08', 'Demo Vessel 08', 5000, 30
    UNION ALL SELECT 'DEMO-09', 'Demo Vessel 09', 5000, 20
    UNION ALL SELECT 'DEMO-10', 'Demo Vessel 10', 5000, 10
) d
WHERE p.name = 'Bandar Abbas';
