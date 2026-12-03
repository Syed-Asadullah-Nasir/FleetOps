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

/** The Dispatcher screen with its tabs and banners (FR-02, NFR-05). */
public class DispatcherDashboard extends JPanel {

    private static final long serialVersionUID = 1L;

    static final String DASHBOARD = "Dashboard";
    static final String VOYAGES = "Voyages";
    static final String ALERTS = "Alerts";
    static final String INCIDENTS = "Incidents";
    static final String REPORTS = "Reports";

    private final JTabbedPane tabs = new JTabbedPane();
    private final DashboardTab dashboard;
    private final VoyagePlannerPanel planner;
    private final AlertPanel alertPanel;
    private final IncidentsTab incidentsTab;
    private final ReportsTab reports;
    private final RecheckBanner recheck;
    private final HelpRequestBanner helpBanner;
    private final transient MapHost host;

    /** Builds the screen. */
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

    /** Selects a tab by its title. */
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

    /** Opens the Incidents tab and focuses the response field (FR-50). */
    public void respondToIncident() {
        showTab(INCIDENTS);
        incidentsTab.focusResponse();
    }

    void showWaitingHelpRequests() {
        showTab(INCIDENTS);
        incidentsTab.showWaitingHelpRequests();
    }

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

    void openVessel(int vesselId) {
        showTab(VOYAGES);
        planner.openVessel(vesselId);
    }

    private void showHeldAndBlocked() {
        showTab(VOYAGES);
        planner.showHeldAndBlocked();
    }

    JTabbedPane tabs() {
        return tabs;
    }

    IncidentsTab incidentsTab() {
        return incidentsTab;
    }

    HelpRequestBanner helpBanner() {
        return helpBanner;
    }

    AlertPanel alertPanel() {
        return alertPanel;
    }

    LiveMapPanel map() {
        return host.map();
    }

    RecheckBanner recheck() {
        return recheck;
    }
}
