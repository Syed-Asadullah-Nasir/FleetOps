package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ConfirmationRequiredException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The progress form (FR-58, FR-80): filled from the vessel, sent to the service, confirmed when asked. */
@Tag("ui")
class ProgressPanelTest {

    private final VoyageService voyages = mock(VoyageService.class);
    private final Vessel vessel = vessel(9);
    private final List<Boolean> picking = new ArrayList<>();
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private boolean answer = true;
    private int saved;

    private ProgressPanel panel() throws Exception {
        ProgressPanel[] panel = new ProgressPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new ProgressPanel(voyages, picking::add, () -> saved++) {
                private static final long serialVersionUID = 1L;

                @Override
                boolean confirmJump(String message) {
                    asked.add(message);
                    return answer;
                }

                @Override
                void showError(Throwable error) {
                    errors.add(error);
                }
            };
            panel[0].showVessel(vessel, true);
        });
        return panel[0];
    }

    private static void click(ProgressPanel panel) throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.submitButton().doClick());
    }

    @Test
    void theFormStartsWithTheCurrentPositionSpeedAndFuelOfTheVessel() throws Exception {
        ProgressPanel panel = panel();

        assertEquals("13", panel.speedField().getText());
        assertEquals("7200", panel.fuelField().getText());
        assertEquals("28.20°N, 50.30°E  (current position)", panel.positionText());
        assertEquals(ProgressRequest.StatusChoice.KEEP, panel.statusBox().getSelectedItem());
        assertTrue(panel.submitButton().isEnabled());
    }

    @Test
    void submittingSendsTheValuesToTheServiceAndTellsTheScreenToReload() throws Exception {
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), isNull(), anyBoolean())).thenReturn(vessel);
        ProgressPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> {
            panel.speedField().setText("9,5");
            panel.fuelField().setText("7000");
            panel.statusBox().setSelectedItem(ProgressRequest.StatusChoice.KEEP);
        });

        click(panel);

        Ui.waitFor(() -> saved == 1);
        verify(voyages).updateProgress(vessel.getPosition(), 9.5, 7000, null, false);
        assertEquals(OperatorText.progressSent(), panel.resultText());
        assertTrue(errors.isEmpty());
        assertTrue(panel.submitButton().isEnabled());
    }

    @Test
    void theChosenVoyageStatusIsSent() throws Exception {
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), eq(VoyageStatus.HELD), anyBoolean()))
                .thenReturn(vessel);
        ProgressPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> panel.statusBox().setSelectedItem(ProgressRequest.StatusChoice.HELD));

        click(panel);

        Ui.waitFor(() -> saved == 1);
        verify(voyages).updateProgress(vessel.getPosition(), 13, 7200, VoyageStatus.HELD, false);
    }

    @Test
    void aClickedPositionIsSentInsteadOfTheCurrentOne() throws Exception {
        GeoPoint clicked = new GeoPoint(27.9, 50.8);
        when(voyages.updateProgress(eq(clicked), anyDouble(), anyDouble(), isNull(), anyBoolean())).thenReturn(vessel);
        ProgressPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> panel.setPosition(clicked));
        assertEquals("27.90°N, 50.80°E  (clicked)", panel.positionText());
        click(panel);

        Ui.waitFor(() -> saved == 1);
        verify(voyages).updateProgress(clicked, 13, 7200, null, false);
    }

    @Test
    void aJumpTheVesselCouldHardlyHaveMadeIsPutToTheOperatorAndSentAgainConfirmed() throws Exception {
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), isNull(), eq(false)))
                .thenThrow(new ConfirmationRequiredException(120, 6));
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), isNull(), eq(true))).thenReturn(vessel);
        ProgressPanel panel = panel();

        click(panel);

        Ui.waitFor(() -> saved == 1);
        assertEquals(1, asked.size());
        assertTrue(asked.get(0).contains("120.0 NM"), asked.get(0));
        verify(voyages).updateProgress(vessel.getPosition(), 13, 7200, null, false);
        verify(voyages).updateProgress(vessel.getPosition(), 13, 7200, null, true);
        assertTrue(errors.isEmpty(), "a confirmation is a question, not an error");
    }

    @Test
    void ifTheOperatorDoesNotConfirmNothingIsSavedAndTheButtonWorksAgain() throws Exception {
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), isNull(), eq(false)))
                .thenThrow(new ConfirmationRequiredException(120, 6));
        answer = false;
        ProgressPanel panel = panel();

        click(panel);

        Ui.waitFor(() -> asked.size() == 1 && panel.submitButton().isEnabled());
        verify(voyages, times(1)).updateProgress(vessel.getPosition(), 13, 7200, null, false);
        verify(voyages, never()).updateProgress(vessel.getPosition(), 13, 7200, null, true);
        assertEquals(0, saved);
    }

    @Test
    void aProblemFromTheServiceIsShownAndTheButtonWorksAgain() throws Exception {
        when(voyages.updateProgress(eq(vessel.getPosition()), anyDouble(), anyDouble(), isNull(), anyBoolean()))
                .thenThrow(new ValidationException("voyage", "Your vessel has no active voyage, so there is no progress to update."));
        ProgressPanel panel = panel();

        click(panel);

        Ui.waitFor(() -> errors.size() == 1 && panel.submitButton().isEnabled());
        assertEquals("Your vessel has no active voyage, so there is no progress to update.", errors.get(0).getMessage());
        assertEquals(0, saved);
    }

    @Test
    void aWrongNumberIsShownWithoutCallingTheService() throws Exception {
        ProgressPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> panel.speedField().setText("fast"));

        click(panel);

        assertEquals(1, errors.size());
        assertEquals("The speed must be a number, for example 12.5.", errors.get(0).getMessage());
        verify(voyages, never()).updateProgress(org.mockito.ArgumentMatchers.any(), anyDouble(), anyDouble(), org.mockito.ArgumentMatchers.any(), anyBoolean());
    }

    @Test
    void pickingOnTheMapAndUsingTheCurrentPositionTellTheScreenToSwitchThePickMode() throws Exception {
        ProgressPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> panel.pickButton().doClick());
        assertTrue(panel.pickButton().isSelected());
        SwingUtilities.invokeAndWait(() -> panel.setPosition(new GeoPoint(27.0, 51.0)));
        assertFalse(panel.pickButton().isSelected(), "a click on the map ends picking");
        SwingUtilities.invokeAndWait(() -> panel.currentButton().doClick());

        assertEquals(List.of(true, false), picking);
        assertEquals(vessel.getPosition(), panel.position());
        assertTrue(panel.positionText().endsWith("(current position)"));
    }

    @Test
    void aReloadDoesNotWipeWhatTheOperatorIsTyping() throws Exception {
        ProgressPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> panel.speedField().setText("8"));
        vessel.setSpeedKnots(15);

        SwingUtilities.invokeAndWait(() -> panel.showVessel(vessel, false));
        assertEquals("8", panel.speedField().getText());

        SwingUtilities.invokeAndWait(() -> panel.showVessel(vessel, true));
        assertEquals("15", panel.speedField().getText());
    }

    @Test
    void anUntouchedFormFollowsTheVesselWhenItMoves() throws Exception {
        ProgressPanel panel = panel();
        vessel.setSpeedKnots(11);

        SwingUtilities.invokeAndWait(() -> panel.showVessel(vessel, false));

        assertEquals("11", panel.speedField().getText());
    }

    @Test
    void withoutAVesselTheFormOffersNothing() throws Exception {
        ProgressPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> panel.showVessel(null, false));

        assertFalse(panel.submitButton().isEnabled());
        assertFalse(panel.pickButton().isEnabled());
    }
}
