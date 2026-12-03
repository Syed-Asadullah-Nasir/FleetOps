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

/** Controls of the simulated clock on the Dispatcher dashboard (FR-57). */
public class ClockPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient SimulationService simulation;
    private final JLabel stateLabel = new JLabel(" ");
    private final JButton runButton = UiKit.primary("Start");
    private final JSpinner speedField = new JSpinner(new SpinnerNumberModel(SimulationService.DEFAULT_SPEED,
            SimulationService.MIN_SPEED, SimulationService.MAX_SPEED, 60.0));
    private final JButton speedButton = UiKit.secondary("Set speed");
    private boolean running;
    private boolean startedOnce;

    /** Creates the panel. */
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

    String stateText() {
        return stateLabel.getText();
    }

    JButton runButton() {
        return runButton;
    }

    JSpinner speedField() {
        return speedField;
    }

    void setSpeedFromField() {
        applySpeed();
    }
}
