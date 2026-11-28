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
 * The Dispatcher screen (FR-02, NFR-05): the tabs Dashboard, Voyages, Alerts, Incidents and Reports, and above
 * them the banner that offers a recalculation of held or route-less voyages (FR-73) and, at login, the notice of
 * help requests waiting for an answer (FR-82). Each main task is at most three clicks away: the tab, the item,
 * the action.
 *
 * <p>The tabs only call the services in {@link DispatcherServices}; slow calls run in the background (NFR-03)
 * and errors are shown in plain words (NFR-06, NFR-28). The Dashboard, Voyages, Alerts and Incidents tabs
 * share one live map, which moves into the selected tab. The Reports tab is the Administrator's {@link ReportsTab}, because
 * Dispatchers generate the same voyage reports (FR-61).
 */
public class DispatcherDashboard extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The tab titles. */
    static final String DASHBOARD = "Dashboard";
    static final String VOYAGES = "Voyages";
    static final String ALERTS = "Alerts";
    static final String INCIDENTS = "Incidents";
    static final String REPORTS = "Reports";

    /** The tabs. */
    private final JTabbedPane tabs = new JTabbedPane();
    /** The dashboard. */
    private final DashboardTab dashboard;
    /** The planner. */
    private final VoyagePlannerPanel planner;
    /** The alert panel. */
    private final AlertPanel alertPanel;
    /** The incidents tab. */
    private final IncidentsTab incidentsTab;
    /** The reports. */
    private final ReportsTab reports;
    /** The recheck. */
    private final RecheckBanner recheck;
    /** The help banner. */
    private final HelpRequestBanner helpBanner;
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
        incidentsTab = new IncidentsTab(services.incidents(), services.chat(), services.vessels(), host, services.events());
        reports = new ReportsTab(services.reports(), services.voyages());
        recheck = new RecheckBanner(services.voyages(), services.events(), this::showHeldAndBlocked, this::refreshFleet);
        helpBanner = new HelpRequestBanner(services.incidents(), this::showWaitingHelpRequests);

        tabs.setFont(Theme.font(Font.PLAIN, 14));
        tabs.addTab(DASHBOARD, dashboard);
        tabs.addTab(VOYAGES, planner);
        tabs.addTab(ALERTS, alertPanel);
        tabs.addTab(INCIDENTS, incidentsTab);
        tabs.addTab(REPORTS, reports);
        JPanel banners = new JPanel();
        banners.setLayout(new javax.swing.BoxLayout(banners, javax.swing.BoxLayout.Y_AXIS));
        banners.setOpaque(false);
        banners.add(helpBanner);
        banners.add(recheck);
        add(banners, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        tabs.addChangeListener(e -> notifyShown());
        notifyShown();
        recheck.reload();
        helpBanner.reload();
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
     * Opens the Incidents tab and puts the cursor in the response field of the selected incident or help request
     * (FR-50). Replaces the Phase 1 {@code respondToIncident()} that worked on a fixed incident.
     */
    public void respondToIncident() {
        showTab(INCIDENTS);
        incidentsTab.focusResponse();
    }

    /** Opens the Incidents tab with the help requests that wait for an answer (FR-82). */
    void showWaitingHelpRequests() {
        showTab(INCIDENTS);
        incidentsTab.showWaitingHelpRequests();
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

    /** @return the Incidents tab, for tests */
    IncidentsTab incidentsTab() {
        return incidentsTab;
    }

    /** @return the help request notice, for tests */
    HelpRequestBanner helpBanner() {
        return helpBanner;
    }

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
