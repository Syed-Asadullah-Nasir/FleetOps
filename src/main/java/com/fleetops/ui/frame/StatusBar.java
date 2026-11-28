package com.fleetops.ui.frame;

import com.fleetops.service.admin.StatusService;
import com.fleetops.service.admin.StatusService.Status;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.dispatcher.DispatcherText;
import java.awt.FlowLayout;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;

/**
 * The status bar at the bottom of the main window, as in the mockups (approved extension): the simulation clock
 * of this window, the number of active restricted areas and whether the database is reachable. It reads
 * {@link StatusService} in the background every few seconds while it is on screen (NFR-03) and keeps the last
 * texts if a reading fails, for example after logout. No business logic.
 */
public class StatusBar extends JPanel {

    /** How often the bar reads the status, in milliseconds. */
    static final int REFRESH_MS = 2000;

    private static final long serialVersionUID = 1L;

    private final transient StatusService service;
    /** Shows the clock. */
    private final JLabel clock = new JLabel(" ");
    /** Shows the areas. */
    private final JLabel areas = new JLabel(" ");
    /** Shows the database. */
    private final JLabel database = new JLabel(" ");
    /** The timer of the timer. */
    private final Timer timer = new Timer(REFRESH_MS, e -> refresh());

    /**
     * Creates the bar.
     *
     * @param service where the state comes from
     */
    public StatusBar(StatusService service) {
        super(new FlowLayout(FlowLayout.LEFT, 14, 4));
        this.service = Objects.requireNonNull(service, "service");
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        for (JLabel label : new JLabel[] {clock, areas, database}) {
            label.setForeground(Theme.TEXT_MUTED);
            add(label);
        }
        clock.setToolTipText("The simulated clock of this program window (FR-57)");
        database.setToolTipText("Whether the database could be reached at the last check");
    }

    @Override
    public void addNotify() {
        super.addNotify();
        refresh();
        timer.start();
    }

    @Override
    public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }

    /** Reads the state in the background and shows it. */
    public void refresh() {
        Background.run(service::current, this::show, error -> { });
    }

    private void show(Status status) {
        clock.setText(clockText(status));
        areas.setText(areasText(status));
        database.setText(databaseText(status));
        database.setForeground(status.databaseReachable() ? Theme.TEXT_MUTED : Theme.ERROR);
    }

    /**
     * Writes the clock part.
     *
     * @param status the state
     * @return for example {@code Simulation clock: Paused (600×)}
     */
    static String clockText(Status status) {
        return "Simulation clock: " + DispatcherText.clock(status.clockRunning(), status.clockSpeed());
    }

    /**
     * Writes the restricted-areas part.
     *
     * @param status the state
     * @return for example {@code Restricted areas active: 2}, or {@code unknown} if it could not be read
     */
    static String areasText(Status status) {
        return "Restricted areas active: " + (status.activeAreas() < 0 ? "unknown" : String.valueOf(status.activeAreas()));
    }

    /**
     * Writes the database part.
     *
     * @param status the state
     * @return {@code Database: connected} or {@code Database: not reachable}
     */
    static String databaseText(Status status) {
        return "Database: " + (status.databaseReachable() ? "connected" : "not reachable");
    }

    /** @return the clock text shown, for tests */
    String shownClock() {
        return clock.getText();
    }

    /** @return the restricted-areas text shown, for tests */
    String shownAreas() {
        return areas.getText();
    }

    /** @return the database text shown, for tests */
    String shownDatabase() {
        return database.getText();
    }
}
