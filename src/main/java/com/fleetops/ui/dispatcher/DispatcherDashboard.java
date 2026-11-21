package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Alert;
import com.fleetops.ui.admin.ReportsTab;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.util.Objects;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

/**
 * The Dispatcher screen (FR-02, NFR-05): the tabs Dashboard, Voyages and Reports, as in the Dispatcher
 * mockups, and above them the banner that offers a recalculation of held or route-less voyages (FR-73). The
 * Alerts and Incidents tabs follow in row 19b. Each main task is at most three clicks away: the tab, the item,
 * the action.
 *
 * <p>The tabs only call the services in {@link DispatcherServices}; slow calls run in the background (NFR-03)
 * and errors are shown in plain words (NFR-06, NFR-28). The Dashboard and Voyages tabs share one live map,
 * which moves into the selected tab. The Reports tab is the Administrator's {@link ReportsTab}, because
 * Dispatchers generate the same voyage reports (FR-61).
 */
public class DispatcherDashboard extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The tab titles. */
    static final String DASHBOARD = "Dashboard";
    static final String VOYAGES = "Voyages";
    static final String ALERTS = "Alerts";
    static final String REPORTS = "Reports";

    private final JTabbedPane tabs = new JTabbedPane();
    private final DashboardTab dashboard;
    private final VoyagePlannerPanel planner;
    private final AlertPanel alertPanel;
    private final ReportsTab reports;
    private final RecheckBanner recheck;
    private final transient MapHost host;

    /**
     * Builds the screen. Called on the Swing thread.
     *
     * @param services the services the screen uses
     */
    public DispatcherDashboard(DispatcherServices services) {
        super(new BorderLayout());
        Objects.requireNonNull(services, "services");
        setBackground(Theme.BACKGROUND);
        host = new MapHost(new LiveMapPanel(services.map()::snapshot, services.events()));
        host.map().setMeasureEnabled(true);
        dashboard = new DashboardTab(services.alerts(), services.simulation(), host, services.events(),
                this::openAlert, this::openVessel);
        planner = new VoyagePlannerPanel(services.voyages(), services.vessels(), services.ports(), host, services.events());
        alertPanel = new AlertPanel(services.alerts(), services.vessels(), host, services.events());
        reports = new ReportsTab(services.reports(), services.voyages());
        recheck = new RecheckBanner(services.voyages(), services.events(), this::showHeldAndBlocked, this::refreshFleet);

        tabs.setFont(Theme.font(Font.PLAIN, 14));
        tabs.addTab(DASHBOARD, dashboard);
        tabs.addTab(VOYAGES, planner);
        tabs.addTab(ALERTS, alertPanel);
        tabs.addTab(REPORTS, reports);
        add(recheck, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        tabs.addChangeListener(e -> notifyShown());
        notifyShown();
        recheck.reload();
    }

    private void notifyShown() {
        Component selected = tabs.getSelectedComponent();
        if (selected instanceof DispatcherTab tab) {
            tab.shown();
        } else if (selected == reports) {
            reports.shown();
        }
    }

    /**
     * Selects a tab by its title.
     *
     * @param title for example {@code "Voyages"}
     */
    public void showTab(String title) {
        int index = tabs.indexOfTab(title);
        if (index >= 0) {
            tabs.setSelectedIndex(index);
        }
    }

    /** Loads the map, the fleet status table and the alerts again (FR-56). */
    public void refreshFleet() {
        host.map().refresh();
        dashboard.reloadAlerts();
    }

    /** Opens the voyage planner (FR-23). */
    public void openPlanner() {
        showTab(VOYAGES);
    }

    /** Opens the dashboard and starts, pauses or resumes the simulated clock (FR-57). */
    public void controlClock() {
        showTab(DASHBOARD);
        dashboard.controlClock();
    }

    /**
     * Opens an alert where it can be handled: the Voyages tab with the alert's voyage selected, or the vessel's
     * active voyage for an alert about a vessel. The alert's vessel is always selected on the map and the map
     * centres on it, also when the voyage has no route or the vessel has no voyage at all.
     *
     * @param alert the alert
     */
    void openAlert(Alert alert) {
        showTab(VOYAGES);
        if (alert.getVoyage() != null) {
            planner.openVoyage(alert.getVoyage().getVoyageId());
        } else if (alert.getVessel() != null) {
            planner.openVessel(alert.getVessel().getVesselId());
        }
        if (alert.getVessel() != null) {
            host.map().selectVessel(alert.getVessel().getVesselId(), true);
        }
    }

    /**
     * Opens the voyages of a vessel in the planner.
     *
     * @param vesselId the vessel
     */
    void openVessel(int vesselId) {
        showTab(VOYAGES);
        planner.openVessel(vesselId);
    }

    private void showHeldAndBlocked() {
        showTab(VOYAGES);
        planner.showHeldAndBlocked();
    }

    /** @return the tabs, for tests */
    JTabbedPane tabs() {
        return tabs;
    }

    /** @return the shared map, for tests */
    /** @return the Alerts tab, for tests */
    AlertPanel alertPanel() {
        return alertPanel;
    }

    LiveMapPanel map() {
        return host.map();
    }

    /** @return the recalculation banner, for tests */
    RecheckBanner recheck() {
        return recheck;
    }
}
