-- Adds ten demo vessels at Bandar Abbas; undo with port_cluster_demo_undo.sql.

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
