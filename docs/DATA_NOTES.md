# Notes on the TA's `fleet.json`

Put the file at `data/fleet.json` (tracked; it is small and course-provided). Never edit it. Fixes go in an adjusted copy (FR-15).

- Coordinates are `[lat, lng]`, not GeoJSON `[lng, lat]`. Do not swap them.
- Contents: 10 ports (Oman only), 15 vessels, one navigable-water polygon.
- The polygon has a **self-crossing near Hormuz (about 26.44 N, 56.45 E)** and a **degenerate spike at (22.0, 60.0)**. FR-13 requires import to detect these. Provide a clean adjusted copy `data/fleet_adjusted.json` and a repair helper or a clear error message.
- No fuel burn rate is given for vessels. Use the global default burn rate from system settings (FR-33), with an optional per-vessel override.
- MV-7 Gharial carries 750 t of fuel (useful for a fuel test).
- The TA said: only Oman's ports are covered; "no route available" is the expected result when a restricted zone blocks the strait; the polygon boundary may be adjusted in a copy so every port is covered.
- Every port and vessel position must lie inside the navigable water within a small tolerance (FR-14). Positions that do not are marked `POSITION_INVALID` and excluded from planning until fixed (FR-71).
