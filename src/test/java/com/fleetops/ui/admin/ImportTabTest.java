package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.exception.ValidationException;
import com.fleetops.service.fleet.ImportService;
import com.fleetops.ui.common.Ui;
import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class ImportTabTest {

    @Test
    void theSummaryOfTheServiceIsShownAfterAnImport() throws Exception {
        ImportService imports = mock(ImportService.class);
        when(imports.importFleet(any(File.class), eq(ImportService.UPDATE))).thenReturn("Imported 15 vessels.");
        AtomicInteger after = new AtomicInteger();
        ImportTab[] tab = new ImportTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new ImportTab(imports, after::incrementAndGet);
            tab[0].setFile(new File("data", "fleet_adjusted.json"));
            tab[0].chooseUpdate();
            tab[0].importFleetData();
        });

        Ui.waitFor(() -> tab[0].summaryText().equals("Imported 15 vessels."));
        assertEquals(1, after.get());
    }

    @Test
    void aRefusedFileShowsItsProblemsAndChangesNothing() throws Exception {
        ImportService imports = mock(ImportService.class);
        when(imports.importFleet(any(File.class), eq(ImportService.SKIP))).thenThrow(new ValidationException("file",
                "Nothing was imported from fleet.json. Please fix these problems:\n- edges cross"));
        AtomicInteger after = new AtomicInteger();
        ImportTab[] tab = new ImportTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new ImportTab(imports, after::incrementAndGet);
            tab[0].setFile(new File("data", "fleet.json"));
            tab[0].importFleetData();
        });

        Ui.waitFor(() -> tab[0].summaryText().startsWith("Nothing was imported"));
        assertTrue(tab[0].summaryText().contains("edges cross"));
        assertEquals(0, after.get());
    }
}
