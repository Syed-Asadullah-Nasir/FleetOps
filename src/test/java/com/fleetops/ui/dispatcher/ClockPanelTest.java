package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.service.voyage.SimulationService;
import com.fleetops.ui.common.Ui;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class ClockPanelTest {

    private final SimulationService simulation = mock(SimulationService.class);
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicReference<Double> speed = new AtomicReference<>(SimulationService.DEFAULT_SPEED);
    private ClockPanel panel;

    @BeforeEach
    void setUp() throws Exception {
        when(simulation.isRunning()).thenAnswer(call -> running.get());
        when(simulation.getSpeed()).thenAnswer(call -> speed.get());
        doAnswer(call -> {
            running.set(true);
            return null;
        }).when(simulation).start();
        doAnswer(call -> {
            running.set(false);
            return null;
        }).when(simulation).stop();
        doAnswer(call -> {
            speed.set(call.getArgument(0));
            return null;
        }).when(simulation).setSpeed(anyDouble());
        SwingUtilities.invokeAndWait(() -> panel = new ClockPanel(simulation));
        Ui.waitFor(() -> panel.stateText().startsWith("Paused"));
    }

    @Test
    void theClockStartsPausedAndTheFirstButtonSaysStart() throws Exception {
        Ui.waitFor(() -> panel.stateText().equals("Paused (600×)"));
        assertEquals("Start", panel.runButton().getText());
    }

    @Test
    void startPauseAndResume() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.controlClock());
        Ui.waitFor(() -> panel.runButton().getText().equals("Pause"));
        assertEquals("Running at 600× (1 s = 10 min)", panel.stateText());
        verify(simulation).start();

        SwingUtilities.invokeAndWait(() -> panel.controlClock());
        Ui.waitFor(() -> panel.runButton().getText().equals("Resume"));
        verify(simulation).stop();

        SwingUtilities.invokeAndWait(() -> panel.controlClock());
        Ui.waitFor(() -> panel.runButton().getText().equals("Pause"));
    }

    @Test
    void theSpeedIsSetThroughTheService() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            panel.speedField().setValue(3600.0);
            panel.setSpeedFromField();
        });

        Ui.waitFor(() -> panel.stateText().equals("Paused (3600×)"));
        verify(simulation, timeout(2000)).setSpeed(3600.0);
    }
}
