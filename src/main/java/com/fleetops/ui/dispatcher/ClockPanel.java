package com.fleetops.ui.dispatcher;

import com.fleetops.service.voyage.SimulationService;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * The simulated clock controls of the Dispatcher dashboard (FR-57): start, pause and resume, and the speed
 * from {@value SimulationService#MIN_SPEED} to {@value SimulationService#MAX_SPEED} times real time. The
 * clock is paused when the application starts (FR-87), so the first button says Start. Every call goes to
 * {@link SimulationService}, which checks that the user is a Dispatcher (NFR-11) and the speed range; the
 * calls run in the background, because pausing waits for a running clock step to finish (NFR-03).
 */
public class ClockPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient SimulationService simulation;
    /** The state label. */
    private final JLabel stateLabel = new JLabel(" ");
    /** The "Start" button. */
    private final JButton runButton = UiKit.primary("Start");
    /** The speed spinner. */
    private final JSpinner speedField = new JSpinner(new SpinnerNumberModel(SimulationService.DEFAULT_SPEED,
            SimulationService.MIN_SPEED, SimulationService.MAX_SPEED, 60.0));
    /** The "Set speed" button. */
    private final JButton speedButton = UiKit.secondary("Set speed");
    /** Whether running. */
    private boolean running;
    /** Whether started once. */
    private boolean startedOnce;

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param simulation the simulated clock
     */
    public ClockPanel(SimulationService simulation) {
        super(new BorderLayout(0, 6));
        this.simulation = Objects.requireNonNull(simulation, "simulation");
        setOpaque(false);
        stateLabel.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE));
        speedField.setEditor(new JSpinner.NumberEditor(speedField, "0"));
        speedField.setToolTipText("Simulated seconds per real second, from 1 to 3600");

        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row.setOpaque(false);
        row.add(runButton);
        row.add(new JLabel("Speed"));
        row.add(speedField);
        row.add(new JLabel("×"));
        row.add(speedButton);
        add(UiKit.subheading("Simulated clock"), BorderLayout.NORTH);
        add(stateLabel, BorderLayout.CENTER);
        add(row, BorderLayout.SOUTH);

        runButton.addActionListener(e -> controlClock());
        speedButton.addActionListener(e -> applySpeed());
        reload();
    }

    /** Reads the state of the clock again, for example when the dashboard is shown. */
    public void reload() {
        UiKit.run(this, () -> new double[] {simulation.isRunning() ? 1 : 0, simulation.getSpeed()},
                state -> show(state[0] > 0, state[1]));
    }

    /** Starts, pauses or resumes the clock, depending on its state (FR-57). */
    public void controlClock() {
        boolean pause = running;
        runButton.setEnabled(false);
        UiKit.run(this, () -> {
            if (pause) {
                simulation.stop();
            } else {
                simulation.start();
            }
            return simulation.isRunning();
        }, nowRunning -> {
            if (nowRunning) {
                startedOnce = true;
            }
            show(nowRunning, simulation.getSpeed());
        }, () -> runButton.setEnabled(true));
    }

    private void applySpeed() {
        double factor = ((Number) speedField.getValue()).doubleValue();
        UiKit.run(this, () -> {
            simulation.setSpeed(factor);
            return simulation.getSpeed();
        }, speed -> show(running, speed));
    }

    private void show(boolean nowRunning, double speed) {
        running = nowRunning;
        stateLabel.setText(DispatcherText.clock(nowRunning, speed));
        stateLabel.setForeground(nowRunning ? Theme.PRIMARY : Theme.TEXT_MUTED);
        runButton.setText(nowRunning ? "Pause" : startedOnce ? "Resume" : "Start");
        speedField.setValue(speed);
    }

    /** @return the text that describes the clock, for tests */
    String stateText() {
        return stateLabel.getText();
    }

    /** @return the start, pause or resume button, for tests */
    JButton runButton() {
        return runButton;
    }

    /** @return the speed field, for tests */
    JSpinner speedField() {
        return speedField;
    }

    /** Applies the speed in the field, for tests. */
    void setSpeedFromField() {
        applySpeed();
    }
}
