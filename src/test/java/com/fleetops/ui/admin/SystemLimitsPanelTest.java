package com.fleetops.ui.admin;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.service.admin.SettingsService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.ui.common.Ui;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class SystemLimitsPanelTest {

    @Test
    void onlyTheChangedLimitsAreSaved() throws Exception {
        FuelService fuel = mock(FuelService.class);
        SettingsService settings = mock(SettingsService.class);
        when(fuel.defaultBurnPerNm()).thenReturn(1.0);
        when(fuel.minimumReserveT()).thenReturn(100.0);
        when(settings.getSetting(PositionCheck.TOLERANCE_KEY)).thenReturn(null);
        SystemLimitsPanel[] panel = new SystemLimitsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new SystemLimitsPanel(fuel, settings);
            panel[0].reload();
        });
        Ui.waitFor(() -> panel[0].isLoaded());

        SwingUtilities.invokeAndWait(() -> {
            panel[0].fill("1", "150", "2,5");
            panel[0].clickSave();
        });

        verify(fuel, timeout(5000)).setMinimumReserveT(150.0);
        verify(settings, timeout(5000)).setPositionToleranceNm(2.5);
        Ui.waitFor(() -> panel[0].statusText().equals("Saved."));
        verify(fuel, never()).setDefaultBurnPerNm(anyDouble());
    }
}
