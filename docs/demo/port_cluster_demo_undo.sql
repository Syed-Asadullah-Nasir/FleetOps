-- Removes the vessels DEMO-01 to DEMO-10; delete their voyages and alerts first.

DELETE FROM vessels WHERE code LIKE 'DEMO-%';
