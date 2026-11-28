package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Alert;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.voyage.SimulationService;
import com.fleetops.ui.common.EventReload;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.map.MapFormat;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapStyle;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The Dashboard tab of the Dispatcher screen, laid out as in the dashboard mockup: the live map in view
 * mode (FR-53 to FR-55), the simulated clock controls (FR-57), the active alerts (FR-41, FR-43) and the
 * fleet status table with each vessel, its destination, fuel and status (FR-56).
 *
 * <p>The fleet table shows the same snapshot as the map ({@link MapListener#snapshotLoaded}), so a clock
 * step loads the fleet once. The alert list reloads in the background when an alert is raised. Acting on an
 * alert happens in the Voyages tab (and, from row 19b, the Alerts tab): a double click opens it there.
 */
public class DashboardTab extends JPanel implements DispatcherTab, MapListener {

    private static final long serialVersionUID = 1L;
    private static final int RIGHT_WIDTH = 500;
    private static final String MAP_TITLE = "Live fleet map";

    private final transient AlertService alerts;
    private final transient MapHost host;
    private final transient Consumer<Alert> openAlert;
    private final transient IntConsumer openVessel;
    /** The map slot. */
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    /** The clock. */
    private final ClockPanel clock;
    /** The alerts shown in the table. */
    private final RowTableModel<Alert> alertModel;
    /** The alert table. */
    private final JTable alertTable;
    /** Shows the alert heading. */
    private final JLabel alertHeading = UiKit.heading("Active Alerts");
    /** The vessel marks shown in the table. */
    private final RowTableModel<VesselMark> fleetModel;
    /** The fleet table. */
    private final JTable fleetTable;
    /** Shows the fleet count. */
    private final JLabel fleetCount = new JLabel(" ");
    /** Whether syncing. */
    private boolean syncing;

    /**
     * Creates the tab. Called on the Swing thread.
     *
     * @param alerts the alert service
     * @param simulation the simulated clock
     * @param host the shared map
     * @param events where the services announce new alerts; {@code null} for tests
     * @param openAlert opens an alert where it can be handled
     * @param openVessel opens the voyages of a vessel in the planner
     */
    public DashboardTab(AlertService alerts, SimulationService simulation, MapHost host, FleetEventPublisher events,
            Consumer<Alert> openAlert, IntConsumer openVessel) {
        super(new BorderLayout(12, 0));
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.host = Objects.requireNonNull(host, "host");
        this.openAlert = Objects.requireNonNull(openAlert, "openAlert");
        this.openVessel = Objects.requireNonNull(openVessel, "openVessel");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        clock = new ClockPanel(simulation);

        alertModel = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Severity", a -> DispatcherText.severity(a.getSeverity())),
                new RowTableModel.Column<>("Alert", DispatcherText::alertHeadline),
                new RowTableModel.Column<>("Time", a -> DispatcherText.shortTime(a.getCreatedAt()))));
        alertTable = new JTable(alertModel);
        alertTable.getColumnModel().getColumn(0).setCellRenderer(new SeverityRenderer());
        alertTable.getColumnModel().getColumn(0).setPreferredWidth(80);
        alertTable.getColumnModel().getColumn(1).setPreferredWidth(300);
        alertTable.getColumnModel().getColumn(2).setPreferredWidth(100);
        alertTable.setToolTipText("Double-click an alert to handle it");
        onDoubleClick(alertTable, () -> {
            Alert alert = UiKit.selected(alertTable, alertModel);
            if (alert != null) {
                openAlert.accept(alert);
            }
        });

        fleetModel = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Vessel", v -> v.code() + " " + v.name()),
                new RowTableModel.Column<>("Location", MapFormat::location),
                new RowTableModel.Column<>("Destination", v -> v.destination() == null ? "-" : v.destination()),
                new RowTableModel.Column<>("Fuel (t)", v -> MapFormat.fuel(v.fuelT())),
                new RowTableModel.Column<>("Status", v -> MapFormat.words(v.status())),
                new RowTableModel.Column<>("Condition", VesselMark::state)));
        fleetTable = new JTable(fleetModel);
        fleetTable.getColumnModel().getColumn(5).setCellRenderer(new StateRenderer());
        fleetTable.getColumnModel().getColumn(1).setCellRenderer(new LocationRenderer());
        int[] widths = {120, 140, 90, 70, 80, 110};
        for (int i = 0; i < widths.length; i++) {
            fleetTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        fleetTable.setToolTipText("Click to show the vessel on the map; double-click to plan or see its voyage");
        fleetTable.getSelectionModel().addListSelectionListener(e -> {
            VesselMark vessel = e.getValueIsAdjusting() || syncing ? null : UiKit.selected(fleetTable, fleetModel);
            if (vessel != null) {
                host.map().selectVessel(vessel.vesselId(), true);
            }
        });
        onDoubleClick(fleetTable, () -> {
            VesselMark vessel = UiKit.selected(fleetTable, fleetModel);
            if (vessel != null) {
                openVessel.accept(vessel.vesselId());
            }
        });

        add(mapSlot, BorderLayout.CENTER);
        add(rightColumn(), BorderLayout.EAST);
        EventReload.attach(this, events, this::reloadAlerts, FleetEventType.ALERT_RAISED);
    }

    private JPanel rightColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);
        column.setPreferredSize(new Dimension(RIGHT_WIDTH, 10));

        JPanel clockCard = UiKit.card();
        clockCard.setLayout(new BorderLayout());
        clockCard.add(clock, BorderLayout.CENTER);
        clockCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, clockCard.getPreferredSize().height));

        JPanel alertCard = UiKit.card();
        alertCard.setLayout(new BorderLayout(0, 8));
        alertCard.add(alertHeading, BorderLayout.NORTH);
        JScrollPane alertScroll = UiKit.scroll(alertTable);
        alertScroll.setPreferredSize(new Dimension(RIGHT_WIDTH, 200));
        alertCard.add(alertScroll, BorderLayout.CENTER);
        alertCard.add(UiKit.hint("Most severe first, then newest. Double-click an alert about a voyage to open the "
                + "voyage in the Voyages tab.", RIGHT_WIDTH - 40), BorderLayout.SOUTH);

        JPanel fleetCard = UiKit.card();
        fleetCard.setLayout(new BorderLayout(0, 8));
        fleetCard.add(UiKit.heading("Fleet Status"), BorderLayout.NORTH);
        JScrollPane fleetScroll = UiKit.scroll(fleetTable);
        fleetScroll.setPreferredSize(new Dimension(RIGHT_WIDTH, 260));
        fleetCard.add(fleetScroll, BorderLayout.CENTER);
        fleetCount.setForeground(Theme.TEXT_MUTED);
        fleetCard.add(fleetCount, BorderLayout.SOUTH);

        for (JPanel card : List.of(clockCard, alertCard, fleetCard)) {
            card.setAlignmentX(LEFT_ALIGNMENT);
        }
        column.add(clockCard);
        column.add(javax.swing.Box.createVerticalStrut(12));
        column.add(alertCard);
        column.add(javax.swing.Box.createVerticalStrut(12));
        column.add(fleetCard);
        return column;
    }

    private static void onDoubleClick(JTable table, Runnable action) {
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) {
                    action.run();
                }
            }
        });
    }

    @Override
    public void shown() {
        host.showIn(mapSlot, this);
        host.map().setTitle(MAP_TITLE);
        snapshotLoaded(host.map().getSnapshot());
        clock.reload();
        reloadAlerts();
    }

    /** Loads the active alerts in the background (FR-41, FR-43). */
    public void reloadAlerts() {
        UiKit.run(this, () -> alerts.listAlerts(null, null, null, null), list -> {
            alertModel.setRows(list);
            alertHeading.setText("Active Alerts (" + list.size() + ")");
        });
    }

    /** Selects the vessel clicked on the map in the fleet table, without selecting it on the map again. */
    @Override
    public void vesselSelected(VesselMark vessel) {
        selectFleetRow(vessel == null ? null : vessel.vesselId());
    }

    private void selectFleetRow(Integer vesselId) {
        syncing = true;
        try {
            fleetTable.clearSelection();
            List<VesselMark> rows = fleetModel.rows();
            for (int i = 0; vesselId != null && i < rows.size(); i++) {
                if (rows.get(i).vesselId() == vesselId) {
                    int view = fleetTable.convertRowIndexToView(i);
                    fleetTable.setRowSelectionInterval(view, view);
                    fleetTable.scrollRectToVisible(fleetTable.getCellRect(view, 0, true));
                }
            }
        } finally {
            syncing = false;
        }
    }

    /** Shows the fleet of the snapshot the map shows now (FR-56), keeping the selected vessel selected. */
    @Override
    public void snapshotLoaded(MapSnapshot snapshot) {
        VesselMark selected = host.map().getSelectedVessel();
        syncing = true;
        try {
            fleetModel.setRows(snapshot.vessels());
        } finally {
            syncing = false;
        }
        selectFleetRow(selected == null ? null : selected.vesselId());
        int count = snapshot.vessels().size();
        fleetCount.setText(count == 1 ? "1 vessel" : count + " vessels");
    }

    /** Starts, pauses or resumes the simulated clock (FR-57). */
    public void controlClock() {
        clock.controlClock();
    }

    /** @return the fleet status table, for tests */
    JTable fleetTable() {
        return fleetTable;
    }

    /** @return the alert table, for tests */
    JTable alertTable() {
        return alertTable;
    }

    /** @return the clock controls, for tests */
    ClockPanel clock() {
        return clock;
    }

    /** Colours the severity as in the mockup. */
    private static final class SeverityRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            if (!selected) {
                c.setForeground(switch (String.valueOf(value)) {
                    case "CRITICAL" -> Theme.ERROR;
                    case "WARNING" -> new Color(0xB2, 0x5E, 0x09);
                    default -> Theme.PRIMARY;
                });
            }
            return c;
        }
    }

    /** Shows a port inside an active restricted area in amber, as on the map's info card. */
    private final class LocationRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            if (!selected) {
                VesselMark vessel = fleetModel.rowAt(table.convertRowIndexToModel(row));
                c.setForeground(MapFormat.locationWarns(vessel) ? MapStyle.WARNING_TEXT : Theme.TEXT);
            }
            setToolTipText(String.valueOf(value));
            return c;
        }
    }

    /** Shows the colour state with the map colour, so the table matches the legend (FR-54). */
    private static final class StateRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                int row, int column) {
            VesselState state = (VesselState) value;
            Component c = super.getTableCellRendererComponent(table, "● " + DispatcherText.state(state), selected, focus,
                    row, column);
            if (!selected) {
                c.setForeground(switch (state) {
                    case NORMAL -> MapStyle.VESSEL_NORMAL;
                    case LOW_FUEL -> MapStyle.VESSEL_LOW_FUEL.darker();
                    case ROUTE_BLOCKED -> MapStyle.VESSEL_BLOCKED;
                    case HELP_REQUESTED -> MapStyle.VESSEL_HELP;
                    case SHELTERING -> MapStyle.VESSEL_SHELTERING;
                });
            }
            return c;
        }
    }
}
