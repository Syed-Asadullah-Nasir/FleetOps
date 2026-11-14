# Notes on the TA's `fleet.json`

Put the file at `data/fleet.json` (tracked; it is small and course-provided). Never edit it. Fixes go in an adjusted copy (FR-15).

- Coordinates are `[lat, lng]`, not GeoJSON `[lng, lat]`. Do not swap them.
- Contents: 10 ports around the Persian Gulf and the Gulf of Oman (in Kuwait, Iran, Saudi Arabia, Bahrain, Qatar, the UAE and Oman; the file gives no country), 15 vessels, one navigable-water polygon.
- The polygon has a **self-crossing near Hormuz (about 26.44 N, 56.45 E)** and a **degenerate spike at (22.0, 60.0)**. FR-13 requires import to detect these. Provide a clean adjusted copy `data/fleet_adjusted.json` and a repair helper or a clear error message.
- No fuel burn rate is given for vessels. Use the global default burn rate from system settings (FR-33), with an optional per-vessel override.
- MV-7 Gharial carries 750 t of fuel (useful for a fuel test).
- The TA said: only Oman's ports are covered; "no route available" is the expected result when a restricted zone blocks the strait; the polygon boundary may be adjusted in a copy so every port is covered.
- Every port and vessel position must lie inside the navigable water within a small tolerance (FR-14). Positions that do not are marked `POSITION_INVALID` and excluded from planning until fixed (FR-71).

## `data/fleet_adjusted.json`: what was changed and why

The adjusted copy was made from `fleet.json` by changing exactly two lines of `navigableWater`. Ports, vessels and every other byte are identical. `fleet.json` itself is unchanged (SHA-256 `0364093e22682bd21a3feafb1170e48c923a04ffe48172ca544799c1b8b4da37`), and `.gitattributes` keeps Git from converting the line endings of either file.

1. **Spike removed.** Point 13, `[22.00, 60.00]`, was deleted. Before, the boundary ran from (25.00, 60.00) south to (22.00, 60.00) and then back north to (22.50, 60.00) along the same meridian: a spike of zero width whose two edges lie on top of each other. Now it runs (25.00, 60.00) -> (22.50, 60.00) -> (23.80, 58.80).
2. **Hormuz crossing removed.** Point 18 moved from `[26.45, 56.45]` to `[26.40, 56.45]`, 0.05 degrees (about 3 NM) south. Before, this point of the southern shore lay 0.44 NM beyond the northern-shore edge (26.50, 56.40) -> (26.00, 56.80), so the edges (25.20, 56.50) -> (26.45, 56.45) and (26.45, 56.45) -> (26.30, 55.90) crossed it. After the move the strait keeps a channel of about 1.3 NM at its narrowest point, so a restricted area over the strait still leads to "No route available".

After the change the polygon is closed, has 27 different points, no crossing edges and no spike, and all 10 ports and 15 vessels lie inside it (between 1.1 and 2.6 NM from the boundary). Importing `fleet.json` is rejected with both problems listed; importing `fleet_adjusted.json` succeeds. The import tests check both.

