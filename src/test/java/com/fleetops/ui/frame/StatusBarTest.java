package com.fleetops.ui.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.exception.AuthenticationException;
import com.fleetops.service.admin.StatusService;
import com.fleetops.service.admin.StatusService.Status;
import com.fleetops.ui.common.Ui;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class StatusBarTest {

    @Test
    void theTextsNameTheClockTheAreasAndTheDatabase() {
        assertEquals("Simulation clock: Paused (600×)", StatusBar.clockText(new Status(false, 600, 1, true)));
        assertEquals("Simulation clock: Running at 600× (1 s = 10 min)",
                StatusBar.clockText(new Status(true, 600, 1, true)));
        assertEquals("Restricted areas active: 3", StatusBar.areasText(new Status(false, 600, 3, true)));
        assertEquals("Restricted areas active: unknown", StatusBar.areasText(new Status(false, 600, -1, false)));
        assertEquals("Database: connected", StatusBar.databaseText(new Status(false, 600, 1, true)));
        assertEquals("Database: not reachable", StatusBar.databaseText(new Status(false, 600, -1, false)));
    }

    @Test
    void theBarReadsTheStatusInTheBackgroundWhenItIsAskedTo() throws Exception {
        StatusService service = mock(StatusService.class);
        when(service.current()).thenReturn(new Status(false, 600, 2, true));
        StatusBar[] bar = new StatusBar[1];

        SwingUtilities.invokeAndWait(() -> {
            bar[0] = new StatusBar(service);
            bar[0].refresh();
        });
        Ui.waitFor(() -> bar[0].shownAreas().equals("Restricted areas active: 2"));

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Simulation clock: Paused (600×)", bar[0].shownClock());
            assertEquals("Database: connected", bar[0].shownDatabase());
        });
    }

    @Test
    void aFailedReadingKeepsTheLastTexts() throws Exception {
        StatusService service = mock(StatusService.class);
        when(service.current()).thenReturn(new Status(false, 600, 2, true))
                .thenThrow(new AuthenticationException("Please log in."));
        StatusBar[] bar = new StatusBar[1];
        SwingUtilities.invokeAndWait(() -> {
            bar[0] = new StatusBar(service);
            bar[0].refresh();
        });
        Ui.waitFor(() -> bar[0].shownAreas().equals("Restricted areas active: 2"));

        SwingUtilities.invokeAndWait(bar[0]::refresh);
        Thread.sleep(300);

        SwingUtilities.invokeAndWait(() -> assertEquals("Restricted areas active: 2", bar[0].shownAreas()));
    }
}
