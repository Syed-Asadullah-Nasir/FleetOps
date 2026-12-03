package com.fleetops.ui.admin;

import com.fleetops.ui.common.Theme;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.util.Objects;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

/** The Administrator screen with its tabs (FR-02, NFR-05). */
public class AdminPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JTabbedPane tabs = new JTabbedPane();
    private final UsersTab usersTab;
    private final AreasTab areasTab;
    private final ImportTab importTab;
    private final SettingsTab settingsTab;

    /** Builds the screen. */
    public AdminPanel(AdminServices services) {
        super(new BorderLayout());
        Objects.requireNonNull(services, "services");
        setBackground(Theme.BACKGROUND);
        LiveMapPanel map = new LiveMapPanel(services.map()::snapshot, services.events());
        map.setMeasureEnabled(true);
        map.setPlaceSelectionEnabled(true);
        MapHost host = new MapHost(map);

        usersTab = new UsersTab(services.users(), services.vessels());
        areasTab = new AreasTab(services.areas(), host);
        importTab = new ImportTab(services.imports(), map::refresh);
        settingsTab = new SettingsTab(services.alerts(), services.fuel(), services.settings());
        tabs.setFont(Theme.font(Font.PLAIN, 14));
        tabs.addTab("Users", usersTab);
        tabs.addTab("Fleet", new FleetTab(services.vessels(), host));
        tabs.addTab("Ports", new PortsTab(services.ports(), host));
        tabs.addTab("Restricted Areas", areasTab);
        tabs.addTab("Data Import", importTab);
        tabs.addTab("Settings", settingsTab);
        tabs.addTab("Reports", new ReportsTab(services.reports(), services.voyages()));
        tabs.addTab("Audit Log", new AuditLogTab(services.audit()));
        add(tabs, BorderLayout.CENTER);
        tabs.addChangeListener(e -> notifyShown());
        notifyShown();
    }

    private void notifyShown() {
        Component selected = tabs.getSelectedComponent();
        if (selected instanceof AdminTab tab) {
            tab.shown();
        }
    }

    /** Selects a tab by its title. */
    public void showTab(String title) {
        int index = tabs.indexOfTab(title);
        if (index >= 0) {
            tabs.setSelectedIndex(index);
        }
    }

    /** Creates or saves the account in the Users tab (FR-03, FR-04). */
    public void saveUser() {
        showTab("Users");
        usersTab.saveUser();
    }

    /** Opens the Restricted Areas tab and starts drawing a new area on the map (FR-17). */
    public void drawRestrictedArea() {
        showTab("Restricted Areas");
        areasTab.drawRestrictedArea();
    }

    /** Saves a settings snapshot with the name typed in the Settings tab (FR-63). */
    public void saveSnapshot() {
        showTab("Settings");
        settingsTab.saveSnapshot();
    }

    /** Imports the file chosen in the Data Import tab (FR-11, FR-12, FR-86). */
    public void importFleetData() {
        showTab("Data Import");
        importTab.importFleetData();
    }

    JTabbedPane tabs() {
        return tabs;
    }
}
