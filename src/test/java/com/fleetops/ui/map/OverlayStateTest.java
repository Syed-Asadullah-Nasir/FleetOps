package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.map.OverlayState.Overlay;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class OverlayStateTest {

    private final OverlayState state = new OverlayState();

    @Test
    void byDefaultTheLegendIsCollapsedAndEverythingElseIsOpen() {
        assertTrue(state.isCollapsed(Overlay.LEGEND));
        assertFalse(state.isOpen(Overlay.LEGEND));
        for (Overlay overlay : Overlay.values()) {
            if (overlay != Overlay.LEGEND) {
                assertTrue(state.isOpen(overlay), overlay.name());
            }
        }
        assertFalse(state.isHidden());
    }

    @Test
    void toggleOpensAndCollapsesOneOverlay() {
        state.toggle(Overlay.LEGEND);
        assertTrue(state.isOpen(Overlay.LEGEND));

        state.toggle(Overlay.VESSEL_CARD);
        assertTrue(state.isCollapsed(Overlay.VESSEL_CARD));
        assertTrue(state.isOpen(Overlay.LEGEND), "the others stay as they are");

        state.toggle(Overlay.VESSEL_CARD);
        assertTrue(state.isOpen(Overlay.VESSEL_CARD));
    }

    @Test
    void hideAllHidesEveryOverlayIncludingTheChips() {
        state.hideAll();

        assertTrue(state.isHidden());
        for (Overlay overlay : Overlay.values()) {
            assertFalse(state.isOpen(overlay), overlay.name());
            assertFalse(state.isCollapsed(overlay), overlay.name());
        }
    }

    @Test
    void showAllShowsAndOpensEveryOverlay() {
        state.toggle(Overlay.READOUT);
        state.hideAll();

        state.showAll();

        assertFalse(state.isHidden());
        for (Overlay overlay : Overlay.values()) {
            assertTrue(state.isOpen(overlay), overlay.name());
        }
    }

    @Test
    void togglingWhileHiddenShowsTheOverlaysAgain() {
        state.hideAll();

        state.toggle(Overlay.LEGEND);

        assertFalse(state.isHidden());
        assertTrue(state.isOpen(Overlay.LEGEND));
        assertTrue(state.isOpen(Overlay.TITLE));
    }

    @Test
    void setOpenOpensOrCollapsesOneOverlayAndShowsHiddenOverlaysAgain() {
        state.setOpen(Overlay.ZONE_LABELS, false);
        assertTrue(state.isCollapsed(Overlay.ZONE_LABELS));
        state.setOpen(Overlay.ZONE_LABELS, false);
        assertTrue(state.isCollapsed(Overlay.ZONE_LABELS), "setting the same state twice keeps it");

        state.hideAll();
        state.setOpen(Overlay.ZONE_LABELS, true);

        assertFalse(state.isHidden());
        assertTrue(state.isOpen(Overlay.ZONE_LABELS));
    }

    @Test
    void eachOverlayHasAShortChipName() {
        assertEquals("Legend", Overlay.LEGEND.label());
        assertEquals("Zones", Overlay.ZONE_LABELS.label());
        assertEquals("Vessel", Overlay.VESSEL_CARD.label());
    }
}
