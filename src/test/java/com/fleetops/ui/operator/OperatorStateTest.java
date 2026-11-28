package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.Vessel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** FR-85: an operator without a usable vessel can log in, sees why, and is offered no action. */
@Tag("unit")
class OperatorStateTest {

    @Test
    void anAccountWithoutAVesselGetsAnExplanationAndNoActions() {
        OperatorState state = OperatorState.of(null);

        assertEquals(OperatorState.Kind.NOT_LINKED, state.kind());
        assertFalse(state.isReady());
        assertNull(state.vessel());
        assertTrue(state.message().contains("not linked to a vessel"), state.message());
        assertTrue(state.message().contains("Administrator"), state.message());
        assertTrue(state.message().contains("no action is available"), state.message());
    }

    @Test
    void anAccountWithARetiredVesselNamesTheVesselAndOffersNoActions() {
        Vessel retired = vessel(9);
        retired.setStatus(VesselStatus.RETIRED);

        OperatorState state = OperatorState.of(retired);

        assertEquals(OperatorState.Kind.RETIRED, state.kind());
        assertFalse(state.isReady());
        assertNull(state.vessel());
        assertTrue(state.message().contains("Iris 9 is retired"), state.message());
        assertTrue(state.message().contains("no action is available"), state.message());
    }

    @Test
    void anAccountWithAUsableVesselIsReadyWhateverItsOtherStatus() {
        for (VesselStatus status : new VesselStatus[] {VesselStatus.IDLE, VesselStatus.ON_VOYAGE, VesselStatus.HELD,
                VesselStatus.UNDER_ASSISTANCE, VesselStatus.POSITION_INVALID}) {
            Vessel vessel = vessel(9);
            vessel.setStatus(status);

            OperatorState state = OperatorState.of(vessel);

            assertTrue(state.isReady(), status.name());
            assertSame(vessel, state.vessel());
            assertNull(state.message());
        }
    }
}
