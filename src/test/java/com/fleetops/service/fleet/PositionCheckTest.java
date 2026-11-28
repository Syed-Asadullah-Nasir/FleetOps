package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.SettingsRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PositionCheckTest {

    private SettingsRepository settings;
    private PositionCheck check;
    /** One degree square at the equator, so 0.01 degree is 0.6 NM. */
    private final NavigableArea water = new NavigableArea("Water",
            List.of(new GeoPoint(0, 0), new GeoPoint(0, 1), new GeoPoint(1, 1), new GeoPoint(1, 0)));

    @BeforeEach
    void setUp() {
        settings = mock(SettingsRepository.class);
        check = new PositionCheck(settings);
    }

    private void tolerance(String value) {
        when(settings.get(PositionCheck.TOLERANCE_KEY)).thenReturn(new SystemSetting(PositionCheck.TOLERANCE_KEY, value, null));
    }

    @Test
    void withoutTheSettingTheDefaultHalfNauticalMileIsUsed() {
        assertEquals(0.5, check.toleranceNm());
        assertEquals(PositionCheck.DEFAULT_TOLERANCE_NM, check.toleranceNm());
    }

    @Test
    void theSettingIsReadInNauticalMiles() {
        tolerance(" 1.25 ");

        assertEquals(1.25, check.toleranceNm());
    }

    @Test
    void zeroAndTheMaximumAreAllowed() {
        tolerance("0");
        assertEquals(0.0, check.toleranceNm());
        tolerance("10");
        assertEquals(10.0, check.toleranceNm());
    }

    @Test
    void aBlankSettingFallsBackToTheDefault() {
        tolerance("  ");

        assertEquals(0.5, check.toleranceNm());
    }

    @Test
    void anInvalidSettingIsReportedClearly() {
        for (String bad : new String[] {"abc", "-0.1", "10.01", "NaN"}) {
            tolerance(bad);
            ValidationException e = assertThrows(ValidationException.class, check::toleranceNm, bad);
            assertEquals(PositionCheck.TOLERANCE_KEY, e.getField());
            assertTrue(e.getMessage().contains(bad), e.getMessage());
        }
    }

    @Test
    void aPositionInsideIsInWater() {
        assertEquals(0.0, check.distanceOutsideNm(water, new GeoPoint(0.5, 0.5)));
        assertTrue(check.isInWater(water, new GeoPoint(0.5, 0.5), 0.0));
    }

    @Test
    void aPositionJustOutsideCountsAsInsideWithinTheTolerance() {
        GeoPoint justOutside = new GeoPoint(1.005, 0.5); // about 0.3 NM north of the edge

        assertEquals(0.3, check.distanceOutsideNm(water, justOutside), 0.01);
        assertTrue(check.isInWater(water, justOutside, 0.5));
        assertFalse(check.isInWater(water, justOutside, 0.2));
    }

    @Test
    void argumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new PositionCheck(null));
        assertThrows(NullPointerException.class, () -> check.distanceOutsideNm(null, new GeoPoint(0, 0)));
        assertThrows(NullPointerException.class, () -> check.distanceOutsideNm(water, null));
    }
}
