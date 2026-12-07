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

/** Status bar showing the clock, active restricted areas and database state. */
public class StatusBar extends JPanel {

    static final int REFRESH_MS = 2000;

    private static final long serialVersionUID = 1L;

    private final transient StatusService service;
    private final JLabel clock = new JLabel(" ");
    private final JLabel areas = new JLabel(" ");
    private final JLabel database = new JLabel(" ");
    private final Timer timer = new Timer(REFRESH_MS, e -> refresh());

    /** Creates the bar. */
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

    static String clockText(Status status) {
        return "Simulation clock: " + DispatcherText.clock(status.clockRunning(), status.clockSpeed());
    }

    static String areasText(Status status) {
        return "Restricted areas active: " + (status.activeAreas() < 0 ? "unknown" : String.valueOf(status.activeAreas()));
    }

    static String databaseText(Status status) {
        return "Database: " + (status.databaseReachable() ? "connected" : "not reachable");
    }

    String shownClock() {
        return clock.getText();
    }

    String shownAreas() {
        return areas.getText();
    }

    String shownDatabase() {
        return database.getText();
    }
}
