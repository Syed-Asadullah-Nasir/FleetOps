-- Removes the demo vessels added by docs/demo/port_cluster_demo.sql (codes DEMO-01 .. DEMO-10).
-- Safe as long as you did not plan voyages for them or add alerts; if you did, delete those rows first.

DELETE FROM vessels WHERE code LIKE 'DEMO-%';
