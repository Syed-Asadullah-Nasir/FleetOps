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

/**
 * The Administrator screen (FR-02, NFR-05): tabs for Users, Fleet, Ports, Restricted Areas, Data Import,
 * Settings, Reports and Audit Log, as in the Administrator console mockup. The Audit Log tab only shows the
 * entries recorded under NFR-13 (approved extension). Each main task is at most three clicks away: the tab, the
 * item, the action.
 *
 * <p>The tabs only call the services in {@link AdminServices}; slow calls run in the background (NFR-03)
 * and errors are shown in plain words (NFR-06, NFR-28). The Fleet, Ports and Restricted Areas tabs share
 * one live map, which moves into the selected tab. Each tab reloads its data when it is selected.
 */
public class AdminPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The tabs. */
    private final JTabbedPane tabs = new JTabbedPane();
    /** The users tab. */
    private final UsersTab usersTab;
    /** The areas tab. */
    private final AreasTab areasTab;
    /** The import tab. */
    private final ImportTab importTab;
    /** The settings tab. */
    private final SettingsTab settingsTab;

    /**
     * Builds the screen. Called on the Swing thread.
     *
     * @param services the services the screen uses
     */
    public AdminPanel(AdminServices services) {
        super(new BorderLayout());
        Objects.requireNonNull(services, "services");
        setBackground(Theme.BACKGROUND);
        LiveMapPanel map = new LiveMapPanel(services.map()::snapshot, services.events());
        map.setMeasureEnabled(true);
        // A click on a port or restricted area selects its row in the Ports and Restricted Areas tabs.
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

    /**
     * Selects a tab by its title.
     *
     * @param title for example {@code "Restricted Areas"}
     */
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

    /** @return the tabs, for tests */
    JTabbedPane tabs() {
        return tabs;
    }
}
