package com.fleetops.ui.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.ValidationException;
import com.fleetops.ui.operator.ProgressRequest.StatusChoice;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Reading the progress form (FR-58); the ranges and rules are the service's job (NFR-11). */
@Tag("unit")
class ProgressRequestTest {

    private static final GeoPoint HERE = new GeoPoint(28.2, 50.3);

    @Test
    void aFilledFormBecomesTheArgumentsOfTheUpdate() {
        ProgressRequest request = ProgressRequest.parse(HERE, "13", "7800", StatusChoice.HELD);

        assertEquals(HERE, request.position());
        assertEquals(13, request.speedKnots(), 1e-9);
        assertEquals(7800, request.fuelT(), 1e-9);
        assertEquals(VoyageStatus.HELD, request.status());
    }

    @Test
    void keepAndNoChoiceLeaveTheStatusAlone() {
        assertNull(ProgressRequest.parse(HERE, "13", "7800", StatusChoice.KEEP).status());
        assertNull(ProgressRequest.parse(HERE, "13", "7800", null).status());
        assertEquals(VoyageStatus.IN_TRANSIT, ProgressRequest.parse(HERE, "13", "7800", StatusChoice.IN_TRANSIT).status());
    }

    @Test
    void aDecimalCommaAndSpacesAreAccepted() {
        ProgressRequest request = ProgressRequest.parse(HERE, " 12,5 ", "7800,25", StatusChoice.KEEP);

        assertEquals(12.5, request.speedKnots(), 1e-9);
        assertEquals(7800.25, request.fuelT(), 1e-9);
    }

    @Test
    void withoutAPositionTheOperatorIsToldToClickTheMap() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> ProgressRequest.parse(null, "13", "7800", StatusChoice.KEEP));

        assertEquals("position", e.getField());
        assertTrue(e.getMessage().contains("click the position of your vessel on the map"), e.getMessage());
    }

    @Test
    void aMissingOrWrongNumberSaysWhatToCorrect() {
        ValidationException noSpeed = assertThrows(ValidationException.class,
                () -> ProgressRequest.parse(HERE, " ", "7800", StatusChoice.KEEP));
        assertEquals("The speed is required.", noSpeed.getMessage());

        ValidationException badFuel = assertThrows(ValidationException.class,
                () -> ProgressRequest.parse(HERE, "13", "lots", StatusChoice.KEEP));
        assertEquals("The remaining fuel must be a number, for example 12.5.", badFuel.getMessage());
    }

    @Test
    void theChoicesAreShownAsWords() {
        assertEquals("Keep as it is", StatusChoice.KEEP.toString());
        assertEquals("In transit", StatusChoice.IN_TRANSIT.toString());
        assertEquals("Held", StatusChoice.HELD.toString());
    }
}
